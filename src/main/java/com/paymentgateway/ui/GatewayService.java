package com.paymentgateway.ui;

import com.paymentgateway.core.CorePaymentProcessor;
import com.paymentgateway.core.PaymentProcessor;
import com.paymentgateway.core.PaymentProvider;
import com.paymentgateway.decorator.FraudCheckDecorator;
import com.paymentgateway.decorator.LoggingDecorator;
import com.paymentgateway.decorator.RetryDecorator;
import com.paymentgateway.provider.adapter.IyzicoProviderAdapter;
import com.paymentgateway.provider.adapter.PayPalProviderAdapter;
import com.paymentgateway.provider.adapter.StripeProviderAdapter;
import com.paymentgateway.proxy.AccessControlPolicy;
import com.paymentgateway.proxy.PaymentGatewayProxy;
import com.paymentgateway.proxy.RateLimiter;
import com.paymentgateway.strategy.CurrencyBasedStrategy;
import com.paymentgateway.strategy.ProviderSelectionStrategy;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Composition root of the gateway, kept free of Swing code so it can be unit tested.
 *
 * Owns the long-lived objects (provider adapters, core processor, access policy, rate limiter,
 * audit log) and assembles a fresh pipeline for every request from the decorator toggles:
 *
 * <pre>
 * PaymentGatewayProxy -> [LoggingDecorator] -> [FraudCheckDecorator] -> [RetryDecorator] -> CorePaymentProcessor
 * </pre>
 *
 * FraudCheck sits outside Retry so a fraudulent payment is rejected once and never retried;
 * Logging is outermost so it also records requests blocked by the fraud check.
 */
public class GatewayService {

    private final StripeProviderAdapter stripe = new StripeProviderAdapter();
    private final PayPalProviderAdapter payPal = new PayPalProviderAdapter();
    private final IyzicoProviderAdapter iyzico = new IyzicoProviderAdapter();
    private final List<PaymentProvider> providers = List.of(stripe, payPal, iyzico);

    private final CorePaymentProcessor core;
    private final AccessControlPolicy accessControlPolicy = new AccessControlPolicy();
    private final RateLimiter rateLimiter;
    private final List<String> auditLog = Collections.synchronizedList(new ArrayList<>());

    public GatewayService() {
        this(new RateLimiter(5, Duration.ofSeconds(10)));
    }

    public GatewayService(RateLimiter rateLimiter) {
        this.rateLimiter = rateLimiter;
        this.core = new CorePaymentProcessor(providers, new CurrencyBasedStrategy());
    }

    /**
     * Builds the request pipeline. The proxy is recreated each time, but it shares the same
     * policy and rate limiter, so quotas persist across requests.
     */
    public PaymentProcessor buildPipeline(boolean logging, boolean fraudCheck, boolean retry) {
        PaymentProcessor chain = core;
        if (retry) {
            chain = new RetryDecorator(chain, RetryDecorator.DEFAULT_MAX_RETRIES);
        }
        if (fraudCheck) {
            chain = new FraudCheckDecorator(chain);
        }
        if (logging) {
            chain = new LoggingDecorator(chain, auditLog);
        }
        return new PaymentGatewayProxy(chain, accessControlPolicy, rateLimiter);
    }

    /** Human-readable description of the chain built for the given toggles. */
    public static String describePipeline(boolean logging, boolean fraudCheck, boolean retry) {
        StringBuilder sb = new StringBuilder("Proxy");
        if (logging) sb.append(" -> Logging");
        if (fraudCheck) sb.append(" -> FraudCheck");
        if (retry) sb.append(" -> Retry");
        return sb.append(" -> Core(Strategy) -> Adapter").toString();
    }

    public void setStrategy(ProviderSelectionStrategy strategy) {
        core.setSelectionStrategy(strategy);
    }

    /** Toggles the simulated outage switch of the named provider's SDK. */
    public void setOutage(String providerName, boolean outage) {
        switch (providerName) {
            case "Stripe" -> stripe.getSdk().setOnline(!outage);
            case "PayPal" -> payPal.getSdk().setServiceUp(!outage);
            case "Iyzico" -> iyzico.getSdk().setActive(!outage);
            default -> throw new IllegalArgumentException("Unknown provider: " + providerName);
        }
    }

    /** Makes the next N SDK calls of the named provider fail transiently (demo for RetryDecorator). */
    public void injectTransientFailures(String providerName, int attempts) {
        switch (providerName) {
            case "Stripe" -> stripe.getSdk().setFailNextAttempts(attempts);
            case "PayPal" -> payPal.getSdk().setFailNextAttempts(attempts);
            case "Iyzico" -> iyzico.getSdk().setFailNextAttempts(attempts);
            default -> throw new IllegalArgumentException("Unknown provider: " + providerName);
        }
    }

    public void resetRateLimit() {
        rateLimiter.reset();
    }

    public List<String> getAuditLog() {
        synchronized (auditLog) {
            return List.copyOf(auditLog);
        }
    }

    public void clearAuditLog() {
        auditLog.clear();
    }

    public List<PaymentProvider> getProviders() {
        return providers;
    }

    public CorePaymentProcessor getCore() {
        return core;
    }

    public RateLimiter getRateLimiter() {
        return rateLimiter;
    }
}
