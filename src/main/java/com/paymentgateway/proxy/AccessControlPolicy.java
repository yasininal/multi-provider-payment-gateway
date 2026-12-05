package com.paymentgateway.proxy;

import com.paymentgateway.model.UserRole;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Simulated API-key and Role-Based Access Control (RBAC) policy used by PaymentGatewayProxy.
 * All keys are simulated demo values — no real credentials are used.
 */
public class AccessControlPolicy {

    public static final String DEFAULT_ADMIN_KEY = "ADMIN-KEY-001";
    public static final String DEFAULT_MERCHANT_KEY = "MERCHANT-KEY-001";
    public static final String DEFAULT_GUEST_KEY = "GUEST-KEY-001";

    private final Map<String, UserRole> apiKeyRoles = new HashMap<>();

    public AccessControlPolicy() {
        apiKeyRoles.put(DEFAULT_ADMIN_KEY, UserRole.ADMIN);
        apiKeyRoles.put(DEFAULT_MERCHANT_KEY, UserRole.MERCHANT);
        apiKeyRoles.put(DEFAULT_GUEST_KEY, UserRole.GUEST);
    }

    /**
     * Registers an additional simulated API key with its assigned role (useful in tests or demos).
     */
    public void registerKey(String apiKey, UserRole role) {
        if (apiKey == null || apiKey.isBlank() || role == null) {
            throw new IllegalArgumentException("apiKey and role must be non-empty");
        }
        apiKeyRoles.put(apiKey.trim(), role);
    }

    /**
     * Looks up the role associated with the given API key.
     */
    public Optional<UserRole> resolveRole(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(apiKeyRoles.get(apiKey.trim()));
    }

    /**
     * Both ADMIN and MERCHANT roles are allowed to initiate payments.
     */
    public boolean canProcessPayment(UserRole role) {
        return role == UserRole.ADMIN || role == UserRole.MERCHANT;
    }

    /**
     * Only ADMIN role is allowed to issue refunds.
     */
    public boolean canProcessRefund(UserRole role) {
        return role == UserRole.ADMIN;
    }
}
