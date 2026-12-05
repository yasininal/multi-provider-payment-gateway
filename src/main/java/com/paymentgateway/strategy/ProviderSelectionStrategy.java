package com.paymentgateway.strategy;

import com.paymentgateway.core.PaymentProvider;
import com.paymentgateway.model.PaymentRequest;

import java.util.List;
import java.util.Optional;

/**
 * Strategy interface for the Strategy Pattern.
 *
 * Encapsulates interchangeable algorithms for dynamically selecting the most suitable
 * PaymentProvider at runtime based on business rules (cost, currency, reliability, or manual choice).
 */
public interface ProviderSelectionStrategy {

    /**
     * Human-readable name displayed in logs, pipeline traces, and the GUI selector.
     */
    String getStrategyName();

    /**
     * Selects a single eligible provider from the available list, or returns Optional.empty()
     * if no provider satisfies the strategy's requirements.
     */
    Optional<PaymentProvider> selectProvider(PaymentRequest request, List<PaymentProvider> providers);
}
