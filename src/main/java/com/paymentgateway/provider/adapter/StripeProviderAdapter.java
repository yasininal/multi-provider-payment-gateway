package com.paymentgateway.provider.adapter;

import com.paymentgateway.core.PaymentProvider;
import com.paymentgateway.model.Currency;
import com.paymentgateway.model.PaymentRequest;
import com.paymentgateway.model.PaymentResult;
import com.paymentgateway.model.PaymentStatus;
import com.paymentgateway.model.PipelineStep;
import com.paymentgateway.model.RefundRequest;
import com.paymentgateway.provider.sdk.SimulatedStripeSdk;
import com.paymentgateway.provider.sdk.StripeChargeResponse;
import com.paymentgateway.provider.sdk.StripeRefundResponse;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Adapter: converts the unified PaymentProvider contract (BigDecimal amount, domain request objects)
 * into the simulated Stripe SDK's int-cents API.
 */
public class StripeProviderAdapter implements PaymentProvider {

    private static final String NAME = "Stripe";
    private static final String COMPONENT = "StripeProviderAdapter";
    private static final BigDecimal PERCENT_FEE = new BigDecimal("0.029");
    private static final BigDecimal FIXED_FEE = new BigDecimal("0.30");
    private static final Set<Currency> SUPPORTED = Set.of(Currency.USD, Currency.EUR, Currency.GBP);

    private final SimulatedStripeSdk sdk;

    public StripeProviderAdapter() {
        this(new SimulatedStripeSdk());
    }

    public StripeProviderAdapter(SimulatedStripeSdk sdk) {
        this.sdk = Objects.requireNonNull(sdk, "sdk must not be null");
    }

    /** Exposes the SDK so the GUI / tests can toggle outage and transient-failure simulation. */
    public SimulatedStripeSdk getSdk() {
        return sdk;
    }

    @Override
    public String getProviderName() {
        return NAME;
    }

    @Override
    public PaymentResult charge(PaymentRequest request) {
        if (!isAvailable()) {
            return failure(PaymentStatus.PROVIDER_ERROR, request.getAmount(), request.getCurrency(),
                    "Stripe outage", "Stripe SDK is currently offline");
        }
        if (!supportsCurrency(request.getCurrency())) {
            return failure(PaymentStatus.DECLINED, request.getAmount(), request.getCurrency(),
                    "Unsupported currency", "Stripe does not support " + request.getCurrency());
        }

        if (!fitsInCents(request.getAmount())) {
            return failure(PaymentStatus.DECLINED, request.getAmount(), request.getCurrency(),
                    "Amount exceeds Stripe limit", "Amount " + request.getAmount() + " does not fit Stripe's int cents API");
        }
        int cents = toCents(request.getAmount());
        StripeChargeResponse resp;
        try {
            resp = sdk.createCharge(cents, request.getCurrency().name(), "tok_" + request.getCardNumber());
        } catch (IllegalStateException e) {
            return failure(PaymentStatus.PROVIDER_ERROR, request.getAmount(), request.getCurrency(),
                    "Stripe outage", e.getMessage());
        }

        if (resp.approved()) {
            BigDecimal fee = estimateFee(request.getAmount());
            PipelineStep step = PipelineStep.passed("Adapter", COMPONENT,
                    "Adapted BigDecimal -> " + cents + " cents; Stripe tx=" + resp.chargeId());
            return PaymentResult.success(resp.chargeId(), NAME, request.getAmount(), fee,
                    request.getCurrency(), "Approved by Stripe", List.of(step));
        }
        PaymentStatus status = resp.declined() ? PaymentStatus.DECLINED : PaymentStatus.PROVIDER_ERROR;
        return failure(status, request.getAmount(), request.getCurrency(), resp.errorMessage(), resp.errorMessage());
    }

    @Override
    public PaymentResult refund(RefundRequest request) {
        if (!isAvailable()) {
            return failure(PaymentStatus.PROVIDER_ERROR, request.getAmount(), request.getCurrency(),
                    "Stripe outage", "Stripe SDK is currently offline");
        }

        if (!fitsInCents(request.getAmount())) {
            return failure(PaymentStatus.DECLINED, request.getAmount(), request.getCurrency(),
                    "Amount exceeds Stripe limit", "Amount " + request.getAmount() + " does not fit Stripe's int cents API");
        }
        int cents = toCents(request.getAmount());
        StripeRefundResponse resp;
        try {
            resp = sdk.createRefund(request.getOriginalTransactionId(), cents);
        } catch (IllegalStateException e) {
            return failure(PaymentStatus.PROVIDER_ERROR, request.getAmount(), request.getCurrency(),
                    "Stripe outage", e.getMessage());
        }

        if (resp.succeeded()) {
            PipelineStep step = PipelineStep.passed("Adapter", COMPONENT,
                    "Adapted BigDecimal -> " + cents + " cents; Stripe refund=" + resp.refundId());
            return PaymentResult.refunded(resp.refundId(), NAME, request.getAmount(),
                    request.getCurrency(), "Refunded by Stripe", List.of(step));
        }
        PaymentStatus status = resp.declined() ? PaymentStatus.DECLINED : PaymentStatus.PROVIDER_ERROR;
        return failure(status, request.getAmount(), request.getCurrency(), resp.errorMessage(), resp.errorMessage());
    }

    @Override
    public BigDecimal estimateFee(BigDecimal amount) {
        return amount.multiply(PERCENT_FEE).add(FIXED_FEE).setScale(2, RoundingMode.HALF_UP);
    }

    @Override
    public Set<Currency> getSupportedCurrencies() {
        return SUPPORTED;
    }

    @Override
    public boolean isAvailable() {
        return sdk.isOnline();
    }

    @Override
    public double getReliabilityScore() {
        return 0.99;
    }

    private static final BigDecimal MAX_CENTS = BigDecimal.valueOf(Integer.MAX_VALUE);

    /** Stripe's SDK takes int cents, so amounts above ~21.47 million cannot be represented. */
    private static boolean fitsInCents(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).movePointRight(2).compareTo(MAX_CENTS) <= 0;
    }

    private static int toCents(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).movePointRight(2).intValueExact();
    }

    private static PaymentResult failure(PaymentStatus status, BigDecimal amount, Currency currency,
                                         String message, String stepDetails) {
        PipelineStep step = PipelineStep.failed("Adapter", COMPONENT, stepDetails);
        return PaymentResult.failure(NAME, status, amount, currency, message, List.of(step));
    }
}
