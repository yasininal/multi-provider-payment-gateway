package com.paymentgateway.strategy;

import com.paymentgateway.core.PaymentProvider;
import com.paymentgateway.model.Currency;
import com.paymentgateway.model.PaymentRequest;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * ConcreteStrategy that routes payments based on the transaction currency
 * (e.g., TRY -> Iyzico, USD/GBP -> Stripe, EUR -> PayPal).
 *
 * Includes automatic failover: if the preferred provider is down (outage),
 * it falls back to the highest-reliability available provider that supports the currency.
 */
public class CurrencyBasedStrategy implements ProviderSelectionStrategy {

    private final Map<Currency, String> currencyPreferences;

    public CurrencyBasedStrategy() {
        this.currencyPreferences = new EnumMap<>(Currency.class);
        this.currencyPreferences.put(Currency.TRY, "Iyzico");
        this.currencyPreferences.put(Currency.USD, "Stripe");
        this.currencyPreferences.put(Currency.EUR, "PayPal");
        this.currencyPreferences.put(Currency.GBP, "Stripe");
    }

    public CurrencyBasedStrategy(Map<Currency, String> customPreferences) {
        this.currencyPreferences = new EnumMap<>(Currency.class);
        this.currencyPreferences.putAll(customPreferences);
    }

    @Override
    public String getStrategyName() {
        return "Currency-Based";
    }

    @Override
    public Optional<PaymentProvider> selectProvider(PaymentRequest request, List<PaymentProvider> providers) {
        List<PaymentProvider> eligible = providers.stream()
                .filter(PaymentProvider::isAvailable)
                .filter(p -> p.supportsCurrency(request.getCurrency()))
                .toList();

        if (eligible.isEmpty()) {
            return Optional.empty();
        }

        String preferredName = currencyPreferences.get(request.getCurrency());
        if (preferredName != null) {
            Optional<PaymentProvider> preferred = eligible.stream()
                    .filter(p -> p.getProviderName().equalsIgnoreCase(preferredName))
                    .findFirst();
            if (preferred.isPresent()) {
                return preferred;
            }
        }

        // Failover: preferred provider is unavailable or not registered; pick most reliable alternative
        return eligible.stream()
                .max(Comparator.comparingDouble(PaymentProvider::getReliabilityScore));
    }
}
