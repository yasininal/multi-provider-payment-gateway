package com.paymentgateway.provider;

import com.paymentgateway.core.CorePaymentProcessor;
import com.paymentgateway.core.PaymentProvider;
import com.paymentgateway.model.Currency;
import com.paymentgateway.model.PaymentRequest;
import com.paymentgateway.model.PaymentResult;
import com.paymentgateway.model.PaymentStatus;
import com.paymentgateway.model.PipelineStep;
import com.paymentgateway.model.RefundRequest;
import com.paymentgateway.provider.adapter.IyzicoProviderAdapter;
import com.paymentgateway.provider.adapter.PayPalProviderAdapter;
import com.paymentgateway.provider.adapter.StripeProviderAdapter;
import com.paymentgateway.strategy.CurrencyBasedStrategy;
import com.paymentgateway.strategy.LowestFeeStrategy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdapterTest {

    private static final String VALID_CARD = "4111111111114242";
    private static final String DECLINED_CARD = "4111111111110002";

    private StripeProviderAdapter stripe;
    private PayPalProviderAdapter paypal;
    private IyzicoProviderAdapter iyzico;

    @BeforeEach
    void setUp() {
        stripe = new StripeProviderAdapter();
        paypal = new PayPalProviderAdapter();
        iyzico = new IyzicoProviderAdapter();
    }

    private static PaymentRequest request(String amount, Currency currency, String card, int installments) {
        return PaymentRequest.builder()
                .apiKey("MERCHANT-KEY-001")
                .amount(amount)
                .currency(currency)
                .cardNumber(card)
                .customerEmail("buyer@example.com")
                .installmentCount(installments)
                .build();
    }

    private static RefundRequest refundOf(PaymentResult charge, BigDecimal amount) {
        return new RefundRequest("ADMIN-KEY-001", charge.getTransactionId(), charge.getProviderName(),
                amount, charge.getCurrency(), "customer request");
    }

    private static String firstStepDetails(PaymentResult result) {
        return result.getTrace().get(0).details();
    }

    // ---------- Metadata ----------

    @Test
    void providerMetadataMatchesSpecification() {
        assertEquals("Stripe", stripe.getProviderName());
        assertEquals("PayPal", paypal.getProviderName());
        assertEquals("Iyzico", iyzico.getProviderName());

        assertEquals(Set.of(Currency.USD, Currency.EUR, Currency.GBP), stripe.getSupportedCurrencies());
        assertEquals(Set.of(Currency.USD, Currency.EUR, Currency.GBP), paypal.getSupportedCurrencies());
        assertEquals(Set.of(Currency.TRY, Currency.USD, Currency.EUR), iyzico.getSupportedCurrencies());

        assertEquals(0.99, stripe.getReliabilityScore());
        assertEquals(0.97, paypal.getReliabilityScore());
        assertEquals(0.95, iyzico.getReliabilityScore());
    }

    @Test
    void feeEstimatesFollowEachProvidersPricing() {
        assertEquals(new BigDecimal("3.21"), stripe.estimateFee(new BigDecimal("100.50"))); // 2.9% + 0.30
        assertEquals(new BigDecimal("3.52"), paypal.estimateFee(new BigDecimal("100.50"))); // 3.5%
        assertEquals(new BigDecimal("20.00"), iyzico.estimateFee(new BigDecimal("1000"))); // 2.0%
    }

    // ---------- Successful charges & unit conversion ----------

    @Test
    void stripeChargeConvertsBigDecimalToCents() {
        PaymentResult result = stripe.charge(request("100.50", Currency.USD, VALID_CARD, 1));

        assertEquals(PaymentStatus.SUCCESS, result.getStatus());
        assertEquals("Stripe", result.getProviderName());
        assertTrue(result.getTransactionId().startsWith("ch_"));
        assertEquals(new BigDecimal("3.21"), result.getFee());
        assertTrue(firstStepDetails(result).contains("10050 cents"));
        assertEquals("Adapter", result.getTrace().get(0).stage());
        assertTrue(result.getTrace().get(0).passed());
    }

    @Test
    void paypalChargeConvertsBigDecimalToDouble() {
        PaymentResult result = paypal.charge(request("100.50", Currency.EUR, VALID_CARD, 1));

        assertEquals(PaymentStatus.SUCCESS, result.getStatus());
        assertEquals("PayPal", result.getProviderName());
        assertTrue(result.getTransactionId().startsWith("PP-"));
        assertEquals(new BigDecimal("3.52"), result.getFee());
        assertTrue(firstStepDetails(result).contains("double 100.5"));
    }

    @Test
    void iyzicoChargePassesInstallmentCount() {
        PaymentResult result = iyzico.charge(request("1000.00", Currency.TRY, VALID_CARD, 6));

        assertEquals(PaymentStatus.SUCCESS, result.getStatus());
        assertEquals("Iyzico", result.getProviderName());
        assertTrue(result.getTransactionId().startsWith("IYZ-"));
        assertEquals(new BigDecimal("20.00"), result.getFee());
        assertTrue(firstStepDetails(result).contains("6 installment"));
    }

    @Test
    void iyzicoRejectsInvalidInstallmentCount() {
        PaymentResult result = iyzico.charge(request("500.00", Currency.TRY, VALID_CARD, 24));

        assertEquals(PaymentStatus.DECLINED, result.getStatus());
        assertFalse(result.getTrace().get(0).passed());
    }

    // ---------- Declines & unsupported currency ----------

    @Test
    void declinedCardReturnsDeclinedNotProviderError() {
        assertEquals(PaymentStatus.DECLINED,
                stripe.charge(request("50.00", Currency.USD, DECLINED_CARD, 1)).getStatus());
        assertEquals(PaymentStatus.DECLINED,
                iyzico.charge(request("50.00", Currency.TRY, DECLINED_CARD, 1)).getStatus());
    }

    @Test
    void paypalRejectsMissingPayerEmail() {
        PaymentRequest noEmail = PaymentRequest.builder()
                .amount("20.00").currency(Currency.USD).cardNumber(VALID_CARD).build();

        assertEquals(PaymentStatus.DECLINED, paypal.charge(noEmail).getStatus());
    }

    @Test
    void unsupportedCurrencyIsDeclinedByAdapter() {
        PaymentResult result = stripe.charge(request("100.00", Currency.TRY, VALID_CARD, 1));

        assertEquals(PaymentStatus.DECLINED, result.getStatus());
        assertFalse(result.getTrace().get(0).passed());
    }

    // ---------- Refunds ----------

    @Test
    void stripeRefundSucceeds() {
        PaymentResult charge = stripe.charge(request("100.50", Currency.USD, VALID_CARD, 1));
        PaymentResult refund = stripe.refund(refundOf(charge, new BigDecimal("100.50")));

        assertEquals(PaymentStatus.REFUNDED, refund.getStatus());
        assertTrue(refund.getTransactionId().startsWith("re_"));
        assertTrue(firstStepDetails(refund).contains("10050 cents"));
    }

    @Test
    void paypalRefundSucceeds() {
        PaymentResult charge = paypal.charge(request("80.25", Currency.USD, VALID_CARD, 1));
        PaymentResult refund = paypal.refund(refundOf(charge, new BigDecimal("80.25")));

        assertEquals(PaymentStatus.REFUNDED, refund.getStatus());
        assertTrue(refund.getTransactionId().startsWith("PPR-"));
    }

    @Test
    void iyzicoRefundSucceeds() {
        PaymentResult charge = iyzico.charge(request("750.00", Currency.TRY, VALID_CARD, 3));
        PaymentResult refund = iyzico.refund(refundOf(charge, new BigDecimal("750.00")));

        assertEquals(PaymentStatus.REFUNDED, refund.getStatus());
        assertTrue(refund.getTransactionId().startsWith("IYZR-"));
    }

    @Test
    void partialRefundsCannotExceedOriginalAmount() {
        PaymentResult charge = stripe.charge(request("100.00", Currency.USD, VALID_CARD, 1));

        assertEquals(PaymentStatus.REFUNDED,
                stripe.refund(refundOf(charge, new BigDecimal("60.00"))).getStatus());
        PaymentResult tooMuch = stripe.refund(refundOf(charge, new BigDecimal("60.00")));

        assertFalse(tooMuch.isSuccess());
        assertEquals(PaymentStatus.DECLINED, tooMuch.getStatus(), "a permanent rejection must not be retryable");
    }

    @Test
    void refundOfUnknownTransactionFails() {
        RefundRequest bogus = new RefundRequest("ADMIN-KEY-001", "ch_does_not_exist", "Stripe",
                new BigDecimal("10.00"), Currency.USD, "test");

        PaymentResult result = stripe.refund(bogus);
        assertFalse(result.isSuccess());
        assertEquals(PaymentStatus.DECLINED, result.getStatus());
    }

    @Test
    void doubleRefundIsDeclinedByEveryProvider() {
        PaymentResult s = stripe.charge(request("50.00", Currency.USD, VALID_CARD, 1));
        PaymentResult p = paypal.charge(request("50.00", Currency.USD, VALID_CARD, 1));
        PaymentResult i = iyzico.charge(request("50.00", Currency.TRY, VALID_CARD, 1));

        stripe.refund(refundOf(s, new BigDecimal("50.00")));
        paypal.refund(refundOf(p, new BigDecimal("50.00")));
        iyzico.refund(refundOf(i, new BigDecimal("50.00")));

        assertEquals(PaymentStatus.DECLINED, stripe.refund(refundOf(s, new BigDecimal("50.00"))).getStatus());
        assertEquals(PaymentStatus.DECLINED, paypal.refund(refundOf(p, new BigDecimal("50.00"))).getStatus());
        assertEquals(PaymentStatus.DECLINED, iyzico.refund(refundOf(i, new BigDecimal("50.00"))).getStatus());
    }

    @Test
    void transientRefundFailureStaysRetryable() {
        PaymentResult charge = stripe.charge(request("20.00", Currency.USD, VALID_CARD, 1));
        stripe.getSdk().setFailNextAttempts(1);

        assertEquals(PaymentStatus.PROVIDER_ERROR, stripe.refund(refundOf(charge, new BigDecimal("20.00"))).getStatus());
        assertEquals(PaymentStatus.REFUNDED, stripe.refund(refundOf(charge, new BigDecimal("20.00"))).getStatus());
    }

    @Test
    void stripeDeclinesAmountThatOverflowsIntCents() {
        PaymentResult result = stripe.charge(request("30000000.00", Currency.USD, VALID_CARD, 1));

        assertEquals(PaymentStatus.DECLINED, result.getStatus());
        assertFalse(result.getTrace().get(0).passed());
    }

    // ---------- Outage simulation ----------

    @Test
    void outageMakesProvidersUnavailableAndReturnsProviderError() {
        stripe.getSdk().setOnline(false);
        paypal.getSdk().setServiceUp(false);
        iyzico.getSdk().setActive(false);

        assertFalse(stripe.isAvailable());
        assertFalse(paypal.isAvailable());
        assertFalse(iyzico.isAvailable());

        PaymentResult s = stripe.charge(request("10.00", Currency.USD, VALID_CARD, 1));
        PaymentResult p = paypal.charge(request("10.00", Currency.USD, VALID_CARD, 1));
        PaymentResult i = iyzico.charge(request("10.00", Currency.TRY, VALID_CARD, 1));

        for (PaymentResult r : List.of(s, p, i)) {
            assertEquals(PaymentStatus.PROVIDER_ERROR, r.getStatus());
            assertFalse(r.getTrace().get(0).passed());
        }
    }

    @Test
    void providerRecoversAfterOutageEnds() {
        stripe.getSdk().setOnline(false);
        assertEquals(PaymentStatus.PROVIDER_ERROR,
                stripe.charge(request("10.00", Currency.USD, VALID_CARD, 1)).getStatus());

        stripe.getSdk().setOnline(true);
        assertTrue(stripe.isAvailable());
        assertEquals(PaymentStatus.SUCCESS,
                stripe.charge(request("10.00", Currency.USD, VALID_CARD, 1)).getStatus());
    }

    @Test
    void refundDuringOutageReturnsProviderError() {
        PaymentResult charge = stripe.charge(request("10.00", Currency.USD, VALID_CARD, 1));
        stripe.getSdk().setOnline(false);

        PaymentResult refund = stripe.refund(refundOf(charge, new BigDecimal("10.00")));

        assertEquals(PaymentStatus.PROVIDER_ERROR, refund.getStatus());
    }

    // ---------- Transient failure simulation ----------

    @Test
    void stripeTransientFailuresThenSuccess() {
        stripe.getSdk().setFailNextAttempts(2);
        PaymentRequest req = request("25.00", Currency.USD, VALID_CARD, 1);

        assertEquals(PaymentStatus.PROVIDER_ERROR, stripe.charge(req).getStatus());
        assertEquals(PaymentStatus.PROVIDER_ERROR, stripe.charge(req).getStatus());
        assertEquals(PaymentStatus.SUCCESS, stripe.charge(req).getStatus());
        assertTrue(stripe.isAvailable(), "transient failure must not mark the provider as offline");
    }

    @Test
    void paypalTransientFailuresThenSuccess() {
        paypal.getSdk().setFailNextAttempts(1);
        PaymentRequest req = request("25.00", Currency.USD, VALID_CARD, 1);

        assertEquals(PaymentStatus.PROVIDER_ERROR, paypal.charge(req).getStatus());
        assertEquals(PaymentStatus.SUCCESS, paypal.charge(req).getStatus());
    }

    @Test
    void iyzicoTransientFailuresThenSuccess() {
        iyzico.getSdk().setFailNextAttempts(3);
        PaymentRequest req = request("25.00", Currency.TRY, VALID_CARD, 1);

        for (int i = 0; i < 3; i++) {
            assertEquals(PaymentStatus.PROVIDER_ERROR, iyzico.charge(req).getStatus());
        }
        assertEquals(PaymentStatus.SUCCESS, iyzico.charge(req).getStatus());
    }

    // ---------- Integration with Strategy + Core ----------

    @Test
    void currencyBasedStrategyRoutesToTheCorrectRealAdapter() {
        List<PaymentProvider> providers = List.of(stripe, paypal, iyzico);
        CorePaymentProcessor core = new CorePaymentProcessor(providers, new CurrencyBasedStrategy());

        PaymentResult tryResult = core.processPayment(request("300.00", Currency.TRY, VALID_CARD, 3));
        PaymentResult gbpResult = core.processPayment(request("300.00", Currency.GBP, VALID_CARD, 1));

        assertEquals("Iyzico", tryResult.getProviderName());
        assertEquals("Stripe", gbpResult.getProviderName());
        // Trace shows both layers: Strategy first, Adapter after it.
        List<PipelineStep> trace = tryResult.getTrace();
        assertEquals("Strategy", trace.get(0).stage());
        assertEquals("Adapter", trace.get(1).stage());
    }

    @Test
    void lowestFeeStrategyFailsOverWhenCheapestProviderIsDown() {
        List<PaymentProvider> providers = List.of(stripe, paypal, iyzico);
        CorePaymentProcessor core = new CorePaymentProcessor(providers, new LowestFeeStrategy());

        PaymentResult normal = core.processPayment(request("200.00", Currency.USD, VALID_CARD, 1));
        assertEquals("Iyzico", normal.getProviderName()); // 2.0% beats Stripe 2.9%+0.30 and PayPal 3.5%

        iyzico.getSdk().setActive(false);
        PaymentResult failover = core.processPayment(request("200.00", Currency.USD, VALID_CARD, 1));
        assertEquals("Stripe", failover.getProviderName()); // 6.10 vs PayPal 7.00
        assertTrue(failover.isSuccess());
    }
}
