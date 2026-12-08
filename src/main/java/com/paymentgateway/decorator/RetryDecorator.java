package com.paymentgateway.decorator;

import com.paymentgateway.core.PaymentProcessor;
import com.paymentgateway.model.PaymentRequest;
import com.paymentgateway.model.PaymentResult;
import com.paymentgateway.model.PaymentStatus;
import com.paymentgateway.model.PipelineStep;
import com.paymentgateway.model.RefundRequest;

import java.util.function.Supplier;

/**
 * ConcreteDecorator that transparently retries transient provider failures.
 *
 * Only {@link PaymentStatus#PROVIDER_ERROR} is treated as retryable (network error, outage).
 * Final outcomes such as SUCCESS, DECLINED or BLOCKED_BY_FRAUD stop immediately, so a declined
 * card is never charged twice. The total attempt count is recorded as a PipelineStep.
 */
public class RetryDecorator extends PaymentProcessorDecorator {

    public static final int DEFAULT_MAX_RETRIES = 3;

    private final int maxRetries;

    public RetryDecorator(PaymentProcessor wrapped) {
        this(wrapped, DEFAULT_MAX_RETRIES);
    }

    /**
     * @param maxRetries how many extra attempts are made after the first one fails (0 = no retry)
     */
    public RetryDecorator(PaymentProcessor wrapped, int maxRetries) {
        super(wrapped);
        if (maxRetries < 0) {
            throw new IllegalArgumentException("maxRetries must not be negative");
        }
        this.maxRetries = maxRetries;
    }

    @Override
    public PaymentResult processPayment(PaymentRequest request) {
        return executeWithRetry(() -> wrapped.processPayment(request), "payment");
    }

    @Override
    public PaymentResult processRefund(RefundRequest request) {
        return executeWithRetry(() -> wrapped.processRefund(request), "refund");
    }

    private PaymentResult executeWithRetry(Supplier<PaymentResult> call, String operation) {
        int maxAttempts = maxRetries + 1;
        int attempt = 0;
        PaymentResult result;
        do {
            attempt++;
            result = call.get();
        } while (isRetryable(result) && attempt < maxAttempts);

        PipelineStep step;
        if (!isRetryable(result)) {
            String details = attempt == 1
                    ? "First " + operation + " attempt completed with " + result.getStatus() + " (no retry needed)"
                    : "Recovered: " + operation + " completed with " + result.getStatus()
                      + " on attempt " + attempt + "/" + maxAttempts + " after " + (attempt - 1) + " transient failure(s)";
            step = PipelineStep.passed("Decorator", "RetryDecorator", details);
        } else {
            step = PipelineStep.failed("Decorator", "RetryDecorator",
                    "Gave up: " + operation + " still " + result.getStatus() + " after " + attempt + " attempt(s)");
        }
        return result.withPrependedStep(step);
    }

    private static boolean isRetryable(PaymentResult result) {
        return result.getStatus() == PaymentStatus.PROVIDER_ERROR;
    }

    public int getMaxRetries() {
        return maxRetries;
    }
}
