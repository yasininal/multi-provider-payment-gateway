package com.paymentgateway.model;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable request object for refunding a previously completed payment transaction.
 */
public final class RefundRequest {

    private final String requestId;
    private final String apiKey;
    private final String originalTransactionId;
    private final String providerName;
    private final BigDecimal amount;
    private final Currency currency;
    private final String reason;

    public RefundRequest(
            String apiKey,
            String originalTransactionId,
            String providerName,
            BigDecimal amount,
            Currency currency,
            String reason
    ) {
        this.requestId = "REF-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.originalTransactionId = Objects.requireNonNull(originalTransactionId, "originalTransactionId must not be null");
        this.providerName = Objects.requireNonNull(providerName, "providerName must not be null");
        this.amount = Objects.requireNonNull(amount, "amount must not be null");
        if (this.amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("refund amount must be greater than zero");
        }
        this.currency = Objects.requireNonNull(currency, "currency must not be null");
        this.reason = reason == null ? "" : reason.trim();
    }

    public String getRequestId() {
        return requestId;
    }

    public String getApiKey() {
        return apiKey;
    }

    public String getOriginalTransactionId() {
        return originalTransactionId;
    }

    public String getProviderName() {
        return providerName;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Currency getCurrency() {
        return currency;
    }

    public String getReason() {
        return reason;
    }
}
