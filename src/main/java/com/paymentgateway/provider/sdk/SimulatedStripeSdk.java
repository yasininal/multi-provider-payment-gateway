package com.paymentgateway.provider.sdk;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Fully simulated Stripe-like SDK. No real network call or API key is used.
 *
 * Deliberately Stripe-flavoured: amounts are int cents, currency is a lowercase-friendly ISO string,
 * the card is a token. Cards ending in "0002" are declined.
 */
public class SimulatedStripeSdk {

    private final AtomicLong sequence = new AtomicLong(1000);
    /** chargeId -> remaining refundable cents */
    private final Map<String, Integer> refundableCents = new ConcurrentHashMap<>();

    private volatile boolean online = true;
    private volatile int failNextAttempts = 0;

    public StripeChargeResponse createCharge(int amountInCents, String isoCurrency, String cardToken) {
        ensureOnline();
        if (consumeTransientFailure()) {
            return StripeChargeResponse.failed("Stripe network error (simulated transient failure)", false);
        }
        if (cardToken != null && cardToken.endsWith("0002")) {
            return StripeChargeResponse.failed("Your card was declined", true);
        }
        String chargeId = "ch_" + sequence.incrementAndGet();
        refundableCents.put(chargeId, amountInCents);
        return StripeChargeResponse.approved(chargeId);
    }

    public StripeRefundResponse createRefund(String chargeId, int amountInCents) {
        ensureOnline();
        if (consumeTransientFailure()) {
            return StripeRefundResponse.failed("Stripe network error (simulated transient failure)", false);
        }
        Integer remaining = refundableCents.get(chargeId);
        if (remaining == null) {
            return StripeRefundResponse.failed("No such charge: " + chargeId, true);
        }
        if (amountInCents > remaining) {
            return StripeRefundResponse.failed("Refund amount exceeds remaining charge amount", true);
        }
        refundableCents.put(chargeId, remaining - amountInCents);
        return StripeRefundResponse.succeeded("re_" + sequence.incrementAndGet());
    }

    /** Outage switch: false = every SDK call throws. */
    public void setOnline(boolean online) {
        this.online = online;
    }

    public boolean isOnline() {
        return online;
    }

    /** The next N calls fail with a transient error (used to test RetryDecorator). */
    public void setFailNextAttempts(int attempts) {
        this.failNextAttempts = Math.max(0, attempts);
    }

    private void ensureOnline() {
        if (!online) {
            throw new IllegalStateException("Stripe API unreachable (simulated outage)");
        }
    }

    private synchronized boolean consumeTransientFailure() {
        if (failNextAttempts > 0) {
            failNextAttempts--;
            return true;
        }
        return false;
    }
}
