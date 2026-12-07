package com.paymentgateway.provider.sdk;

/**
 * Iyzico-style POS result model (simulated). Used for both payments and cancel/refund calls.
 */
public record IyzicoPosResult(boolean success, String posReferenceId, String errorText, boolean bankRejected) {

    public static IyzicoPosResult approved(String posReferenceId) {
        return new IyzicoPosResult(true, posReferenceId, null, false);
    }

    public static IyzicoPosResult failed(String errorText, boolean bankRejected) {
        return new IyzicoPosResult(false, null, errorText, bankRejected);
    }
}
