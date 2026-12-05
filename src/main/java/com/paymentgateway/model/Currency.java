package com.paymentgateway.model;

/**
 * Supported currencies in the simulated payment gateway.
 */
public enum Currency {
    TRY("₺", "Turkish Lira"),
    USD("$", "US Dollar"),
    EUR("€", "Euro"),
    GBP("£", "British Pound");

    private final String symbol;
    private final String displayName;

    Currency(String symbol, String displayName) {
        this.symbol = symbol;
        this.displayName = displayName;
    }

    public String getSymbol() {
        return symbol;
    }

    public String getDisplayName() {
        return displayName;
    }
}
