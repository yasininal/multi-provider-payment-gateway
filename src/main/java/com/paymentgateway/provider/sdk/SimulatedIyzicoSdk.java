package com.paymentgateway.provider.sdk;

import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Fully simulated Iyzico-like POS SDK. No real network call or API key is used.
 *
 * Deliberately Iyzico-flavoured: BigDecimal price, raw card number, installment support (1-12),
 * and a single cancelOrRefund() call. Cards ending in "0002" are rejected by the "bank".
 */
public class SimulatedIyzicoSdk {

    private static final int MAX_INSTALLMENTS = 12;

    private final AtomicLong sequence = new AtomicLong(9000);
    /** posReferenceId -> remaining refundable price */
    private final Map<String, BigDecimal> refundablePrice = new ConcurrentHashMap<>();

    private volatile boolean active = true;
    private volatile int failNextAttempts = 0;

    public IyzicoPosResult executePosPayment(BigDecimal price, String cardNo, int installmentCount, String currencyIso) {
        ensureActive();
        if (consumeTransientFailure()) {
            return IyzicoPosResult.failed("Iyzico POS connection reset (simulated transient failure)", false);
        }
        if (installmentCount < 1 || installmentCount > MAX_INSTALLMENTS) {
            return IyzicoPosResult.failed("Invalid installment count: " + installmentCount, true);
        }
        if (cardNo != null && cardNo.endsWith("0002")) {
            return IyzicoPosResult.failed("Card rejected by issuing bank", true);
        }
        String ref = "IYZ-" + sequence.incrementAndGet();
        refundablePrice.put(ref, price);
        return IyzicoPosResult.approved(ref);
    }

    public IyzicoPosResult cancelOrRefund(String posReferenceId, BigDecimal price) {
        ensureActive();
        if (consumeTransientFailure()) {
            return IyzicoPosResult.failed("Iyzico POS connection reset (simulated transient failure)", false);
        }
        BigDecimal remaining = refundablePrice.get(posReferenceId);
        if (remaining == null) {
            return IyzicoPosResult.failed("Unknown POS reference: " + posReferenceId, true);
        }
        if (price.compareTo(remaining) > 0) {
            return IyzicoPosResult.failed("Refund price exceeds remaining payment price", true);
        }
        refundablePrice.put(posReferenceId, remaining.subtract(price));
        return IyzicoPosResult.approved("IYZR-" + sequence.incrementAndGet());
    }

    /** Outage switch: false = every SDK call throws. */
    public void setActive(boolean active) {
        this.active = active;
    }

    public boolean isActive() {
        return active;
    }

    /** The next N calls fail with a transient error (used to test RetryDecorator). */
    public void setFailNextAttempts(int attempts) {
        this.failNextAttempts = Math.max(0, attempts);
    }

    private void ensureActive() {
        if (!active) {
            throw new IllegalStateException("Iyzico POS inactive (simulated outage)");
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
