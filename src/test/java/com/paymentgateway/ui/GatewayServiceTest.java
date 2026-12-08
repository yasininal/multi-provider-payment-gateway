package com.paymentgateway.ui;

import com.paymentgateway.core.PaymentProcessor;
import com.paymentgateway.model.Currency;
import com.paymentgateway.model.PaymentRequest;
import com.paymentgateway.model.PaymentResult;
import com.paymentgateway.model.PaymentStatus;
import com.paymentgateway.model.PipelineStep;
import com.paymentgateway.model.RefundRequest;
import com.paymentgateway.proxy.AccessControlPolicy;
import com.paymentgateway.strategy.ManualSelectionStrategy;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests: Proxy + Decorators + Strategy + real simulated Adapters, wired as in the GUI.
 */
class GatewayServiceTest {

    private final GatewayService gateway = new GatewayService();

    private static PaymentRequest usd(String apiKey, String amount) {
        return PaymentRequest.builder()
                .apiKey(apiKey)
                .amount(amount)
                .currency(Currency.USD)
                .cardNumber("4111-1111-1111-4242")
                .customerEmail("buyer@example.com")
                .build();
    }

    @Test
    void endToEndTraceGoesThroughEveryLayerInOrder() {
        PaymentProcessor pipeline = gateway.buildPipeline(true, true, true);

        PaymentResult result = pipeline.processPayment(usd(AccessControlPolicy.DEFAULT_MERCHANT_KEY, "100.50"));

        assertEquals(PaymentStatus.SUCCESS, result.getStatus());
        assertEquals("Stripe", result.getProviderName());
        List<String> stages = result.getTrace().stream().map(PipelineStep::stage).toList();
        assertEquals(List.of("Proxy", "Decorator", "Decorator", "Strategy", "Adapter", "Decorator"), stages);
        assertEquals(2, gateway.getAuditLog().size());
    }

    @Test
    void retryDecoratorRecoversFromTransientStripeFailures() {
        gateway.injectTransientFailures("Stripe", 2);

        PaymentResult result = gateway.buildPipeline(false, false, true)
                .processPayment(usd(AccessControlPolicy.DEFAULT_ADMIN_KEY, "20.00"));

        assertEquals(PaymentStatus.SUCCESS, result.getStatus());
        assertTrue(result.getTrace().stream().anyMatch(s -> s.details().contains("attempt 3/4")));
    }

    @Test
    void withoutRetryTransientFailureSurfacesAsProviderError() {
        gateway.injectTransientFailures("Stripe", 1);

        PaymentResult result = gateway.buildPipeline(false, false, false)
                .processPayment(usd(AccessControlPolicy.DEFAULT_ADMIN_KEY, "20.00"));

        assertEquals(PaymentStatus.PROVIDER_ERROR, result.getStatus());
    }

    @Test
    void fraudIsBlockedOnlyWhenDecoratorIsEnabled() {
        PaymentRequest risky = usd(AccessControlPolicy.DEFAULT_ADMIN_KEY, "15000.00");

        assertEquals(PaymentStatus.BLOCKED_BY_FRAUD,
                gateway.buildPipeline(false, true, false).processPayment(risky).getStatus());
        assertEquals(PaymentStatus.SUCCESS,
                gateway.buildPipeline(false, false, false).processPayment(risky).getStatus());
    }

    @Test
    void outageWithCurrencyStrategyFailsOverToAnotherProvider() {
        gateway.setOutage("Stripe", true);

        PaymentResult result = gateway.buildPipeline(true, true, true)
                .processPayment(usd(AccessControlPolicy.DEFAULT_ADMIN_KEY, "30.00"));

        assertEquals(PaymentStatus.SUCCESS, result.getStatus());
        assertNotEquals("Stripe", result.getProviderName());
    }

    @Test
    void manualSelectionOfOfflineProviderFailsAndRetryGivesUp() {
        gateway.setStrategy(new ManualSelectionStrategy());
        gateway.setOutage("PayPal", true);
        PaymentRequest request = PaymentRequest.builder()
                .apiKey(AccessControlPolicy.DEFAULT_ADMIN_KEY).amount("10.00").currency(Currency.EUR)
                .cardNumber("4111111111114242").customerEmail("buyer@example.com")
                .preferredProvider("PayPal").build();

        PaymentResult result = gateway.buildPipeline(false, false, true).processPayment(request);

        assertEquals(PaymentStatus.PROVIDER_ERROR, result.getStatus());
        assertTrue(result.getTrace().stream().anyMatch(s -> s.component().equals("RetryDecorator") && !s.passed()));
    }

    @Test
    void adminCanRefundButMerchantIsBlockedByProxy() {
        PaymentProcessor pipeline = gateway.buildPipeline(true, true, true);
        PaymentResult paid = pipeline.processPayment(usd(AccessControlPolicy.DEFAULT_MERCHANT_KEY, "40.00"));

        RefundRequest byMerchant = new RefundRequest(AccessControlPolicy.DEFAULT_MERCHANT_KEY,
                paid.getTransactionId(), paid.getProviderName(), paid.getAmount(), paid.getCurrency(), "test");
        RefundRequest byAdmin = new RefundRequest(AccessControlPolicy.DEFAULT_ADMIN_KEY,
                paid.getTransactionId(), paid.getProviderName(), paid.getAmount(), paid.getCurrency(), "test");

        assertEquals(PaymentStatus.BLOCKED_BY_PROXY, pipeline.processRefund(byMerchant).getStatus());
        assertEquals(PaymentStatus.REFUNDED, pipeline.processRefund(byAdmin).getStatus());
    }

    @Test
    void doubleRefundIsDeclinedOnceAndNotRetried() {
        PaymentProcessor pipeline = gateway.buildPipeline(true, true, true);
        PaymentResult paid = pipeline.processPayment(usd(AccessControlPolicy.DEFAULT_ADMIN_KEY, "25.00"));
        RefundRequest refund = new RefundRequest(AccessControlPolicy.DEFAULT_ADMIN_KEY,
                paid.getTransactionId(), paid.getProviderName(), paid.getAmount(), paid.getCurrency(), "test");

        assertEquals(PaymentStatus.REFUNDED, pipeline.processRefund(refund).getStatus());
        PaymentResult second = pipeline.processRefund(refund);

        assertEquals(PaymentStatus.DECLINED, second.getStatus());
        assertTrue(second.getTrace().stream().anyMatch(s ->
                s.component().equals("RetryDecorator") && s.details().contains("First refund attempt")));
    }

    @Test
    void rateLimitPersistsAcrossRebuiltPipelinesAndCanBeReset() {
        for (int i = 0; i < 5; i++) {
            gateway.buildPipeline(false, false, false).processPayment(usd(AccessControlPolicy.DEFAULT_ADMIN_KEY, "1.00"));
        }
        PaymentRequest sixth = usd(AccessControlPolicy.DEFAULT_ADMIN_KEY, "1.00");
        assertEquals(PaymentStatus.BLOCKED_BY_PROXY,
                gateway.buildPipeline(false, false, false).processPayment(sixth).getStatus());

        gateway.resetRateLimit();
        assertEquals(PaymentStatus.SUCCESS,
                gateway.buildPipeline(false, false, false).processPayment(sixth).getStatus());
    }

    @Test
    void describePipelineReflectsToggles() {
        assertEquals("Proxy -> Logging -> FraudCheck -> Retry -> Core(Strategy) -> Adapter",
                GatewayService.describePipeline(true, true, true));
        assertEquals("Proxy -> Core(Strategy) -> Adapter", GatewayService.describePipeline(false, false, false));
    }
}
