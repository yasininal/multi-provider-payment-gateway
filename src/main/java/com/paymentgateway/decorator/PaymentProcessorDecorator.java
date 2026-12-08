package com.paymentgateway.decorator;

import com.paymentgateway.core.PaymentProcessor;
import com.paymentgateway.model.PaymentRequest;
import com.paymentgateway.model.PaymentResult;
import com.paymentgateway.model.RefundRequest;

import java.util.Objects;

/**
 * Abstract Decorator of the Decorator Pattern.
 *
 * Implements the same PaymentProcessor (Component) interface as CorePaymentProcessor
 * (ConcreteComponent) and holds a reference to the wrapped component. By default every call
 * is forwarded unchanged; concrete decorators override only the behaviour they add, so any
 * combination (e.g. Logging(Fraud(Retry(Core)))) can be assembled at runtime.
 */
public abstract class PaymentProcessorDecorator implements PaymentProcessor {

    protected final PaymentProcessor wrapped;

    protected PaymentProcessorDecorator(PaymentProcessor wrapped) {
        this.wrapped = Objects.requireNonNull(wrapped, "wrapped processor must not be null");
    }

    @Override
    public PaymentResult processPayment(PaymentRequest request) {
        return wrapped.processPayment(request);
    }

    @Override
    public PaymentResult processRefund(RefundRequest request) {
        return wrapped.processRefund(request);
    }

    /** Returns the directly wrapped component (useful for inspecting a decorator chain). */
    public PaymentProcessor getWrapped() {
        return wrapped;
    }
}
