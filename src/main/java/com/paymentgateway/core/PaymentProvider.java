package com.paymentgateway.core;

import com.paymentgateway.model.Currency;
import com.paymentgateway.model.PaymentRequest;
import com.paymentgateway.model.PaymentResult;
import com.paymentgateway.model.RefundRequest;

import java.math.BigDecimal;
import java.util.Set;

/**
 * Target interface for the Adapter Pattern.
 *
 * Unifies heterogeneous simulated payment provider SDKs (e.g., Stripe, PayPal, Iyzico)
 * behind one consistent contract so routing strategies and the core processor remain
 * completely decoupled from provider-specific API details.
 */
public interface PaymentProvider {

    /**
     * Unique human-readable provider identifier (e.g., "Stripe", "PayPal", "Iyzico").
     */
    String getProviderName();

    /**
     * Executes a simulated payment charge through the underlying provider SDK.
     */
    PaymentResult charge(PaymentRequest request);

    /**
     * Executes a simulated refund through the underlying provider SDK.
     */
    PaymentResult refund(RefundRequest request);

    /**
     * Estimates the transaction fee for a given amount.
     * Used by LowestFeeStrategy to compare providers dynamically.
     */
    BigDecimal estimateFee(BigDecimal amount);

    /**
     * Returns the set of currencies this provider can process.
     */
    Set<Currency> getSupportedCurrencies();

    /**
     * Convenience helper checking whether this provider supports the requested currency.
     */
    default boolean supportsCurrency(Currency currency) {
        return currency != null && getSupportedCurrencies().contains(currency);
    }

    /**
     * Indicates whether the simulated provider is currently operational (not in an outage).
     */
    boolean isAvailable();

    /**
     * Historical reliability/uptime score in the range [0.0, 1.0] (e.g., 0.99 for 99% uptime).
     * Used by ReliabilityPriorityStrategy to prefer healthier providers.
     */
    double getReliabilityScore();
}
