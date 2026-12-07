package com.paymentgateway.provider.sdk;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Fully simulated PayPal-like SDK. No real network call or API key is used.
 *
 * Deliberately PayPal-flavoured: amount is a double, the payer is identified by e-mail
 * (an empty e-mail is rejected), and refunds are called "reversals".
 */
public class SimulatedPayPalSdk {

    private static final double EPSILON = 1e-9;

    private final AtomicLong sequence = new AtomicLong(5000);
    /** receiptId -> remaining reversible amount */
    private final Map<String, Double> reversibleAmount = new ConcurrentHashMap<>();

    private volatile boolean serviceUp = true;
    private volatile int failNextAttempts = 0;

    public PayPalReceipt sendPayment(double totalAmount, String currencyCode, String payerEmail) {
        ensureServiceUp();
        if (consumeTransientFailure()) {
            return PayPalReceipt.failed("PayPal gateway timeout (simulated transient failure)", false);
        }
        if (payerEmail == null || payerEmail.isBlank()) {
            return PayPalReceipt.failed("Payer e-mail is required", true);
        }
        String receiptId = "PP-" + sequence.incrementAndGet();
        reversibleAmount.put(receiptId, totalAmount);
        return PayPalReceipt.accepted(receiptId);
    }

    public PayPalReceipt reversePayment(String receiptId, double amount) {
        ensureServiceUp();
        if (consumeTransientFailure()) {
            return PayPalReceipt.failed("PayPal gateway timeout (simulated transient failure)", false);
        }
        Double remaining = reversibleAmount.get(receiptId);
        if (remaining == null) {
            return PayPalReceipt.failed("Unknown receipt: " + receiptId, true);
        }
        if (amount - remaining > EPSILON) {
            return PayPalReceipt.failed("Reversal amount exceeds remaining payment amount", true);
        }
        reversibleAmount.put(receiptId, remaining - amount);
        return PayPalReceipt.accepted("PPR-" + sequence.incrementAndGet());
    }

    /** Outage switch: false = every SDK call throws. */
    public void setServiceUp(boolean serviceUp) {
        this.serviceUp = serviceUp;
    }

    public boolean isServiceUp() {
        return serviceUp;
    }

    /** The next N calls fail with a transient error (used to test RetryDecorator). */
    public void setFailNextAttempts(int attempts) {
        this.failNextAttempts = Math.max(0, attempts);
    }

    private void ensureServiceUp() {
        if (!serviceUp) {
            throw new IllegalStateException("PayPal service unavailable (simulated outage)");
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
