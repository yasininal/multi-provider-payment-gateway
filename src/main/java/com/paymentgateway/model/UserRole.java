package com.paymentgateway.model;

/**
 * Access roles enforced by the Protection Proxy (PaymentGatewayProxy).
 * - ADMIN: Can execute both payments and refunds.
 * - MERCHANT: Can execute payments, but cannot issue refunds.
 * - GUEST: Read-only / unauthorized for payment and refund operations.
 */
public enum UserRole {
    ADMIN,
    MERCHANT,
    GUEST
}
