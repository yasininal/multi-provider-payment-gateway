package com.paymentgateway.core;

import com.paymentgateway.model.PaymentRequest;
import com.paymentgateway.model.PaymentResult;
import com.paymentgateway.model.RefundRequest;

/**
 * Shared contract for the payment processing pipeline.
 *
 * Serves two GoF roles simultaneously:
 * 1. Component interface for the Decorator Pattern (Logging, FraudCheck, Retry wrap this).
 * 2. Subject interface for the Proxy Pattern (PaymentGatewayProxy guards access to this).
 */
public interface PaymentProcessor {

    /**
     * Processes a payment request through the gateway pipeline.
     */
    PaymentResult processPayment(PaymentRequest request);

    /**
     * Processes a refund request through the gateway pipeline.
     */
    PaymentResult processRefund(RefundRequest request);
}
