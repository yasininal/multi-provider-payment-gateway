package com.paymentgateway.core;

import com.paymentgateway.model.PaymentRequest;
import com.paymentgateway.model.PaymentResult;
import com.paymentgateway.model.PaymentStatus;
import com.paymentgateway.model.PipelineStep;
import com.paymentgateway.model.RefundRequest;
import com.paymentgateway.strategy.ProviderSelectionStrategy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Core payment processing engine that binds the patterns together:
 * - Strategy Pattern: Acts as the Context holding a swappable ProviderSelectionStrategy.
 * - Decorator Pattern: Acts as the ConcreteComponent wrapped by Logging/Fraud/Retry decorators.
 * - Proxy Pattern: Acts as the innermost RealSubject protected by PaymentGatewayProxy.
 */
public class CorePaymentProcessor implements PaymentProcessor {

    private final List<PaymentProvider> providers;
    private volatile ProviderSelectionStrategy selectionStrategy;

    public CorePaymentProcessor(List<PaymentProvider> providers, ProviderSelectionStrategy initialStrategy) {
        Objects.requireNonNull(providers, "providers list must not be null");
        this.providers = new ArrayList<>(providers);
        this.selectionStrategy = Objects.requireNonNull(initialStrategy, "initialStrategy must not be null");
    }

    /**
     * Dynamically swaps the routing strategy at runtime without restarting or recreating the gateway.
     */
    public void setSelectionStrategy(ProviderSelectionStrategy selectionStrategy) {
        this.selectionStrategy = Objects.requireNonNull(selectionStrategy, "selectionStrategy must not be null");
    }

    public ProviderSelectionStrategy getSelectionStrategy() {
        return selectionStrategy;
    }

    public List<PaymentProvider> getProviders() {
        return Collections.unmodifiableList(providers);
    }

    @Override
    public PaymentResult processPayment(PaymentRequest request) {
        Objects.requireNonNull(request, "request must not be null");

        ProviderSelectionStrategy currentStrategy = this.selectionStrategy;
        Optional<PaymentProvider> selectedOpt = currentStrategy.selectProvider(request, getProviders());

        if (selectedOpt.isEmpty()) {
            String reason = "No available provider found for currency " + request.getCurrency()
                    + " using strategy '" + currentStrategy.getStrategyName() + "'";
            PipelineStep failedStep = PipelineStep.failed("Strategy", currentStrategy.getStrategyName(), reason);
            return PaymentResult.failure(
                    "N/A",
                    PaymentStatus.PROVIDER_ERROR,
                    request.getAmount(),
                    request.getCurrency(),
                    reason,
                    List.of(failedStep)
            );
        }

        PaymentProvider provider = selectedOpt.get();
        BigDecimal estimatedFee = provider.estimateFee(request.getAmount());
        PipelineStep routingStep = PipelineStep.passed(
                "Strategy",
                currentStrategy.getStrategyName(),
                "Routed to " + provider.getProviderName()
                        + " (est. fee: " + estimatedFee + " " + request.getCurrency()
                        + ", reliability: " + String.format("%.0f%%", provider.getReliabilityScore() * 100) + ")"
        );

        PaymentResult providerResult = provider.charge(request);
        return providerResult.withPrependedStep(routingStep);
    }

    @Override
    public PaymentResult processRefund(RefundRequest request) {
        Objects.requireNonNull(request, "request must not be null");

        Optional<PaymentProvider> providerOpt = providers.stream()
                .filter(p -> p.getProviderName().equalsIgnoreCase(request.getProviderName()))
                .findFirst();

        if (providerOpt.isEmpty()) {
            String reason = "Unknown provider for refund: " + request.getProviderName();
            PipelineStep step = PipelineStep.failed("Core", "CorePaymentProcessor", reason);
            return PaymentResult.failure(
                    request.getProviderName(),
                    PaymentStatus.PROVIDER_ERROR,
                    request.getAmount(),
                    request.getCurrency(),
                    reason,
                    List.of(step)
            );
        }

        PaymentProvider provider = providerOpt.get();
        if (!provider.isAvailable()) {
            String reason = "Provider " + provider.getProviderName() + " is currently unavailable for refund";
            PipelineStep step = PipelineStep.failed("Core", "CorePaymentProcessor", reason);
            return PaymentResult.failure(
                    provider.getProviderName(),
                    PaymentStatus.PROVIDER_ERROR,
                    request.getAmount(),
                    request.getCurrency(),
                    reason,
                    List.of(step)
            );
        }

        PipelineStep routingStep = PipelineStep.passed(
                "Core",
                "CorePaymentProcessor",
                "Directing refund for tx " + request.getOriginalTransactionId() + " to " + provider.getProviderName()
        );
        PaymentResult providerResult = provider.refund(request);
        return providerResult.withPrependedStep(routingStep);
    }
}
