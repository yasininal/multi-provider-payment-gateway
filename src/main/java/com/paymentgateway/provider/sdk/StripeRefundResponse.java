package com.paymentgateway.provider.sdk;

/**
 * Stripe-style refund response model (simulated).
 */
public record StripeRefundResponse(boolean succeeded, String refundId, String errorMessage) {

    public static StripeRefundResponse succeeded(String refundId) {
        return new StripeRefundResponse(true, refundId, null);
    }

    public static StripeRefundResponse failed(String errorMessage) {
        return new StripeRefundResponse(false, null, errorMessage);
    }
}
