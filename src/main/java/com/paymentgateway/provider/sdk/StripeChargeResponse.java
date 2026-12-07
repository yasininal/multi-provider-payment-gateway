package com.paymentgateway.provider.sdk;

/**
 * Stripe-style charge response model (simulated).
 */
public record StripeChargeResponse(boolean approved, String chargeId, String errorMessage, boolean declined) {

    public static StripeChargeResponse approved(String chargeId) {
        return new StripeChargeResponse(true, chargeId, null, false);
    }

    public static StripeChargeResponse failed(String errorMessage, boolean declined) {
        return new StripeChargeResponse(false, null, errorMessage, declined);
    }
}
