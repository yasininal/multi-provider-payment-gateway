# Multi-Provider Payment Gateway — Design Documentation

**Course:** CSE351 — Design Patterns Term Project  
**Project Option:** #3 — Multi-Provider Payment Gateway  
**Language & Stack:** Java 17+, Apache Maven, Java Swing (GUI), JUnit 5  
**Simulation Statement:** All payment providers, API keys, cards, and transactions are 100% simulated. No real payment APIs or credentials are used anywhere in the system.

---

## 1. Project Overview & Purpose

Modern e-commerce applications rarely depend on a single payment provider. Different regions, currencies, commission rates, and temporary provider outages require routing payments across multiple providers (such as Stripe, PayPal, and Iyzico). However, each provider exposes an incompatible SDK with different method names, monetary units (`int` cents vs. `double` vs. `BigDecimal`), and response models. Additionally, payment systems require cross-cutting protections such as API authentication, role-based refund permissions, rate limiting, fraud detection, audit logging, and transient-failure retries.

Our **Multi-Provider Payment Gateway** solves these problems through a clean, layered Java architecture composed of four Gang of Four (GoF) design patterns: **Adapter**, **Strategy**, **Decorator**, and **Proxy**.

### Unique Customization Features
- **Live Pipeline Execution Trace (`PipelineStep`):** Every layer appends or prepends an immutable trace step to `PaymentResult`, enabling the Swing GUI to visualize the exact path of each transaction (`Proxy → Decorators → Strategy → Adapter`) and pinpoint where a blocked transaction stopped.
- **Automatic Outage Failover:** Simulated provider outages can be toggled live; `CurrencyBasedStrategy` and `LowestFeeStrategy` dynamically exclude offline providers and route to healthy alternatives.
- **Role-Based Refund Protection & Sliding-Window Rate Limiting:** `MERCHANT` keys can process payments but are blocked by the Proxy from issuing refunds (`ADMIN` required); excessive request bursts are throttled before reaching downstream components.
- **PCI-Safe Card Masking:** Card numbers are masked (`****-****-****-4242`) inside `PaymentRequest.getMaskedCardNumber()` so raw numbers never appear in logs or UI tables.

---

## 2. Pattern Mapping Table

| Pattern (Category) | Problem Solved | GoF Participant Role | Project Class(es) |
|---|---|---|---|
| **Strategy** *(Behavioral)* | Dynamically choose which payment provider handles a transaction at runtime without hardcoded `if-else` chains | `Strategy`<br>`ConcreteStrategy`<br>`Context` | `ProviderSelectionStrategy`<br>`LowestFeeStrategy`, `CurrencyBasedStrategy`, `ReliabilityPriorityStrategy`, `ManualSelectionStrategy`<br>`CorePaymentProcessor` |
| **Proxy** *(Structural)* | Enforce API key authentication, role-based access control (RBAC), and rate limiting before requests reach downstream layers | `Subject`<br>`RealSubject`<br>`Proxy`<br>*(Helpers)* | `PaymentProcessor`<br>`CorePaymentProcessor` *(or decorated pipeline)*<br>`PaymentGatewayProxy`<br>`AccessControlPolicy`, `RateLimiter` |
| **Adapter** *(Structural)* | Unify incompatible simulated third-party payment SDKs (different method signatures, currency units, return objects) behind one common interface | `Target`<br>`Adapter`<br>`Adaptee` | `PaymentProvider`<br>`StripeProviderAdapter`, `PayPalProviderAdapter`, `IyzicoProviderAdapter`<br>`SimulatedStripeSdk`, `SimulatedPayPalSdk`, `SimulatedIyzicoSdk` |
| **Decorator** *(Structural)* | Dynamically attach and combine cross-cutting behaviors (logging, fraud detection, retry) at runtime without subclass explosion | `Component`<br>`ConcreteComponent`<br>`Decorator`<br>`ConcreteDecorator` | `PaymentProcessor`<br>`CorePaymentProcessor`<br>`PaymentProcessorDecorator`<br>`LoggingDecorator`, `FraudCheckDecorator`, `RetryDecorator` |

---

## 3. Overall System Class Diagram

*(Source file: `docs/diagrams/class-diagram.mmd` — Member 2 will update the Adapter/SDK method signatures once `feat/adapters` is merged.)*

```mermaid
classDiagram
    direction TB

    class PaymentProcessor {
        <<interface>>
        +processPayment(request: PaymentRequest) PaymentResult
        +processRefund(request: RefundRequest) PaymentResult
    }

    class PaymentProvider {
        <<interface>>
        +getProviderName() String
        +charge(request: PaymentRequest) PaymentResult
        +refund(request: RefundRequest) PaymentResult
        +estimateFee(amount: BigDecimal) BigDecimal
        +getSupportedCurrencies() Set~Currency~
        +supportsCurrency(currency: Currency) boolean
        +isAvailable() boolean
        +getReliabilityScore() double
    }

    class ProviderSelectionStrategy {
        <<interface>>
        +getStrategyName() String
        +selectProvider(request: PaymentRequest, providers: List~PaymentProvider~) Optional~PaymentProvider~
    }

    class CorePaymentProcessor {
        -providers: List~PaymentProvider~
        -selectionStrategy: ProviderSelectionStrategy
        +setSelectionStrategy(strategy: ProviderSelectionStrategy) void
        +processPayment(request: PaymentRequest) PaymentResult
        +processRefund(request: RefundRequest) PaymentResult
    }

    class LowestFeeStrategy
    class CurrencyBasedStrategy
    class ReliabilityPriorityStrategy
    class ManualSelectionStrategy

    class PaymentGatewayProxy {
        -realProcessor: PaymentProcessor
        -accessControlPolicy: AccessControlPolicy
        -rateLimiter: RateLimiter
        +processPayment(request: PaymentRequest) PaymentResult
        +processRefund(request: RefundRequest) PaymentResult
    }

    class AccessControlPolicy
    class RateLimiter

    class PaymentProcessorDecorator {
        <<abstract>>
        #wrapped: PaymentProcessor
    }

    class LoggingDecorator
    class FraudCheckDecorator
    class RetryDecorator

    class StripeProviderAdapter
    class PayPalProviderAdapter
    class IyzicoProviderAdapter

    class SimulatedStripeSdk
    class SimulatedPayPalSdk
    class SimulatedIyzicoSdk

    PaymentProcessor <|.. PaymentGatewayProxy
    PaymentGatewayProxy o--> PaymentProcessor
    PaymentGatewayProxy --> AccessControlPolicy
    PaymentGatewayProxy --> RateLimiter

    PaymentProcessor <|.. PaymentProcessorDecorator
    PaymentProcessorDecorator o--> PaymentProcessor
    PaymentProcessorDecorator <|-- LoggingDecorator
    PaymentProcessorDecorator <|-- FraudCheckDecorator
    PaymentProcessorDecorator <|-- RetryDecorator

    PaymentProcessor <|.. CorePaymentProcessor
    CorePaymentProcessor o--> ProviderSelectionStrategy
    CorePaymentProcessor o--> "*" PaymentProvider
    ProviderSelectionStrategy <|.. LowestFeeStrategy
    ProviderSelectionStrategy <|.. CurrencyBasedStrategy
    ProviderSelectionStrategy <|.. ReliabilityPriorityStrategy
    ProviderSelectionStrategy <|.. ManualSelectionStrategy

    PaymentProvider <|.. StripeProviderAdapter
    PaymentProvider <|.. PayPalProviderAdapter
    PaymentProvider <|.. IyzicoProviderAdapter
    StripeProviderAdapter --> SimulatedStripeSdk
    PayPalProviderAdapter --> SimulatedPayPalSdk
    IyzicoProviderAdapter --> SimulatedIyzicoSdk
```

---

## 4. Detailed Design Pattern Explanations & Trade-offs

### 4.1 Strategy Pattern — Dynamic Provider Selection

#### Why It Was Chosen
In a multi-provider gateway, routing rules change frequently: an e-commerce store may optimize for lowest transaction fee during normal hours, switch to highest reliability during peak sales, route regionally by currency (`TRY → Iyzico`, `USD → Stripe`, `EUR → PayPal`), or let an operator manually pin a provider for testing.

`CorePaymentProcessor` (`Context`) delegates provider choice to a `ProviderSelectionStrategy` (`Strategy`) interface. Calling `setSelectionStrategy(...)` swaps routing behavior at runtime without modifying or recompiling `CorePaymentProcessor` (satisfying the Open/Closed Principle). Note that refunds deliberately bypass the Strategy and route directly back to the original provider that captured the charge.

#### Sequence Diagram (Strategy)
*(Source file: `docs/diagrams/strategy-sequence.mmd`)*

```mermaid
sequenceDiagram
    autonumber
    actor Client as Client / GUI
    participant Context as CorePaymentProcessor (Context)
    participant Strategy as CurrencyBasedStrategy (ConcreteStrategy)
    participant Stripe as StripeProviderAdapter (Unavailable)
    participant PayPal as PayPalProviderAdapter (Available)

    Client->>Context: setSelectionStrategy(new CurrencyBasedStrategy())
    Client->>Context: processPayment(request: 100 USD)

    Context->>Strategy: selectProvider(request, providers)
    activate Strategy
    Strategy->>Stripe: isAvailable()
    Stripe-->>Strategy: false (simulated outage)
    Strategy->>PayPal: isAvailable() & supportsCurrency(USD)
    PayPal-->>Strategy: true
    Strategy->>PayPal: getReliabilityScore()
    PayPal-->>Strategy: 0.97
    Strategy-->>Context: Optional.of(PayPal)
    deactivate Strategy

    Context->>PayPal: estimateFee(100 USD)
    PayPal-->>Context: 3.50 USD
    Context->>PayPal: charge(request)
    activate PayPal
    PayPal-->>Context: PaymentResult(SUCCESS, trace=[Adapter])
    deactivate PayPal

    Context-->>Client: PaymentResult(SUCCESS, provider="PayPal", trace=[Strategy, Adapter])
```

#### Trade-off Analysis
- **Alternatives Considered:**
  1. *Enum + `switch`/`if-else` block inside `CorePaymentProcessor`:* Simpler when only 1–2 static rules exist, but violates Open/Closed Principle and causes `CorePaymentProcessor` to grow monolithic whenever a new rule (e.g., weighted load balancing) is added.
  2. *Subclassing `CorePaymentProcessor` (`LowestFeePaymentProcessor`, `CurrencyPaymentProcessor`):* Tightly binds the routing algorithm to object creation, making runtime switching via the GUI impossible without recreating the entire gateway pipeline.
- **Why Strategy Was Preferred:** Cleanly isolates each routing algorithm in its own testable class (`StrategyTest` tests each strategy independently) and supports zero-restart runtime switching.
- **Costs Introduced:** Introduces 5 additional types (`ProviderSelectionStrategy` + 4 concrete classes), and callers/UI must know which concrete strategy objects exist in order to select or swap between them.

---

### 4.2 Proxy Pattern — Access Control & Rate Limiting (Protection Proxy)

#### Why It Was Chosen
Payment and refund operations are security-sensitive endpoints. Allowing every caller direct access to `CorePaymentProcessor` risks unauthorized refunds (e.g., a `MERCHANT` key attempting an `ADMIN`-only refund) or burst traffic overwhelming external providers.

`PaymentGatewayProxy` (`Proxy`) implements the same `PaymentProcessor` (`Subject`) interface as the underlying pipeline (`RealSubject`). Before delegating any call, it validates:
1. **Authentication:** Whether the simulated API key exists in `AccessControlPolicy`.
2. **Authorization (RBAC):** Whether the resolved `UserRole` is allowed to invoke `processPayment` (`ADMIN`, `MERCHANT`) or `processRefund` (`ADMIN` only).
3. **Rate Limiting:** Whether the caller is within the sliding-window quota enforced by `RateLimiter`.

If any check fails, the proxy returns `PaymentStatus.BLOCKED_BY_PROXY` immediately and **never invokes** downstream decorators or provider adapters.

#### Sequence Diagram (Proxy)
*(Source file: `docs/diagrams/proxy-sequence.mmd`)*

```mermaid
sequenceDiagram
    autonumber
    actor Client as Client / GUI
    participant Proxy as PaymentGatewayProxy (Proxy)
    participant Policy as AccessControlPolicy
    participant Limiter as RateLimiter
    participant Real as RealSubject (Decorated / CorePaymentProcessor)

    rect rgb(232, 245, 233)
        Note over Client, Real: Scenario 1: Authorized Payment (MERCHANT within rate limit)
        Client->>Proxy: processPayment(request with MERCHANT-KEY-001)
        activate Proxy
        Proxy->>Policy: resolveRole("MERCHANT-KEY-001")
        Policy-->>Proxy: Optional.of(MERCHANT)
        Proxy->>Policy: canProcessPayment(MERCHANT)
        Policy-->>Proxy: true
        Proxy->>Limiter: allowRequest("MERCHANT-KEY-001")
        Limiter-->>Proxy: true
        Proxy->>Real: processPayment(request)
        activate Real
        Real-->>Proxy: PaymentResult(SUCCESS, trace=[...])
        deactivate Real
        Proxy-->>Client: PaymentResult(SUCCESS)
        deactivate Proxy
    end

    rect rgb(255, 235, 238)
        Note over Client, Real: Scenario 2: Unauthorized Refund (MERCHANT lacks ADMIN role)
        Client->>Proxy: processRefund(refund with MERCHANT-KEY-001)
        activate Proxy
        Proxy->>Policy: resolveRole("MERCHANT-KEY-001")
        Policy-->>Proxy: Optional.of(MERCHANT)
        Proxy->>Policy: canProcessRefund(MERCHANT)
        Policy-->>Proxy: false
        Proxy-->>Client: PaymentResult(BLOCKED_BY_PROXY, trace=[Proxy FAIL])
        deactivate Proxy
    end

    rect rgb(255, 243, 224)
        Note over Client, Real: Scenario 3: Rate Limit Exceeded
        Client->>Proxy: processPayment(4th burst request)
        activate Proxy
        Proxy->>Policy: resolveRole & canProcessPayment
        Policy-->>Proxy: true (MERCHANT)
        Proxy->>Limiter: allowRequest("MERCHANT-KEY-001")
        Limiter-->>Proxy: false
        Proxy-->>Client: PaymentResult(BLOCKED_BY_PROXY, trace=[Proxy FAIL])
        deactivate Proxy
    end
```

#### Trade-off Analysis
- **Alternatives Considered:**
  1. *Embedding auth/rate-limit checks directly inside `CorePaymentProcessor`:* Mixes security policy with payment routing logic, violating Single Responsibility Principle and making it impossible to test core routing without setting up keys/quotas.
  2. *Implementing auth/rate-limiting as a Decorator:* Technically feasible since both wrap `PaymentProcessor`, **but semantically weaker**. Decorators are meant to be optional, freely reordered, and toggled by the client (as in our GUI checkboxes). Security enforcement should be a mandatory boundary controlled by the system, not an optional feature the client can uncheck.
- **Why Proxy Was Preferred (Proxy vs. Decorator Distinction):** Although `PaymentGatewayProxy` and `PaymentProcessorDecorator` both implement `PaymentProcessor`, their intent differs clearly: **Proxy** sits permanently at the outer boundary to *control access* and decide whether the real object may be called at all, whereas **Decorators** dynamically *enhance behavior* inside the authorized pipeline.
- **Costs Introduced:** Adds one extra layer of indirection (`PaymentGatewayProxy`, `AccessControlPolicy`, `RateLimiter`) and requires synchronizing `RateLimiter`'s sliding window for thread safety.

---

### 4.3 Adapter Pattern — Unifying Simulated Provider SDKs *(Member 2 — To Be Finalized After Merge)*

> **[TODO — Member 2]:** Complete this section after merging `feat/adapters`:
> - Document the incompatible method signatures of `SimulatedStripeSdk`, `SimulatedPayPalSdk`, and `SimulatedIyzicoSdk`.
> - Embed `docs/diagrams/adapter-sequence.mmd`.
> - Complete the Trade-off Analysis (Object Adapter vs. Class Adapter vs. modifying SDKs directly; costs of wrapper classes and mapping boilerplate).

---

### 4.4 Decorator Pattern — Composable Cross-Cutting Pipeline *(Member 3 — To Be Finalized After Merge)*

> **[TODO — Member 3]:** Complete this section after merging `feat/decorators-gui`:
> - Document `PaymentProcessorDecorator`, `LoggingDecorator`, `FraudCheckDecorator`, and `RetryDecorator`.
> - Embed `docs/diagrams/decorator-sequence.mmd`.
> - Complete the Trade-off Analysis (Decorator vs. Inheritance hierarchy vs. Chain of Responsibility; ordering sensitivity such as putting `FraudCheck` outside `Retry` so fraudulent transactions are never retried).

---

## 5. AI Tool Usage Declaration

In accordance with the CSE351 Academic Integrity and AI Tool Usage policy, we declare the following use of AI assistance:
- **Tool Used:** Google Antigravity (Gemini)
- **Purpose:** Used as a development and design assistant for project architecture brainstorming, Maven/Java boilerplate scaffolding, JUnit 5 test case design, Mermaid UML diagram syntax drafting, and documentation structure review.
- **Verification & Ownership:** Every class, design pattern choice, trade-off analysis, and test case has been reviewed, tested (`mvn test`), and understood by all group members. Each group member is prepared to explain any part of the submitted architecture and code.
