package com.paymentgateway.decorator;

import com.paymentgateway.core.CorePaymentProcessor;
import com.paymentgateway.core.PaymentProcessor;
import com.paymentgateway.model.Currency;
import com.paymentgateway.model.PaymentRequest;
import com.paymentgateway.model.PaymentResult;
import com.paymentgateway.model.PaymentStatus;
import com.paymentgateway.model.PipelineStep;
import com.paymentgateway.model.RefundRequest;
import com.paymentgateway.strategy.LowestFeeStrategy;
import com.paymentgateway.support.StubPaymentProvider;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for the Decorator Pattern layer: Logging, FraudCheck, Retry and their combination.
 */
class DecoratorTest {

    private static final String RAW_CARD = "4111111111114242";

    private static PaymentRequest request(String amount, String card, String email) {
        return PaymentRequest.builder()
                .apiKey("MERCHANT-KEY-001")
                .amount(amount)
                .currency(Currency.USD)
                .cardNumber(card)
                .customerEmail(email)
                .build();
    }

    private static PaymentRequest safeRequest() {
        return request("100.00", "4111-1111-1111-4242", "buyer@example.com");
    }

    // ------------------------------------------------------------- FraudCheck

    @Test
    void fraudCheckBlocksHighAmountWithoutCallingWrapped() {
        ScriptedProcessor inner = ScriptedProcessor.alwaysSucceeds();
        PaymentProcessor fraud = new FraudCheckDecorator(inner);

        PaymentResult result = fraud.processPayment(request("15000.00", RAW_CARD, "buyer@example.com"));

        assertEquals(PaymentStatus.BLOCKED_BY_FRAUD, result.getStatus());
        assertEquals(0, inner.paymentCalls, "wrapped processor must not be called for a risky payment");
        assertEquals(1, result.getTrace().size());
        assertFalse(result.getTrace().get(0).passed());
        assertEquals("FraudCheckDecorator", result.getTrace().get(0).component());
    }

    @Test
    void fraudCheckBlocksBlacklistedCardAndEmail() {
        ScriptedProcessor inner = ScriptedProcessor.alwaysSucceeds();
        PaymentProcessor fraud = new FraudCheckDecorator(inner);

        PaymentResult byCard = fraud.processPayment(request("50.00", "6666-1234-5678-9012", "buyer@example.com"));
        PaymentResult byEmail = fraud.processPayment(request("50.00", RAW_CARD, "FRAUD@bad.com"));

        assertEquals(PaymentStatus.BLOCKED_BY_FRAUD, byCard.getStatus());
        assertEquals(PaymentStatus.BLOCKED_BY_FRAUD, byEmail.getStatus());
        assertFalse(byCard.getMessage().contains("6666123456789012"), "raw card must not leak into the message");
        assertEquals(0, inner.paymentCalls);
    }

    @Test
    void fraudCheckPassesSafePaymentAndPrependsStep() {
        ScriptedProcessor inner = ScriptedProcessor.alwaysSucceeds();
        PaymentProcessor fraud = new FraudCheckDecorator(inner);

        PaymentResult result = fraud.processPayment(safeRequest());

        assertEquals(PaymentStatus.SUCCESS, result.getStatus());
        assertEquals(1, inner.paymentCalls);
        PipelineStep first = result.getTrace().get(0);
        assertTrue(first.passed());
        assertEquals("FraudCheckDecorator", first.component());
    }

    @Test
    void fraudCheckAllowsAmountExactlyAtLimit() {
        ScriptedProcessor inner = ScriptedProcessor.alwaysSucceeds();
        PaymentResult result = new FraudCheckDecorator(inner)
                .processPayment(request("10000.00", RAW_CARD, "buyer@example.com"));

        assertEquals(PaymentStatus.SUCCESS, result.getStatus());
    }

    // ------------------------------------------------------------- Logging

    @Test
    void loggingWritesMaskedCardAndNeverTheRawNumber() {
        LoggingDecorator logging = new LoggingDecorator(ScriptedProcessor.alwaysSucceeds());

        PaymentResult result = logging.processPayment(safeRequest());

        List<String> logs = logging.getAuditLogs();
        assertEquals(2, logs.size(), "one START and one END line expected");
        assertTrue(logs.stream().anyMatch(l -> l.contains("****-****-****-4242")));
        assertTrue(logs.stream().noneMatch(l -> l.contains(RAW_CARD) || l.contains("4111-1111-1111-4242")));

        PipelineStep last = result.getTrace().get(result.getTrace().size() - 1);
        assertEquals("LoggingDecorator", last.component());
        assertTrue(last.details().contains("****-****-****-4242"));
        assertFalse(last.details().contains(RAW_CARD));
    }

    @Test
    void loggingSharesAuditSinkAcrossInstancesAndLogsRefunds() {
        List<String> sink = new java.util.ArrayList<>();
        new LoggingDecorator(ScriptedProcessor.alwaysSucceeds(), sink).processPayment(safeRequest());
        new LoggingDecorator(ScriptedProcessor.alwaysSucceeds(), sink).processRefund(
                new RefundRequest("ADMIN-KEY-001", "TX-1", "Stripe", new BigDecimal("10.00"), Currency.USD, "test"));

        assertEquals(4, sink.size());
        assertTrue(sink.get(2).contains("REFUND START"));
    }

    @Test
    void loggingRecordsErrorLineAndRethrowsWhenWrappedFails() {
        PaymentProcessor exploding = new PaymentProcessor() {
            @Override
            public PaymentResult processPayment(PaymentRequest request) {
                throw new IllegalStateException("boom");
            }

            @Override
            public PaymentResult processRefund(RefundRequest request) {
                throw new IllegalStateException("boom");
            }
        };
        LoggingDecorator logging = new LoggingDecorator(exploding);

        assertThrows(IllegalStateException.class, () -> logging.processPayment(safeRequest()));
        assertEquals(2, logging.getAuditLogs().size());
        assertTrue(logging.getAuditLogs().get(1).contains("PAYMENT ERROR"));
    }

    // ------------------------------------------------------------- Retry

    @Test
    void retryRecoversAfterTwoTransientFailures() {
        ScriptedProcessor inner = ScriptedProcessor.of(
                PaymentStatus.PROVIDER_ERROR, PaymentStatus.PROVIDER_ERROR, PaymentStatus.SUCCESS);
        PaymentProcessor retry = new RetryDecorator(inner, 3);

        PaymentResult result = retry.processPayment(safeRequest());

        assertEquals(PaymentStatus.SUCCESS, result.getStatus());
        assertEquals(3, inner.paymentCalls);
        PipelineStep step = result.getTrace().get(0);
        assertEquals("RetryDecorator", step.component());
        assertTrue(step.passed());
        assertTrue(step.details().contains("attempt 3/4"), step.details());
    }

    @Test
    void retryGivesUpAfterMaxRetries() {
        ScriptedProcessor inner = ScriptedProcessor.of(PaymentStatus.PROVIDER_ERROR);
        PaymentProcessor retry = new RetryDecorator(inner, 2);

        PaymentResult result = retry.processPayment(safeRequest());

        assertEquals(PaymentStatus.PROVIDER_ERROR, result.getStatus());
        assertEquals(3, inner.paymentCalls, "1 initial attempt + 2 retries");
        assertFalse(result.getTrace().get(0).passed());
    }

    @Test
    void retryDoesNotRetryDeclinedPayments() {
        ScriptedProcessor inner = ScriptedProcessor.of(PaymentStatus.DECLINED, PaymentStatus.SUCCESS);
        PaymentResult result = new RetryDecorator(inner, 3).processPayment(safeRequest());

        assertEquals(PaymentStatus.DECLINED, result.getStatus());
        assertEquals(1, inner.paymentCalls, "a declined card must never be charged twice");
    }

    @Test
    void retryAlsoAppliesToRefunds() {
        ScriptedProcessor inner = ScriptedProcessor.of(PaymentStatus.PROVIDER_ERROR, PaymentStatus.REFUNDED);
        PaymentResult result = new RetryDecorator(inner, 3).processRefund(
                new RefundRequest("ADMIN-KEY-001", "TX-1", "Stripe", new BigDecimal("10.00"), Currency.USD, "test"));

        assertEquals(PaymentStatus.REFUNDED, result.getStatus());
        assertEquals(2, inner.refundCalls);
    }

    @Test
    void retryRejectsNegativeMaxRetries() {
        assertThrows(IllegalArgumentException.class,
                () -> new RetryDecorator(ScriptedProcessor.alwaysSucceeds(), -1));
    }

    // ------------------------------------------------------------- Combination

    @Test
    void fullChainLoggingFraudRetryCoreWorksTogether() {
        StubPaymentProvider stripe = new StubPaymentProvider("Stripe", new BigDecimal("0.029"),
                Set.of(Currency.USD), 0.99, true);
        CorePaymentProcessor core = new CorePaymentProcessor(List.of(stripe), new LowestFeeStrategy());
        LoggingDecorator chain = new LoggingDecorator(new FraudCheckDecorator(new RetryDecorator(core, 3)));

        PaymentResult result = chain.processPayment(safeRequest());

        assertEquals(PaymentStatus.SUCCESS, result.getStatus());
        List<String> components = result.getTrace().stream().map(PipelineStep::component).toList();
        assertEquals(List.of("FraudCheckDecorator", "RetryDecorator", "Lowest Fee", "StripeStub", "LoggingDecorator"),
                components);
        assertEquals(1, stripe.getChargeCallCount());
        assertEquals(2, chain.getAuditLogs().size());
    }

    @Test
    void fraudOutsideRetryMeansFraudulentPaymentIsNeverRetriedButStillLogged() {
        ScriptedProcessor inner = ScriptedProcessor.of(PaymentStatus.PROVIDER_ERROR);
        LoggingDecorator chain = new LoggingDecorator(new FraudCheckDecorator(new RetryDecorator(inner, 3)));

        PaymentResult result = chain.processPayment(request("50000.00", RAW_CARD, "buyer@example.com"));

        assertEquals(PaymentStatus.BLOCKED_BY_FRAUD, result.getStatus());
        assertEquals(0, inner.paymentCalls);
        assertTrue(chain.getAuditLogs().get(1).contains("BLOCKED_BY_FRAUD"));
    }

    @Test
    void decoratorRejectsNullComponent() {
        assertThrows(NullPointerException.class, () -> new LoggingDecorator(null));
    }

    // ------------------------------------------------------------- test double

    /** Fake component returning a scripted sequence of statuses (the last one repeats). */
    private static final class ScriptedProcessor implements PaymentProcessor {
        private final Deque<PaymentStatus> script;
        private PaymentStatus last;
        int paymentCalls;
        int refundCalls;

        private ScriptedProcessor(PaymentStatus... statuses) {
            this.script = new ArrayDeque<>(List.of(statuses));
            this.last = statuses[statuses.length - 1];
        }

        static ScriptedProcessor of(PaymentStatus... statuses) {
            return new ScriptedProcessor(statuses);
        }

        static ScriptedProcessor alwaysSucceeds() {
            return new ScriptedProcessor(PaymentStatus.SUCCESS);
        }

        private PaymentStatus next() {
            if (!script.isEmpty()) {
                last = script.poll();
            }
            return last;
        }

        @Override
        public PaymentResult processPayment(PaymentRequest request) {
            paymentCalls++;
            return toResult(next(), request.getAmount(), request.getCurrency(), "TX-" + paymentCalls);
        }

        @Override
        public PaymentResult processRefund(RefundRequest request) {
            refundCalls++;
            return toResult(next(), request.getAmount(), request.getCurrency(), "REF-" + refundCalls);
        }

        private static PaymentResult toResult(PaymentStatus status, BigDecimal amount, Currency currency, String id) {
            PipelineStep step = new PipelineStep("Core", "ScriptedProcessor",
                    status == PaymentStatus.SUCCESS || status == PaymentStatus.REFUNDED, status.name(), null);
            return switch (status) {
                case SUCCESS -> PaymentResult.success(id, "Fake", amount, BigDecimal.ONE, currency, "ok", List.of(step));
                case REFUNDED -> PaymentResult.refunded(id, "Fake", amount, currency, "refunded", List.of(step));
                default -> PaymentResult.failure("Fake", status, amount, currency, status.name(), List.of(step));
            };
        }
    }
}
