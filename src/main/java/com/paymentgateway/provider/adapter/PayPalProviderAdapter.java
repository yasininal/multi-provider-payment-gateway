package com.paymentgateway.provider.adapter;

import com.paymentgateway.core.PaymentProvider;
import com.paymentgateway.model.Currency;
import com.paymentgateway.model.PaymentRequest;
import com.paymentgateway.model.PaymentResult;
import com.paymentgateway.model.PaymentStatus;
import com.paymentgateway.model.PipelineStep;
import com.paymentgateway.model.RefundRequest;
import com.paymentgateway.provider.sdk.PayPalReceipt;
import com.paymentgateway.provider.sdk.SimulatedPayPalSdk;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Adapter: converts the unified PaymentProvider contract into the simulated PayPal SDK's
 * double-amount, e-mail-based API.
 */
public class PayPalProviderAdapter implements PaymentProvider {

    private static final String NAME = "PayPal";
    private static final String COMPONENT = "PayPalProviderAdapter";
    private static final BigDecimal PERCENT_FEE = new BigDecimal("0.035");
    private static final Set<Currency> SUPPORTED = Set.of(Currency.USD, Currency.EUR, Currency.GBP);

    private final SimulatedPayPalSdk sdk;

    public PayPalProviderAdapter() {
        this(new SimulatedPayPalSdk());
    }

    public PayPalProviderAdapter(SimulatedPayPalSdk sdk) {
        this.sdk = Objects.requireNonNull(sdk, "sdk must not be null");
    }

    /** Exposes the SDK so the GUI / tests can toggle outage and transient-failure simulation. */
    public SimulatedPayPalSdk getSdk() {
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
                    "PayPal outage", "PayPal SDK is currently offline");
        }
        if (!supportsCurrency(request.getCurrency())) {
            return failure(PaymentStatus.DECLINED, request.getAmount(), request.getCurrency(),
                    "Unsupported currency", "PayPal does not support " + request.getCurrency());
        }

        double total = request.getAmount().doubleValue();
        PayPalReceipt receipt;
        try {
            receipt = sdk.sendPayment(total, request.getCurrency().name(), request.getCustomerEmail());
        } catch (IllegalStateException e) {
            return failure(PaymentStatus.PROVIDER_ERROR, request.getAmount(), request.getCurrency(),
                    "PayPal outage", e.getMessage());
        }

        if (receipt.ok()) {
            BigDecimal fee = estimateFee(request.getAmount());
            PipelineStep step = PipelineStep.passed("Adapter", COMPONENT,
                    "Adapted BigDecimal -> double " + total + " (payer e-mail based); PayPal receipt=" + receipt.receiptId());
            return PaymentResult.success(receipt.receiptId(), NAME, request.getAmount(), fee,
                    request.getCurrency(), "Approved by PayPal", List.of(step));
        }
        PaymentStatus status = receipt.rejected() ? PaymentStatus.DECLINED : PaymentStatus.PROVIDER_ERROR;
        return failure(status, request.getAmount(), request.getCurrency(), receipt.failureReason(), receipt.failureReason());
    }

    @Override
    public PaymentResult refund(RefundRequest request) {
        if (!isAvailable()) {
            return failure(PaymentStatus.PROVIDER_ERROR, request.getAmount(), request.getCurrency(),
                    "PayPal outage", "PayPal SDK is currently offline");
        }

        double amount = request.getAmount().doubleValue();
        PayPalReceipt receipt;
        try {
            receipt = sdk.reversePayment(request.getOriginalTransactionId(), amount);
        } catch (IllegalStateException e) {
            return failure(PaymentStatus.PROVIDER_ERROR, request.getAmount(), request.getCurrency(),
                    "PayPal outage", e.getMessage());
        }

        if (receipt.ok()) {
            PipelineStep step = PipelineStep.passed("Adapter", COMPONENT,
                    "Adapted BigDecimal -> double " + amount + "; PayPal reversal=" + receipt.receiptId());
            return PaymentResult.refunded(receipt.receiptId(), NAME, request.getAmount(),
                    request.getCurrency(), "Refunded by PayPal", List.of(step));
        }
        PaymentStatus status = receipt.rejected() ? PaymentStatus.DECLINED : PaymentStatus.PROVIDER_ERROR;
        return failure(status, request.getAmount(), request.getCurrency(), receipt.failureReason(), receipt.failureReason());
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
        return sdk.isServiceUp();
    }

    @Override
    public double getReliabilityScore() {
        return 0.97;
    }

    private static PaymentResult failure(PaymentStatus status, BigDecimal amount, Currency currency,
                                         String message, String stepDetails) {
        PipelineStep step = PipelineStep.failed("Adapter", COMPONENT, stepDetails);
        return PaymentResult.failure(NAME, status, amount, currency, message, List.of(step));
    }
}
