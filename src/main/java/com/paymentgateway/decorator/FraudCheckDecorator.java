package com.paymentgateway.decorator;

import com.paymentgateway.core.PaymentProcessor;
import com.paymentgateway.model.PaymentRequest;
import com.paymentgateway.model.PaymentResult;
import com.paymentgateway.model.PaymentStatus;
import com.paymentgateway.model.PipelineStep;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * ConcreteDecorator that performs a simulated rule-based fraud check BEFORE delegating.
 *
 * A risky payment is short-circuited: the wrapped component is never called, so no provider
 * is charged and (when placed outside RetryDecorator) a fraudulent payment is never retried.
 * Refunds are passed through unchanged; they are already restricted to ADMIN by the Proxy.
 */
public class FraudCheckDecorator extends PaymentProcessorDecorator {

    public static final BigDecimal DEFAULT_AMOUNT_LIMIT = new BigDecimal("10000");
    public static final Set<String> DEFAULT_BLACKLISTED_CARD_PREFIXES = Set.of("6666");
    public static final Set<String> DEFAULT_BLACKLISTED_EMAILS = Set.of("fraud@bad.com");

    private final BigDecimal amountLimit;
    private final Set<String> blacklistedCardPrefixes;
    private final Set<String> blacklistedEmails;

    public FraudCheckDecorator(PaymentProcessor wrapped) {
        this(wrapped, DEFAULT_AMOUNT_LIMIT, DEFAULT_BLACKLISTED_CARD_PREFIXES, DEFAULT_BLACKLISTED_EMAILS);
    }

    public FraudCheckDecorator(PaymentProcessor wrapped, BigDecimal amountLimit,
                               Set<String> blacklistedCardPrefixes, Set<String> blacklistedEmails) {
        super(wrapped);
        this.amountLimit = Objects.requireNonNull(amountLimit, "amountLimit must not be null");
        this.blacklistedCardPrefixes = Set.copyOf(blacklistedCardPrefixes);
        this.blacklistedEmails = blacklistedEmails.stream()
                .map(e -> e.toLowerCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    @Override
    public PaymentResult processPayment(PaymentRequest request) {
        Optional<String> risk = detectRisk(request);
        if (risk.isPresent()) {
            String reason = "Fraud check blocked payment: " + risk.get();
            PipelineStep step = PipelineStep.failed("Decorator", "FraudCheckDecorator", reason);
            return PaymentResult.failure("N/A", PaymentStatus.BLOCKED_BY_FRAUD,
                    request.getAmount(), request.getCurrency(), reason, List.of(step));
        }

        PaymentResult result = wrapped.processPayment(request);
        return result.withPrependedStep(PipelineStep.passed("Decorator", "FraudCheckDecorator",
                "Risk score OK (no fraud rule matched)"));
    }

    /** Returns the reason the request is considered risky, or empty when it is safe. */
    Optional<String> detectRisk(PaymentRequest request) {
        if (request.getAmount().compareTo(amountLimit) > 0) {
            return Optional.of("amount " + request.getAmount() + " " + request.getCurrency()
                    + " exceeds limit " + amountLimit);
        }
        String card = request.getCardNumber();
        for (String prefix : blacklistedCardPrefixes) {
            if (card.startsWith(prefix)) {
                return Optional.of("card " + request.getMaskedCardNumber() + " is blacklisted");
            }
        }
        if (blacklistedEmails.contains(request.getCustomerEmail().toLowerCase(Locale.ROOT))) {
            return Optional.of("e-mail " + request.getCustomerEmail() + " is blacklisted");
        }
        return Optional.empty();
    }

    public BigDecimal getAmountLimit() {
        return amountLimit;
    }
}
