package com.paymentgateway.strategy;

import com.paymentgateway.core.PaymentProvider;
import com.paymentgateway.model.PaymentRequest;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * ConcreteStrategy that prioritizes transaction success rate by picking the available
 * provider with the highest reliability score. Uses lower fee as a tie-breaker.
 */
public class ReliabilityPriorityStrategy implements ProviderSelectionStrategy {

    @Override
    public String getStrategyName() {
        return "Highest Reliability";
    }

    @Override
    public Optional<PaymentProvider> selectProvider(PaymentRequest request, List<PaymentProvider> providers) {
        return providers.stream()
                .filter(PaymentProvider::isAvailable)
                .filter(p -> p.supportsCurrency(request.getCurrency()))
                .max(Comparator
                        .comparingDouble(PaymentProvider::getReliabilityScore)
                        .thenComparing((PaymentProvider p) -> p.estimateFee(request.getAmount()), Comparator.reverseOrder()));
    }
}
