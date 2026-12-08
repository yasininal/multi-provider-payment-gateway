package com.paymentgateway.decorator;

import com.paymentgateway.core.PaymentProcessor;
import com.paymentgateway.model.PaymentRequest;
import com.paymentgateway.model.PaymentResult;
import com.paymentgateway.model.PipelineStep;
import com.paymentgateway.model.RefundRequest;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * ConcreteDecorator that writes a PCI-safe audit trail and measures processing time.
 *
 * The raw card number is never written: only {@link PaymentRequest#getMaskedCardNumber()} is logged.
 * The audit log can be shared between decorator instances (the GUI rebuilds the chain per request)
 * by passing the same list to the constructor.
 */
public class LoggingDecorator extends PaymentProcessorDecorator {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    private final List<String> auditLogs;

    public LoggingDecorator(PaymentProcessor wrapped) {
        this(wrapped, new ArrayList<>());
    }

    /**
     * @param auditLogs sink the log lines are appended to; shared so logs survive chain rebuilds
     */
    public LoggingDecorator(PaymentProcessor wrapped, List<String> auditLogs) {
        super(wrapped);
        this.auditLogs = Objects.requireNonNull(auditLogs, "auditLogs must not be null");
    }

    @Override
    public PaymentResult processPayment(PaymentRequest request) {
        log("PAYMENT START  " + request.getRequestId() + " | " + request.getAmount() + " " + request.getCurrency()
                + " | card " + request.getMaskedCardNumber());

        long start = System.nanoTime();
        PaymentResult result;
        try {
            result = wrapped.processPayment(request);
        } catch (RuntimeException e) {
            log("PAYMENT ERROR  " + request.getRequestId() + " | " + e.getClass().getSimpleName() + ": " + e.getMessage());
            throw e;
        }
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        log("PAYMENT END    " + request.getRequestId() + " | " + result.getStatus() + " via " + result.getProviderName()
                + " | tx " + result.getTransactionId() + " | " + elapsedMs + " ms");

        return result.withAppendedStep(PipelineStep.passed("Decorator", "LoggingDecorator",
                "Logged tx in " + elapsedMs + " ms (card " + request.getMaskedCardNumber() + ")"));
    }

    @Override
    public PaymentResult processRefund(RefundRequest request) {
        log("REFUND START   " + request.getRequestId() + " | tx " + request.getOriginalTransactionId()
                + " | " + request.getAmount() + " " + request.getCurrency() + " via " + request.getProviderName());

        long start = System.nanoTime();
        PaymentResult result;
        try {
            result = wrapped.processRefund(request);
        } catch (RuntimeException e) {
            log("REFUND ERROR   " + request.getRequestId() + " | " + e.getClass().getSimpleName() + ": " + e.getMessage());
            throw e;
        }
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        log("REFUND END     " + request.getRequestId() + " | " + result.getStatus()
                + " | refund tx " + result.getTransactionId() + " | " + elapsedMs + " ms");

        return result.withAppendedStep(PipelineStep.passed("Decorator", "LoggingDecorator",
                "Logged refund in " + elapsedMs + " ms (original tx " + request.getOriginalTransactionId() + ")"));
    }

    /** Read-only snapshot of all audit lines written so far. */
    public List<String> getAuditLogs() {
        synchronized (auditLogs) {
            return Collections.unmodifiableList(new ArrayList<>(auditLogs));
        }
    }

    private void log(String line) {
        synchronized (auditLogs) {
            auditLogs.add("[" + LocalTime.now().format(TIME) + "] " + line);
        }
    }
}
