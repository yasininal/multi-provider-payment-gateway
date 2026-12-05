package com.paymentgateway.support;

import com.paymentgateway.core.PaymentProvider;
import com.paymentgateway.model.Currency;
import com.paymentgateway.model.PaymentRequest;
import com.paymentgateway.model.PaymentResult;
import com.paymentgateway.model.PipelineStep;
import com.paymentgateway.model.RefundRequest;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Set;

/**
 * Test-only stub implementation of PaymentProvider.
 * Allows testing Strategy, CorePaymentProcessor, and Proxy in complete isolation
 * before the real simulated provider adapters are merged.
 */
public class StubPaymentProvider implements PaymentProvider {

    private final String name;
    private final BigDecimal feeRate;
    private final Set<Currency> supportedCurrencies;
    private final double reliabilityScore;
    private boolean available;
    private int chargeCallCount = 0;
    private int refundCallCount = 0;

    public StubPaymentProvider(
            String name,
            BigDecimal feeRate,
            Set<Currency> supportedCurrencies,
            double reliabilityScore,
            boolean available
    ) {
        this.name = name;
        this.feeRate = feeRate;
        this.supportedCurrencies = supportedCurrencies;
        this.reliabilityScore = reliabilityScore;
        this.available = available;
    }

    @Override
    public String getProviderName() {
        return name;
    }

    @Override
    public PaymentResult charge(PaymentRequest request) {
        chargeCallCount++;
        BigDecimal fee = estimateFee(request.getAmount());
        PipelineStep step = PipelineStep.passed("Adapter", name + "Stub", "Charged " + request.getAmount() + " " + request.getCurrency());
        return PaymentResult.success(
                name.toUpperCase() + "-TX-" + chargeCallCount,
                name,
                request.getAmount(),
                fee,
                request.getCurrency(),
                "Stub charge approved by " + name,
                List.of(step)
        );
    }

    @Override
    public PaymentResult refund(RefundRequest request) {
        refundCallCount++;
        PipelineStep step = PipelineStep.passed("Adapter", name + "Stub", "Refunded " + request.getAmount() + " " + request.getCurrency());
        return PaymentResult.refunded(
                name.toUpperCase() + "-REF-" + refundCallCount,
                name,
                request.getAmount(),
                request.getCurrency(),
                "Stub refund approved by " + name,
                List.of(step)
        );
    }

    @Override
    public BigDecimal estimateFee(BigDecimal amount) {
        return amount.multiply(feeRate).setScale(2, RoundingMode.HALF_UP);
    }

    @Override
    public Set<Currency> getSupportedCurrencies() {
        return supportedCurrencies;
    }

    @Override
    public boolean isAvailable() {
        return available;
    }

    public void setAvailable(boolean available) {
        this.available = available;
    }

    @Override
    public double getReliabilityScore() {
        return reliabilityScore;
    }

    public int getChargeCallCount() {
        return chargeCallCount;
    }

    public int getRefundCallCount() {
        return refundCallCount;
    }
}
