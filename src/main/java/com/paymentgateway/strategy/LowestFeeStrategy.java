package com.paymentgateway.strategy;

import com.paymentgateway.core.PaymentProvider;
import com.paymentgateway.model.PaymentRequest;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * ConcreteStrategy that minimizes transaction cost by picking the available provider
 * with the lowest estimated fee for the requested amount and currency.
 * Uses higher reliability as a tie-breaker when fees are equal.
 */
public class LowestFeeStrategy implements ProviderSelectionStrategy {

    @Override
    public String getStrategyName() {
        return "Lowest Fee";
    }

    @Override
    public Optional<PaymentProvider> selectProvider(PaymentRequest request, List<PaymentProvider> providers) {
        return providers.stream()
                .filter(PaymentProvider::isAvailable)
                .filter(p -> p.supportsCurrency(request.getCurrency()))
                .min(Comparator
                        .comparing((PaymentProvider p) -> p.estimateFee(request.getAmount()))
                        .thenComparing(Comparator.comparingDouble(PaymentProvider::getReliabilityScore).reversed()));
    }
}
