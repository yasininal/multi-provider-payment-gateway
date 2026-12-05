package com.paymentgateway.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Immutable trace entry recording what happened at a single stage of the payment pipeline
 * (e.g., Proxy, Decorator, Strategy, Adapter). Enables live step-by-step visualization in the GUI.
 */
public record PipelineStep(
        String stage,
        String component,
        boolean passed,
        String details,
        Instant timestamp
) {
    public PipelineStep {
        Objects.requireNonNull(stage, "stage must not be null");
        Objects.requireNonNull(component, "component must not be null");
        Objects.requireNonNull(details, "details must not be null");
        timestamp = (timestamp == null) ? Instant.now() : timestamp;
    }

    public static PipelineStep passed(String stage, String component, String details) {
        return new PipelineStep(stage, component, true, details, Instant.now());
    }

    public static PipelineStep failed(String stage, String component, String details) {
        return new PipelineStep(stage, component, false, details, Instant.now());
    }

    @Override
    public String toString() {
        String icon = passed ? "[PASS]" : "[FAIL]";
        return icon + " " + stage + " (" + component + "): " + details;
    }
}
