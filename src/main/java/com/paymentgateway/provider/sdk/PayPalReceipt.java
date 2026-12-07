package com.paymentgateway.provider.sdk;

/**
 * PayPal-style receipt model (simulated). Used for both payments and reversals.
 */
public record PayPalReceipt(boolean ok, String receiptId, String failureReason, boolean rejected) {

    public static PayPalReceipt accepted(String receiptId) {
        return new PayPalReceipt(true, receiptId, null, false);
    }

    public static PayPalReceipt failed(String failureReason, boolean rejected) {
        return new PayPalReceipt(false, null, failureReason, rejected);
    }
}
