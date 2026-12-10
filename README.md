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

## Run the Swing GUI

```bash
# Option 1: run directly with Maven
mvn compile exec:java

# Option 2: run the packaged JAR
mvn clean package
java -jar target/multi-provider-payment-gateway-1.0.0-SNAPSHOT.jar
```

**Left panel:** payment form, demo presets, API key / role (Proxy), routing strategy (Strategy), decorator checkboxes (Decorator), provider outage and transient-failure switches (Adapter).
**Right panel:** live colored pipeline trace, transaction history table (select a row → *Refund Selected*), and the masked audit log written by `LoggingDecorator`.

### Demo Scenarios

| Scenario | How to trigger | Expected result |
|---|---|---|
| Normal payment | Preset *Normal payment*, `MERCHANT` key | `SUCCESS`, trace `Proxy → FraudCheck → Retry → Strategy → Adapter → Logging` |
| Fraud blocking | Preset *Fraud: amount over limit* / *blacklisted card* / *blacklisted e-mail* | `BLOCKED_BY_FRAUD`, provider never called |
| Declined card | Preset *Declined card* (card ends with `0002`) | `DECLINED`, Retry stops after 1 attempt |
| Auto-retry | *Fail next 2 call(s) of Stripe*, then pay in USD | `SUCCESS` after 3 attempts (turn *Auto-Retry* off to see `PROVIDER_ERROR`) |
| Outage failover | Tick *Stripe Outage*, pay in USD with *Currency-Based* | Routed to another provider |
| Unauthorized refund | Pay, select row, switch key to `MERCHANT`, *Refund Selected* | `BLOCKED_BY_PROXY` (switch to `ADMIN` → `REFUNDED`) |
| Rate limit | Click *Process Payment* 6 times within 10 s | 6th request `BLOCKED_BY_PROXY`; *Reset Rate Limit* clears it |

## Simulated Demo Credentials

| Role | Simulated API Key | Permissions |
|---|---|---|
| `ADMIN` | `ADMIN-KEY-001` | Payments + Refunds |
| `MERCHANT` | `MERCHANT-KEY-001` | Payments only (Refunds blocked by Proxy) |
| `GUEST` | `GUEST-KEY-001` | Blocked by Proxy for both Payments and Refunds |

## Team Members & Contributions

| Member | Responsibilities |
|---|---|
| **Yasin Taha İnal** *(Team Representative)* | Project setup, core domain models & interfaces, **Strategy Pattern**, **Proxy Pattern**, `StrategyTest`, `ProxyTest`, documentation lead |
| **Servet Çalikkılıç** | Simulated provider SDKs & **Adapter Pattern** (Stripe, PayPal, Iyzico), `AdapterTest`, Class & Adapter UML diagrams |
| **Mehmet Emin Ejderha** | **Decorator Pattern** (Logging, FraudCheck, Retry), Swing GUI (`GatewayService`, `PaymentGatewayFrame`, `Main`), `DecoratorTest`, `GatewayServiceTest`, Decorator UML diagram |
