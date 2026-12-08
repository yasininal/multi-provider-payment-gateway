package com.paymentgateway.provider.adapter;

import com.paymentgateway.core.PaymentProvider;
import com.paymentgateway.model.Currency;
import com.paymentgateway.model.PaymentRequest;
import com.paymentgateway.model.PaymentResult;
import com.paymentgateway.model.PaymentStatus;
import com.paymentgateway.model.PipelineStep;
import com.paymentgateway.model.RefundRequest;
import com.paymentgateway.provider.sdk.IyzicoPosResult;
import com.paymentgateway.provider.sdk.SimulatedIyzicoSdk;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Adapter: converts the unified PaymentProvider contract into the simulated Iyzico POS SDK's
 * BigDecimal + installment-count API.
 */
public class IyzicoProviderAdapter implements PaymentProvider {

    private static final String NAME = "Iyzico";
    private static final String COMPONENT = "IyzicoProviderAdapter";
    private static final BigDecimal PERCENT_FEE = new BigDecimal("0.020");
    private static final Set<Currency> SUPPORTED = Set.of(Currency.TRY, Currency.USD, Currency.EUR);

    private final SimulatedIyzicoSdk sdk;

    public IyzicoProviderAdapter() {
        this(new SimulatedIyzicoSdk());
    }

    public IyzicoProviderAdapter(SimulatedIyzicoSdk sdk) {
        this.sdk = Objects.requireNonNull(sdk, "sdk must not be null");
    }

    /** Exposes the SDK so the GUI / tests can toggle outage and transient-failure simulation. */
    public SimulatedIyzicoSdk getSdk() {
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
                    "Iyzico outage", "Iyzico SDK is currently offline");
        }
        if (!supportsCurrency(request.getCurrency())) {
            return failure(PaymentStatus.DECLINED, request.getAmount(), request.getCurrency(),
                    "Unsupported currency", "Iyzico does not support " + request.getCurrency());
        }

        BigDecimal price = request.getAmount().setScale(2, RoundingMode.HALF_UP);
        int installments = request.getInstallmentCount();
        IyzicoPosResult result;
        try {
            result = sdk.executePosPayment(price, request.getCardNumber(), installments, request.getCurrency().name());
        } catch (IllegalStateException e) {
            return failure(PaymentStatus.PROVIDER_ERROR, request.getAmount(), request.getCurrency(),
                    "Iyzico outage", e.getMessage());
        }

        if (result.success()) {
            BigDecimal fee = estimateFee(request.getAmount());
            PipelineStep step = PipelineStep.passed("Adapter", COMPONENT,
                    "Adapted BigDecimal " + price + " with " + installments + " installment(s); Iyzico ref="
                            + result.posReferenceId());
            return PaymentResult.success(result.posReferenceId(), NAME, request.getAmount(), fee,
                    request.getCurrency(), "Approved by Iyzico", List.of(step));
        }
        PaymentStatus status = result.bankRejected() ? PaymentStatus.DECLINED : PaymentStatus.PROVIDER_ERROR;
        return failure(status, request.getAmount(), request.getCurrency(), result.errorText(), result.errorText());
    }

    @Override
    public PaymentResult refund(RefundRequest request) {
        if (!isAvailable()) {
            return failure(PaymentStatus.PROVIDER_ERROR, request.getAmount(), request.getCurrency(),
                    "Iyzico outage", "Iyzico SDK is currently offline");
        }

        BigDecimal price = request.getAmount().setScale(2, RoundingMode.HALF_UP);
        IyzicoPosResult result;
        try {
            result = sdk.cancelOrRefund(request.getOriginalTransactionId(), price);
        } catch (IllegalStateException e) {
            return failure(PaymentStatus.PROVIDER_ERROR, request.getAmount(), request.getCurrency(),
                    "Iyzico outage", e.getMessage());
        }

        if (result.success()) {
            PipelineStep step = PipelineStep.passed("Adapter", COMPONENT,
                    "Adapted refund BigDecimal " + price + "; Iyzico refund ref=" + result.posReferenceId());
            return PaymentResult.refunded(result.posReferenceId(), NAME, request.getAmount(),
                    request.getCurrency(), "Refunded by Iyzico", List.of(step));
        }
        PaymentStatus status = result.bankRejected() ? PaymentStatus.DECLINED : PaymentStatus.PROVIDER_ERROR;
        return failure(status, request.getAmount(), request.getCurrency(), result.errorText(), result.errorText());
    }

    @Override
    public BigDecimal estimateFee(BigDecimal amount) {
        return amount.multiply(PERCENT_FEE).setScale(2, RoundingMode.HALF_UP);
    }

    @Override
    public Set<Currency> getSupportedCurrencies() {
        return SUPPORTED;
    }

    @Override
    public boolean isAvailable() {
        return sdk.isActive();
    }

    @Override
    public double getReliabilityScore() {
        return 0.95;
    }

    private static PaymentResult failure(PaymentStatus status, BigDecimal amount, Currency currency,
                                         String message, String stepDetails) {
        PipelineStep step = PipelineStep.failed("Adapter", COMPONENT, stepDetails);
        return PaymentResult.failure(NAME, status, amount, currency, message, List.of(step));
    }
}
