package com.paymentgateway.proxy;

import com.paymentgateway.core.PaymentProcessor;
import com.paymentgateway.model.PaymentRequest;
import com.paymentgateway.model.PaymentResult;
import com.paymentgateway.model.PaymentStatus;
import com.paymentgateway.model.PipelineStep;
import com.paymentgateway.model.RefundRequest;
import com.paymentgateway.model.UserRole;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Protection Proxy for the Proxy Pattern.
 *
 * Implements the same PaymentProcessor (Subject) interface as the underlying pipeline
 * (RealSubject) and enforces authentication, Role-Based Access Control (RBAC), and
 * rate limiting BEFORE any request is allowed to reach decorators or payment providers.
 */
public class PaymentGatewayProxy implements PaymentProcessor {

    private final PaymentProcessor realProcessor;
    private final AccessControlPolicy accessControlPolicy;
    private final RateLimiter rateLimiter;

    public PaymentGatewayProxy(PaymentProcessor realProcessor) {
        this(realProcessor, new AccessControlPolicy(), new RateLimiter(5, Duration.ofSeconds(10)));
    }

    public PaymentGatewayProxy(
            PaymentProcessor realProcessor,
            AccessControlPolicy accessControlPolicy,
            RateLimiter rateLimiter
    ) {
        this.realProcessor = Objects.requireNonNull(realProcessor, "realProcessor must not be null");
        this.accessControlPolicy = Objects.requireNonNull(accessControlPolicy, "accessControlPolicy must not be null");
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter must not be null");
    }

    @Override
    public PaymentResult processPayment(PaymentRequest request) {
        Objects.requireNonNull(request, "request must not be null");

        // 1. Authentication: verify API key exists
        Optional<UserRole> roleOpt = accessControlPolicy.resolveRole(request.getApiKey());
        if (roleOpt.isEmpty()) {
            return blockedResult(
                    "N/A",
                    request.getAmount(),
                    request.getCurrency(),
                    "Authentication failed: invalid or missing API key."
            );
        }

        // 2. Authorization (RBAC): verify role can execute payments
        UserRole role = roleOpt.get();
        if (!accessControlPolicy.canProcessPayment(role)) {
            return blockedResult(
                    "N/A",
                    request.getAmount(),
                    request.getCurrency(),
                    "Access denied: role " + role + " is not permitted to process payments."
            );
        }

        // 3. Rate Limiting: protect downstream providers from request bursts
        if (!rateLimiter.allowRequest(request.getApiKey())) {
            return blockedResult(
                    "N/A",
                    request.getAmount(),
                    request.getCurrency(),
                    "Rate limit exceeded: max " + rateLimiter.getMaxRequests()
                            + " requests per " + rateLimiter.getWindow().toSeconds() + "s."
            );
        }

        // All security checks passed -> delegate to the real subject (decorated or core processor)
        int remaining = rateLimiter.getRemainingQuota(request.getApiKey());
        PipelineStep proxyStep = PipelineStep.passed(
                "Proxy",
                "PaymentGatewayProxy",
                "Authorized as " + role + " (remaining quota: " + remaining + "/" + rateLimiter.getMaxRequests() + ")"
        );

        PaymentResult downstreamResult = realProcessor.processPayment(request);
        return downstreamResult.withPrependedStep(proxyStep);
    }

    @Override
    public PaymentResult processRefund(RefundRequest request) {
        Objects.requireNonNull(request, "request must not be null");

        // 1. Authentication
        Optional<UserRole> roleOpt = accessControlPolicy.resolveRole(request.getApiKey());
        if (roleOpt.isEmpty()) {
            return blockedResult(
                    request.getProviderName(),
                    request.getAmount(),
                    request.getCurrency(),
                    "Authentication failed: invalid or missing API key."
            );
        }

        // 2. Authorization (RBAC): refunds require ADMIN role
        UserRole role = roleOpt.get();
        if (!accessControlPolicy.canProcessRefund(role)) {
            return blockedResult(
                    request.getProviderName(),
                    request.getAmount(),
                    request.getCurrency(),
                    "Access denied: role " + role + " cannot issue refunds (ADMIN required)."
            );
        }

        // 3. Rate Limiting
        if (!rateLimiter.allowRequest(request.getApiKey())) {
            return blockedResult(
                    request.getProviderName(),
                    request.getAmount(),
                    request.getCurrency(),
                    "Rate limit exceeded for refund requests."
            );
        }

        int remaining = rateLimiter.getRemainingQuota(request.getApiKey());
        PipelineStep proxyStep = PipelineStep.passed(
                "Proxy",
                "PaymentGatewayProxy",
                "Refund authorized as " + role + " (remaining quota: " + remaining + "/" + rateLimiter.getMaxRequests() + ")"
        );

        PaymentResult downstreamResult = realProcessor.processRefund(request);
        return downstreamResult.withPrependedStep(proxyStep);
    }

    public AccessControlPolicy getAccessControlPolicy() {
        return accessControlPolicy;
    }

    public RateLimiter getRateLimiter() {
        return rateLimiter;
    }

    private PaymentResult blockedResult(
            String providerName,
            java.math.BigDecimal amount,
            com.paymentgateway.model.Currency currency,
            String reason
    ) {
        PipelineStep blockedStep = PipelineStep.failed("Proxy", "PaymentGatewayProxy", reason);
        return PaymentResult.failure(
                providerName,
                PaymentStatus.BLOCKED_BY_PROXY,
                amount,
                currency,
                reason,
                List.of(blockedStep)
        );
    }
}
