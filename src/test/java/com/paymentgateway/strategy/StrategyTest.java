package com.paymentgateway.strategy;

import com.paymentgateway.core.CorePaymentProcessor;
import com.paymentgateway.core.PaymentProvider;
import com.paymentgateway.model.Currency;
import com.paymentgateway.model.PaymentRequest;
import com.paymentgateway.model.PaymentResult;
import com.paymentgateway.model.PaymentStatus;
import com.paymentgateway.model.RefundRequest;
import com.paymentgateway.support.StubPaymentProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for the Strategy Pattern implementations and CorePaymentProcessor (Context).
 */
class StrategyTest {

    private StubPaymentProvider stripe;
    private StubPaymentProvider paypal;
    private StubPaymentProvider iyzico;
    private List<PaymentProvider> providers;

    @BeforeEach
    void setUp() {
        stripe = new StubPaymentProvider("Stripe", new BigDecimal("0.029"),
                Set.of(Currency.USD, Currency.EUR, Currency.GBP), 0.99, true);
        paypal = new StubPaymentProvider("PayPal", new BigDecimal("0.035"),
                Set.of(Currency.USD, Currency.EUR, Currency.GBP), 0.97, true);
        iyzico = new StubPaymentProvider("Iyzico", new BigDecimal("0.020"),
                Set.of(Currency.TRY, Currency.USD, Currency.EUR), 0.95, true);

        providers = List.of(stripe, paypal, iyzico);
    }

    private PaymentRequest sampleRequest(Currency currency, String preferredProvider) {
        return PaymentRequest.builder()
                .apiKey("MERCHANT-KEY-001")
                .amount("100.00")
                .currency(currency)
                .cardNumber("4111111111114242")
                .customerEmail("user@example.com")
                .preferredProvider(preferredProvider)
                .build();
    }

    @Test
    void lowestFeeStrategy_selectsCheapestAvailableProvider() {
        LowestFeeStrategy strategy = new LowestFeeStrategy();
        Optional<PaymentProvider> selected = strategy.selectProvider(sampleRequest(Currency.USD, null), providers);

        assertTrue(selected.isPresent());
        assertEquals("Iyzico", selected.get().getProviderName(), "Iyzico has the lowest fee (2.0%)");
    }

    @Test
    void lowestFeeStrategy_skipsUnavailableProviderAndPicksNextCheapest() {
        iyzico.setAvailable(false);
        LowestFeeStrategy strategy = new LowestFeeStrategy();

        Optional<PaymentProvider> selected = strategy.selectProvider(sampleRequest(Currency.USD, null), providers);

        assertTrue(selected.isPresent());
        assertEquals("Stripe", selected.get().getProviderName(), "When Iyzico is down, Stripe (2.9%) is next cheapest");
    }

    @Test
    void currencyBasedStrategy_routesToPreferredProviderPerCurrency() {
        CurrencyBasedStrategy strategy = new CurrencyBasedStrategy();

        assertEquals("Iyzico", strategy.selectProvider(sampleRequest(Currency.TRY, null), providers).orElseThrow().getProviderName());
        assertEquals("Stripe", strategy.selectProvider(sampleRequest(Currency.USD, null), providers).orElseThrow().getProviderName());
        assertEquals("PayPal", strategy.selectProvider(sampleRequest(Currency.EUR, null), providers).orElseThrow().getProviderName());
    }

    @Test
    void currencyBasedStrategy_failsOverWhenPreferredProviderIsDown() {
        stripe.setAvailable(false);
        CurrencyBasedStrategy strategy = new CurrencyBasedStrategy();

        // USD prefers Stripe, but Stripe is down -> should fail over to PayPal (reliability 0.97 > Iyzico 0.95)
        Optional<PaymentProvider> selected = strategy.selectProvider(sampleRequest(Currency.USD, null), providers);

        assertTrue(selected.isPresent());
        assertEquals("PayPal", selected.get().getProviderName());
    }

    @Test
    void reliabilityPriorityStrategy_picksHighestReliabilityProvider() {
        ReliabilityPriorityStrategy strategy = new ReliabilityPriorityStrategy();

        Optional<PaymentProvider> selected = strategy.selectProvider(sampleRequest(Currency.EUR, null), providers);

        assertTrue(selected.isPresent());
        assertEquals("Stripe", selected.get().getProviderName(), "Stripe has the highest reliability (0.99)");
    }

    @Test
    void manualSelectionStrategy_respectsExplicitChoiceAndDoesNotFailOver() {
        ManualSelectionStrategy strategy = new ManualSelectionStrategy();

        Optional<PaymentProvider> ok = strategy.selectProvider(sampleRequest(Currency.USD, "PayPal"), providers);
        assertTrue(ok.isPresent());
        assertEquals("PayPal", ok.get().getProviderName());

        // When manually chosen provider is in outage, return empty instead of silently switching
        paypal.setAvailable(false);
        Optional<PaymentProvider> down = strategy.selectProvider(sampleRequest(Currency.USD, "PayPal"), providers);
        assertTrue(down.isEmpty());
    }

    @Test
    void corePaymentProcessor_switchesStrategyAtRuntimeAndRecordsPipelineTrace() {
        CorePaymentProcessor core = new CorePaymentProcessor(providers, new LowestFeeStrategy());

        PaymentResult first = core.processPayment(sampleRequest(Currency.USD, null));
        assertTrue(first.isSuccess());
        assertEquals("Iyzico", first.getProviderName());
        assertEquals(2, first.getTrace().size());
        assertEquals("Strategy", first.getTrace().get(0).stage());
        assertEquals("Adapter", first.getTrace().get(1).stage());

        // Swap strategy dynamically at runtime
        core.setSelectionStrategy(new ReliabilityPriorityStrategy());
        PaymentResult second = core.processPayment(sampleRequest(Currency.USD, null));
        assertTrue(second.isSuccess());
        assertEquals("Stripe", second.getProviderName());
    }

    @Test
    void corePaymentProcessor_returnsProviderErrorWhenNoProviderIsAvailable() {
        stripe.setAvailable(false);
        paypal.setAvailable(false);
        iyzico.setAvailable(false);

        CorePaymentProcessor core = new CorePaymentProcessor(providers, new LowestFeeStrategy());
        PaymentResult result = core.processPayment(sampleRequest(Currency.USD, null));

        assertFalse(result.isSuccess());
        assertEquals(PaymentStatus.PROVIDER_ERROR, result.getStatus());
        assertEquals(0, stripe.getChargeCallCount());
    }

    @Test
    void corePaymentProcessor_routesRefundDirectlyToOriginalProvider() {
        CorePaymentProcessor core = new CorePaymentProcessor(providers, new LowestFeeStrategy());
        RefundRequest refund = new RefundRequest(
                "ADMIN-KEY-001", "STRIPE-TX-1", "Stripe",
                new BigDecimal("50.00"), Currency.USD, "Customer request"
        );

        PaymentResult result = core.processRefund(refund);

        assertTrue(result.isSuccess());
        assertEquals(PaymentStatus.REFUNDED, result.getStatus());
        assertEquals("Stripe", result.getProviderName());
        assertEquals(1, stripe.getRefundCallCount());
        assertEquals(0, iyzico.getRefundCallCount());
    }
}
