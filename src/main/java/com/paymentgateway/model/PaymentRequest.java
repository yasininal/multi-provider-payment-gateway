package com.paymentgateway.model;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable request object representing a simulated payment transaction.
 * Uses BigDecimal for monetary precision instead of floating-point double.
 */
public final class PaymentRequest {

    private final String requestId;
    private final String apiKey;
    private final BigDecimal amount;
    private final Currency currency;
    private final String cardNumber;
    private final String customerEmail;
    private final int installmentCount;
    private final String preferredProvider;
    private final String description;

    private PaymentRequest(Builder builder) {
        this.requestId = (builder.requestId == null || builder.requestId.isBlank())
                ? "REQ-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase()
                : builder.requestId;
        this.apiKey = builder.apiKey == null ? "" : builder.apiKey.trim();
        this.amount = Objects.requireNonNull(builder.amount, "amount must not be null");
        if (this.amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("amount must be greater than zero");
        }
        this.currency = Objects.requireNonNull(builder.currency, "currency must not be null");
        this.cardNumber = builder.cardNumber == null ? "" : builder.cardNumber.replaceAll("[\\s-]", "");
        this.customerEmail = builder.customerEmail == null ? "" : builder.customerEmail.trim();
        if (builder.installmentCount < 1) {
            throw new IllegalArgumentException("installmentCount must be at least 1");
        }
        this.installmentCount = builder.installmentCount;
        this.preferredProvider = builder.preferredProvider;
        this.description = builder.description == null ? "" : builder.description.trim();
    }

    public static Builder builder() {
        return new Builder();
    }

    public String getRequestId() {
        return requestId;
    }

    public String getApiKey() {
        return apiKey;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Currency getCurrency() {
        return currency;
    }

    public String getCardNumber() {
        return cardNumber;
    }

    /**
     * Returns a PCI-safe masked representation of the card number for logs and UI display.
     */
    public String getMaskedCardNumber() {
        if (cardNumber.length() < 4) {
            return "****";
        }
        return "****-****-****-" + cardNumber.substring(cardNumber.length() - 4);
    }

    public String getCustomerEmail() {
        return customerEmail;
    }

    public int getInstallmentCount() {
        return installmentCount;
    }

    public String getPreferredProvider() {
        return preferredProvider;
    }

    public String getDescription() {
        return description;
    }

    public static final class Builder {
        private String requestId;
        private String apiKey;
        private BigDecimal amount;
        private Currency currency = Currency.USD;
        private String cardNumber;
        private String customerEmail;
        private int installmentCount = 1;
        private String preferredProvider;
        private String description;

        public Builder requestId(String requestId) {
            this.requestId = requestId;
            return this;
        }

        public Builder apiKey(String apiKey) {
            this.apiKey = apiKey;
            return this;
        }

        public Builder amount(BigDecimal amount) {
            this.amount = amount;
            return this;
        }

        public Builder amount(String amount) {
            this.amount = new BigDecimal(amount);
            return this;
        }

        public Builder currency(Currency currency) {
            this.currency = currency;
            return this;
        }

        public Builder cardNumber(String cardNumber) {
            this.cardNumber = cardNumber;
            return this;
        }

        public Builder customerEmail(String customerEmail) {
            this.customerEmail = customerEmail;
            return this;
        }

        public Builder installmentCount(int installmentCount) {
            this.installmentCount = installmentCount;
            return this;
        }

        public Builder preferredProvider(String preferredProvider) {
            this.preferredProvider = preferredProvider;
            return this;
        }

        public Builder description(String description) {
            this.description = description;
            return this;
        }

        public PaymentRequest build() {
            return new PaymentRequest(this);
        }
    }
}
