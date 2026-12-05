# Multi-Provider Payment Gateway

A simulated multi-provider payment gateway built in Java (CSE351 Design Patterns Term Project) demonstrating practical integration of the **Adapter**, **Strategy**, **Decorator**, and **Proxy** design patterns with a Swing GUI and JUnit 5 unit tests.

> **Simulation Notice:** All payment providers, API keys, and transactions are 100% simulated. No real payment APIs or real credentials are used.

---

## Architecture Overview

Every payment or refund request travels through four composable pattern layers:

```text
Client / Swing GUI
   │
   ▼
[1. Proxy]      PaymentGatewayProxy   ── API key auth, RBAC (ADMIN/MERCHANT/GUEST), sliding-window rate limit
   │
   ▼
[2. Decorator]  Logging → FraudCheck → Retry   ── dynamically toggleable cross-cutting checks
   │
   ▼
[3. Strategy]   CorePaymentProcessor  ── runtime routing (LowestFee, CurrencyBased, Reliability, Manual)
   │
   ▼
[4. Adapter]    Stripe / PayPal / Iyzico Adapters ── unify incompatible simulated SDK APIs behind PaymentProvider
```

---

## Design Patterns Summary

| Pattern | Category | Role in System | Key Classes |
|---|---|---|---|
| **Adapter** | Structural | Unifies heterogeneous simulated provider SDKs behind a single `PaymentProvider` interface | `PaymentProvider`, `StripeProviderAdapter`, `PayPalProviderAdapter`, `IyzicoProviderAdapter` |
| **Strategy** | Behavioral | Dynamically selects a provider at runtime without `if-else` chains | `ProviderSelectionStrategy`, `LowestFeeStrategy`, `CurrencyBasedStrategy`, `ReliabilityPriorityStrategy`, `ManualSelectionStrategy`, `CorePaymentProcessor` |
| **Decorator** | Structural | Adds composable cross-cutting concerns (logging, fraud checks, retries) dynamically | `PaymentProcessor`, `PaymentProcessorDecorator`, `LoggingDecorator`, `FraudCheckDecorator`, `RetryDecorator` |
| **Proxy** | Structural | Controls access (authentication, RBAC, rate limiting) before invoking downstream layers | `PaymentProcessor`, `PaymentGatewayProxy`, `AccessControlPolicy`, `RateLimiter` |

---

## Prerequisites

- **Java Development Kit (JDK):** 17 or higher (tested with JDK 23 targeting Java 17 bytecode)
- **Apache Maven:** 3.8 or higher

## Build & Test

```bash
# Compile the project
mvn compile

# Run all JUnit 5 unit tests
mvn test

# Clean build and package JAR
mvn clean package
```

## Simulated Demo Credentials

| Role | Simulated API Key | Permissions |
|---|---|---|
| `ADMIN` | `ADMIN-KEY-001` | Payments + Refunds |
| `MERCHANT` | `MERCHANT-KEY-001` | Payments only (Refunds blocked by Proxy) |
| `GUEST` | `GUEST-KEY-001` | Blocked by Proxy for both Payments and Refunds |
