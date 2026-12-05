package com.paymentgateway.proxy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Simple sliding-window rate limiter used by PaymentGatewayProxy to prevent API abuse.
 * Tracks timestamps of recent requests per API key within a configurable time window.
 */
public class RateLimiter {

    private final int maxRequests;
    private final Duration window;
    private final Clock clock;
    private final Map<String, Deque<Instant>> requestHistory = new HashMap<>();

    public RateLimiter(int maxRequests, Duration window) {
        this(maxRequests, window, Clock.systemUTC());
    }

    /**
     * Constructor accepting a custom Clock so unit tests can simulate time passing deterministically.
     */
    public RateLimiter(int maxRequests, Duration window, Clock clock) {
        if (maxRequests <= 0) {
            throw new IllegalArgumentException("maxRequests must be positive");
        }
        this.maxRequests = maxRequests;
        this.window = Objects.requireNonNull(window, "window must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /**
     * Checks whether the given API key is allowed to make another request right now.
     * If allowed, records the current timestamp and returns true; otherwise returns false.
     */
    public synchronized boolean allowRequest(String apiKey) {
        Instant now = clock.instant();
        Instant cutoff = now.minus(window);

        Deque<Instant> timestamps = requestHistory.computeIfAbsent(apiKey, k -> new ArrayDeque<>());

        // Remove timestamps older than the sliding window
        while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
            timestamps.pollFirst();
        }

        if (timestamps.size() >= maxRequests) {
            return false;
        }

        timestamps.addLast(now);
        return true;
    }

    /**
     * Returns how many requests remain for the given key in the current window.
     */
    public synchronized int getRemainingQuota(String apiKey) {
        Instant cutoff = clock.instant().minus(window);
        Deque<Instant> timestamps = requestHistory.get(apiKey);
        if (timestamps == null) {
            return maxRequests;
        }
        while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
            timestamps.pollFirst();
        }
        return Math.max(0, maxRequests - timestamps.size());
    }

    public int getMaxRequests() {
        return maxRequests;
    }

    public Duration getWindow() {
        return window;
    }

    /**
     * Clears recorded history for all API keys (useful for GUI demo resets).
     */
    public synchronized void reset() {
        requestHistory.clear();
    }
}
