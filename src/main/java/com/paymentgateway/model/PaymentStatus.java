package com.paymentgateway.model;

/**
 * Unified outcome status for payment and refund operations across all layers.
 */
public enum PaymentStatus {
    SUCCESS,
    REFUNDED,
    DECLINED,
    BLOCKED_BY_PROXY,
    BLOCKED_BY_FRAUD,
    PROVIDER_ERROR
}
