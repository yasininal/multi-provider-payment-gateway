package com.paymentgateway.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Immutable unified response returned by every layer of the gateway (Adapter, Core, Decorator, Proxy).
 * Carries both the transaction outcome and the full PipelineStep trace for observability.
 */
public final class PaymentResult {

    private final String transactionId;
    private final String providerName;
    private final PaymentStatus status;
    private final BigDecimal amount;
    private final BigDecimal fee;
    private final Currency currency;
    private final String message;
    private final Instant timestamp;
    private final List<PipelineStep> trace;

    private PaymentResult(
            String transactionId,
            String providerName,
            PaymentStatus status,
            BigDecimal amount,
            BigDecimal fee,
            Currency currency,
            String message,
            Instant timestamp,
            List<PipelineStep> trace
    ) {
        this.transactionId = transactionId == null ? "NONE" : transactionId;
        this.providerName = providerName == null ? "N/A" : providerName;
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.amount = amount == null ? BigDecimal.ZERO : amount;
        this.fee = fee == null ? BigDecimal.ZERO : fee;
        this.currency = Objects.requireNonNull(currency, "currency must not be null");
        this.message = message == null ? "" : message;
        this.timestamp = timestamp == null ? Instant.now() : timestamp;
        this.trace = trace == null
                ? List.of()
                : Collections.unmodifiableList(new ArrayList<>(trace));
    }

    public static PaymentResult success(
            String transactionId,
            String providerName,
            BigDecimal amount,
            BigDecimal fee,
            Currency currency,
            String message,
            List<PipelineStep> trace
    ) {
        return new PaymentResult(transactionId, providerName, PaymentStatus.SUCCESS,
                amount, fee, currency, message, Instant.now(), trace);
    }

    public static PaymentResult refunded(
            String transactionId,
            String providerName,
            BigDecimal amount,
            Currency currency,
            String message,
            List<PipelineStep> trace
    ) {
        return new PaymentResult(transactionId, providerName, PaymentStatus.REFUNDED,
                amount, BigDecimal.ZERO, currency, message, Instant.now(), trace);
    }

    public static PaymentResult failure(
            String providerName,
            PaymentStatus status,
            BigDecimal amount,
            Currency currency,
            String message,
            List<PipelineStep> trace
    ) {
        if (status == PaymentStatus.SUCCESS || status == PaymentStatus.REFUNDED) {
            throw new IllegalArgumentException("Failure result cannot have a success status: " + status);
        }
        return new PaymentResult("NONE", providerName, status,
                amount, BigDecimal.ZERO, currency, message, Instant.now(), trace);
    }

    /**
     * Returns a copy of this result with a new PipelineStep prepended at the start of the trace.
     * Useful for outer layers (Proxy, Decorators) that execute before delegating inward.
     */
    public PaymentResult withPrependedStep(PipelineStep step) {
        List<PipelineStep> updated = new ArrayList<>(this.trace.size() + 1);
        updated.add(Objects.requireNonNull(step, "step must not be null"));
        updated.addAll(this.trace);
        return new PaymentResult(transactionId, providerName, status, amount, fee, currency, message, timestamp, updated);
    }

    /**
     * Returns a copy of this result with a new PipelineStep appended at the end of the trace.
     * Useful for post-processing steps such as LoggingDecorator recording completion time.
     */
    public PaymentResult withAppendedStep(PipelineStep step) {
        List<PipelineStep> updated = new ArrayList<>(this.trace.size() + 1);
        updated.addAll(this.trace);
        updated.add(Objects.requireNonNull(step, "step must not be null"));
        return new PaymentResult(transactionId, providerName, status, amount, fee, currency, message, timestamp, updated);
    }

    public boolean isSuccess() {
        return status == PaymentStatus.SUCCESS || status == PaymentStatus.REFUNDED;
    }

    public String getTransactionId() {
        return transactionId;
    }

    public String getProviderName() {
        return providerName;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public BigDecimal getFee() {
        return fee;
    }

    public Currency getCurrency() {
        return currency;
    }

    public String getMessage() {
        return message;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public List<PipelineStep> getTrace() {
        return trace;
    }

    @Override
    public String toString() {
        return "PaymentResult{" +
                "txId='" + transactionId + '\'' +
                ", provider='" + providerName + '\'' +
                ", status=" + status +
                ", amount=" + amount + " " + currency +
                ", fee=" + fee +
                ", message='" + message + '\'' +
                '}';
    }
}
