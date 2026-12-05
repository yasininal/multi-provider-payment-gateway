package com.paymentgateway.proxy;

import com.paymentgateway.core.CorePaymentProcessor;
import com.paymentgateway.model.Currency;
import com.paymentgateway.model.PaymentRequest;
import com.paymentgateway.model.PaymentResult;
import com.paymentgateway.model.PaymentStatus;
import com.paymentgateway.model.RefundRequest;
import com.paymentgateway.strategy.LowestFeeStrategy;
import com.paymentgateway.support.StubPaymentProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for the Protection Proxy (PaymentGatewayProxy), RBAC policy, and RateLimiter.
 */
class ProxyTest {

    private StubPaymentProvider stripe;
    private CorePaymentProcessor coreProcessor;
    private MutableClock testClock;
    private PaymentGatewayProxy proxy;

    @BeforeEach
    void setUp() {
        stripe = new StubPaymentProvider("Stripe", new BigDecimal("0.029"),
                Set.of(Currency.USD, Currency.EUR), 0.99, true);
        coreProcessor = new CorePaymentProcessor(List.of(stripe), new LowestFeeStrategy());
        testClock = new MutableClock(Instant.parse("2026-12-05T10:00:00Z"));
        RateLimiter rateLimiter = new RateLimiter(3, Duration.ofSeconds(10), testClock);
        proxy = new PaymentGatewayProxy(coreProcessor, new AccessControlPolicy(), rateLimiter);
    }

    private PaymentRequest paymentWithKey(String apiKey) {
        return PaymentRequest.builder()
                .apiKey(apiKey)
                .amount("75.00")
                .currency(Currency.USD)
                .cardNumber("4111111111114242")
                .customerEmail("buyer@example.com")
                .build();
    }

    private RefundRequest refundWithKey(String apiKey) {
        return new RefundRequest(
                apiKey, "STRIPE-TX-1", "Stripe",
                new BigDecimal("75.00"), Currency.USD, "Duplicate charge"
        );
    }

    @Test
    void proxy_blocksInvalidApiKeyWithoutCallingRealProcessor() {
        PaymentResult result = proxy.processPayment(paymentWithKey("INVALID-KEY-999"));

        assertFalse(result.isSuccess());
        assertEquals(PaymentStatus.BLOCKED_BY_PROXY, result.getStatus());
        assertEquals(0, stripe.getChargeCallCount(), "Blocked request must never reach the real provider");
        assertEquals(1, result.getTrace().size());
        assertFalse(result.getTrace().get(0).passed());
    }

    @Test
    void proxy_blocksGuestRoleFromProcessingPayments() {
        PaymentResult result = proxy.processPayment(paymentWithKey(AccessControlPolicy.DEFAULT_GUEST_KEY));

        assertFalse(result.isSuccess());
        assertEquals(PaymentStatus.BLOCKED_BY_PROXY, result.getStatus());
        assertEquals(0, stripe.getChargeCallCount());
    }

    @Test
    void proxy_allowsMerchantPaymentAndPrependsProxyStepFirst() {
        PaymentResult result = proxy.processPayment(paymentWithKey(AccessControlPolicy.DEFAULT_MERCHANT_KEY));

        assertTrue(result.isSuccess());
        assertEquals(PaymentStatus.SUCCESS, result.getStatus());
        assertEquals(1, stripe.getChargeCallCount());
        assertEquals(3, result.getTrace().size());
        assertEquals("Proxy", result.getTrace().get(0).stage());
        assertEquals("Strategy", result.getTrace().get(1).stage());
        assertEquals("Adapter", result.getTrace().get(2).stage());
    }

    @Test
    void proxy_blocksMerchantFromIssuingRefunds() {
        PaymentResult result = proxy.processRefund(refundWithKey(AccessControlPolicy.DEFAULT_MERCHANT_KEY));

        assertFalse(result.isSuccess());
        assertEquals(PaymentStatus.BLOCKED_BY_PROXY, result.getStatus());
        assertEquals(0, stripe.getRefundCallCount(), "MERCHANT must not trigger refunds");
    }

    @Test
    void proxy_allowsAdminToIssueRefunds() {
        PaymentResult result = proxy.processRefund(refundWithKey(AccessControlPolicy.DEFAULT_ADMIN_KEY));

        assertTrue(result.isSuccess());
        assertEquals(PaymentStatus.REFUNDED, result.getStatus());
        assertEquals(1, stripe.getRefundCallCount());
        assertEquals("Proxy", result.getTrace().get(0).stage());
    }

    @Test
    void proxy_enforcesRateLimitAndRecoversAfterTimeWindowPasses() {
        // Limit is 3 requests per 10 seconds
        assertTrue(proxy.processPayment(paymentWithKey(AccessControlPolicy.DEFAULT_MERCHANT_KEY)).isSuccess());
        assertTrue(proxy.processPayment(paymentWithKey(AccessControlPolicy.DEFAULT_MERCHANT_KEY)).isSuccess());
        assertTrue(proxy.processPayment(paymentWithKey(AccessControlPolicy.DEFAULT_MERCHANT_KEY)).isSuccess());

        // 4th request within the same window must be blocked by proxy
        PaymentResult blocked = proxy.processPayment(paymentWithKey(AccessControlPolicy.DEFAULT_MERCHANT_KEY));
        assertEquals(PaymentStatus.BLOCKED_BY_PROXY, blocked.getStatus());
        assertEquals(3, stripe.getChargeCallCount(), "Rate-limited 4th call must not reach provider");

        // Advance clock past the 10-second window -> next request succeeds again
        testClock.advanceSeconds(11);
        PaymentResult allowedAgain = proxy.processPayment(paymentWithKey(AccessControlPolicy.DEFAULT_MERCHANT_KEY));
        assertTrue(allowedAgain.isSuccess());
        assertEquals(4, stripe.getChargeCallCount());
    }

    /**
     * Minimal controllable Clock used in unit tests to verify rate-limit window expiration deterministically.
     */
    private static final class MutableClock extends Clock {
        private Instant current;

        private MutableClock(Instant initial) {
            this.current = initial;
        }

        void advanceSeconds(long seconds) {
            this.current = this.current.plusSeconds(seconds);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }
}
