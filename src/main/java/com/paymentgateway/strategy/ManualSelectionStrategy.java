package com.paymentgateway.strategy;

import com.paymentgateway.core.PaymentProvider;
import com.paymentgateway.model.PaymentRequest;

import java.util.List;
import java.util.Optional;

/**
 * ConcreteStrategy that honors the explicitly requested provider name on the PaymentRequest.
 * Does not silently fail over, allowing users/demos to verify behavior when a chosen provider is down.
 */
public class ManualSelectionStrategy implements ProviderSelectionStrategy {

    @Override
    public String getStrategyName() {
        return "Manual Selection";
    }

    @Override
    public Optional<PaymentProvider> selectProvider(PaymentRequest request, List<PaymentProvider> providers) {
        String preferred = request.getPreferredProvider();
        if (preferred == null || preferred.isBlank()) {
            return Optional.empty();
        }

        return providers.stream()
                .filter(p -> p.getProviderName().equalsIgnoreCase(preferred.trim()))
                .filter(PaymentProvider::isAvailable)
                .filter(p -> p.supportsCurrency(request.getCurrency()))
                .findFirst();
    }
}
