package com.paymentgateway.provider.sdk;

/**
 * Stripe-style refund response model (simulated).
 *
 * {@code declined} distinguishes a permanent rejection (unknown charge, amount too high)
 * from a transient failure (network error) that may be retried.
 */
public record StripeRefundResponse(boolean succeeded, String refundId, String errorMessage, boolean declined) {

    public static StripeRefundResponse succeeded(String refundId) {
        return new StripeRefundResponse(true, refundId, null, false);
    }

    public static StripeRefundResponse failed(String errorMessage, boolean declined) {
        return new StripeRefundResponse(false, null, errorMessage, declined);
    }
}
