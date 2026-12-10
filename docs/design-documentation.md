# Multi-Provider Payment Gateway — Design Documentation

**Course:** CSE351 — Design Patterns Term Project  
**Project Option:** #3 — Multi-Provider Payment Gateway  
**Language & Stack:** Java 17+, Apache Maven, Java Swing (GUI), JUnit 5  
**Simulation Statement:** All payment providers, API keys, cards, and transactions are 100% simulated. No real payment APIs or credentials are used anywhere in the system.

### Team Members & Contributions

| Team Member | Role & Responsibilities | Design Patterns & Modules Owned |
|---|---|---|
| **Yasin Taha İnal** *(Team Representative)* | Project architecture, Maven setup, core domain models & interfaces, unit tests, documentation lead & integration | **Strategy Pattern** (`strategy/`, `CorePaymentProcessor`), **Proxy Pattern** (`proxy/`: `PaymentGatewayProxy`, `AccessControlPolicy`, `RateLimiter`), `model/`, `StrategyTest`, `ProxyTest`, Strategy & Proxy UML diagrams & trade-offs |
| **Servet Çalikkılıç** | Simulated third-party provider SDKs, provider adapters, error/unit conversion, adapter tests & UML updates | **Adapter Pattern** (`provider/sdk/`, `provider/adapter/`: Stripe, PayPal, Iyzico SDKs & Adapters), `AdapterTest`, Overall Class Diagram updates, Adapter UML sequence diagram & trade-offs |
| **Mehmet Emin Ejderha** | Cross-cutting decorator pipeline, interactive Swing GUI, composition root, decorator & integration tests | **Decorator Pattern** (`decorator/`: `PaymentProcessorDecorator`, `LoggingDecorator`, `FraudCheckDecorator`, `RetryDecorator`), Swing GUI (`ui/`: `GatewayService`, `PaymentGatewayFrame`, `Main`), `DecoratorTest`, `GatewayServiceTest`, Decorator UML sequence diagram & trade-offs |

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

*(Source file: `docs/diagrams/class-diagram.mmd`)*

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
        +processPayment(request: PaymentRequest) PaymentResult
        +processRefund(request: RefundRequest) PaymentResult
    }

    class LoggingDecorator {
        -auditLogs: List~String~
        +processPayment(request: PaymentRequest) PaymentResult
        +processRefund(request: RefundRequest) PaymentResult
        +getAuditLogs() List~String~
    }
    class FraudCheckDecorator {
        -amountLimit: BigDecimal
        -blacklistedCardPrefixes: Set~String~
        -blacklistedEmails: Set~String~
        +processPayment(request: PaymentRequest) PaymentResult
    }
    class RetryDecorator {
        -maxRetries: int
        +processPayment(request: PaymentRequest) PaymentResult
        +processRefund(request: RefundRequest) PaymentResult
    }

    class StripeProviderAdapter {
        -sdk: SimulatedStripeSdk
        +charge(request: PaymentRequest) PaymentResult
        +refund(request: RefundRequest) PaymentResult
        +getSdk() SimulatedStripeSdk
    }
    class PayPalProviderAdapter {
        -sdk: SimulatedPayPalSdk
        +charge(request: PaymentRequest) PaymentResult
        +refund(request: RefundRequest) PaymentResult
        +getSdk() SimulatedPayPalSdk
    }
    class IyzicoProviderAdapter {
        -sdk: SimulatedIyzicoSdk
        +charge(request: PaymentRequest) PaymentResult
        +refund(request: RefundRequest) PaymentResult
        +getSdk() SimulatedIyzicoSdk
    }

    class SimulatedStripeSdk {
        +createCharge(amountInCents: int, isoCurrency: String, cardToken: String) StripeChargeResponse
        +createRefund(chargeId: String, amountInCents: int) StripeRefundResponse
        +setOnline(online: boolean) void
        +setFailNextAttempts(attempts: int) void
    }
    class SimulatedPayPalSdk {
        +sendPayment(totalAmount: double, currencyCode: String, payerEmail: String) PayPalReceipt
        +reversePayment(receiptId: String, amount: double) PayPalReceipt
        +setServiceUp(serviceUp: boolean) void
        +setFailNextAttempts(attempts: int) void
    }
    class SimulatedIyzicoSdk {
        +executePosPayment(price: BigDecimal, cardNo: String, installmentCount: int, currencyIso: String) IyzicoPosResult
        +cancelOrRefund(posReferenceId: String, price: BigDecimal) IyzicoPosResult
        +setActive(active: boolean) void
        +setFailNextAttempts(attempts: int) void
    }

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

### 4.3 Adapter Pattern — Unifying Simulated Provider SDKs

#### Why It Was Chosen
Every payment provider ships its own SDK, and the three simulated SDKs in this project are deliberately incompatible. Without an adapter layer, `CorePaymentProcessor` and every routing strategy would need provider-specific `if-else` code for each SDK. The Adapter pattern converts each SDK (`Adaptee`) into the single `PaymentProvider` interface (`Target`), so the rest of the system works with one contract only.

| Aspect | `SimulatedStripeSdk` | `SimulatedPayPalSdk` | `SimulatedIyzicoSdk` |
|---|---|---|---|
| Charge method | `createCharge(int amountInCents, String isoCurrency, String cardToken)` | `sendPayment(double totalAmount, String currencyCode, String payerEmail)` | `executePosPayment(BigDecimal price, String cardNo, int installmentCount, String currencyIso)` |
| Refund method | `createRefund(String chargeId, int amountInCents)` | `reversePayment(String receiptId, double amount)` | `cancelOrRefund(String posReferenceId, BigDecimal price)` |
| Money type | `int` cents | `double` | `BigDecimal` |
| Payer identity | card token (`tok_` + card number) | payer e-mail | raw card number + installment count |
| Return type | `StripeChargeResponse`, `StripeRefundResponse` | `PayPalReceipt` | `IyzicoPosResult` |
| Outage switch | `setOnline(boolean)` | `setServiceUp(boolean)` | `setActive(boolean)` |

Each adapter (`StripeProviderAdapter`, `PayPalProviderAdapter`, `IyzicoProviderAdapter`) implements `PaymentProvider` and performs four jobs: (1) converts the domain `PaymentRequest` / `RefundRequest` into the SDK's units and parameters, (2) calls the SDK, (3) maps the SDK-specific response into a unified `PaymentResult`, and (4) appends an `Adapter` `PipelineStep` that records the conversion (for example `Adapted BigDecimal -> 10050 cents`), which the GUI shows in the live trace.

Error mapping is part of the adapter's responsibility. Outages and transient network failures become `PaymentStatus.PROVIDER_ERROR`, which `RetryDecorator` may retry. Card rejections, an unsupported currency, a missing PayPal payer e-mail, an invalid installment count, an amount that does not fit Stripe's `int` cents, and permanently rejected refunds (unknown transaction, refund exceeding the remaining amount) become `PaymentStatus.DECLINED`, which must never be retried. Each adapter also exposes `getSdk()` so the GUI and tests can toggle the outage and transient-failure simulation switches.

#### Sequence Diagram (Adapter)
*(Source file: `docs/diagrams/adapter-sequence.mmd`)*

```mermaid
sequenceDiagram
    autonumber
    participant Core as CorePaymentProcessor (Client of Target)
    participant Stripe as StripeProviderAdapter (Adapter)
    participant StripeSdk as SimulatedStripeSdk (Adaptee)
    participant PayPal as PayPalProviderAdapter (Adapter)
    participant PayPalSdk as SimulatedPayPalSdk (Adaptee)

    Note over Core, PayPalSdk: Core only knows the PaymentProvider interface (Target) and never sees SDK types

    rect rgb(232, 245, 233)
        Note over Core, StripeSdk: Scenario 1 - Normal charge (BigDecimal 100.50 USD becomes int cents)
        Core->>Stripe: charge(PaymentRequest 100.50 USD)
        activate Stripe
        Stripe->>Stripe: isAvailable() is true
        Stripe->>Stripe: toCents(100.50) = 10050
        Stripe->>StripeSdk: createCharge(10050, "USD", "tok_4111...")
        StripeSdk-->>Stripe: StripeChargeResponse(approved, chargeId=ch_1001)
        Stripe->>Stripe: estimateFee(100.50) = 3.21
        Stripe-->>Core: PaymentResult(SUCCESS, trace=[Adapter PASS])
        deactivate Stripe
    end

    rect rgb(227, 242, 253)
        Note over Core, PayPalSdk: Scenario 2 - Same request shape, different SDK (BigDecimal becomes double + payer e-mail)
        Core->>PayPal: charge(PaymentRequest 100.50 EUR)
        activate PayPal
        PayPal->>PayPal: amount.doubleValue() = 100.5
        PayPal->>PayPalSdk: sendPayment(100.5, "EUR", "buyer@example.com")
        PayPalSdk-->>PayPal: PayPalReceipt(ok, receiptId=PP-5001)
        PayPal-->>Core: PaymentResult(SUCCESS, trace=[Adapter PASS])
        deactivate PayPal
    end

    rect rgb(255, 235, 238)
        Note over Core, StripeSdk: Scenario 3 - Simulated outage (setOnline(false))
        Core->>Stripe: charge(PaymentRequest)
        activate Stripe
        Stripe->>Stripe: isAvailable() is false
        Note right of Stripe: SDK is never called
        Stripe-->>Core: PaymentResult(PROVIDER_ERROR, trace=[Adapter FAIL])
        deactivate Stripe
    end

    rect rgb(255, 243, 224)
        Note over Core, StripeSdk: Scenario 4 - Transient failure (setFailNextAttempts(1))
        Core->>Stripe: charge(PaymentRequest)
        Stripe->>StripeSdk: createCharge(...)
        StripeSdk-->>Stripe: StripeChargeResponse(failed, network error)
        Stripe-->>Core: PaymentResult(PROVIDER_ERROR, trace=[Adapter FAIL])
        Note over Core, Stripe: RetryDecorator treats PROVIDER_ERROR as retryable, DECLINED as final
    end
```

#### Trade-off Analysis
- **Alternatives Considered:**
  1. *Modifying the SDKs to implement `PaymentProvider` directly:* Not realistic for third-party SDKs, because their source is not ours to change. Even for our simulated SDKs it would couple vendor-specific code to our domain model and break the point of simulating independent vendors.
  2. *Class Adapter (inheriting from each SDK and implementing `PaymentProvider`):* Java has no multiple inheritance of classes, and it would bind each adapter to one concrete SDK class and expose the SDK's full public API through the adapter. We use an Object Adapter (composition) instead, which also lets tests inject a pre-configured SDK through the constructor.
  3. *Provider-specific `if-else` or `switch` blocks inside `CorePaymentProcessor`:* Simple for one or two providers, but every new provider forces edits in the core and in every strategy, violating the Open/Closed Principle.
- **Why Adapter Was Preferred:** Adding a new provider means adding one adapter class and registering it in the provider list. Nothing in `CorePaymentProcessor`, the strategies, the decorators, or the proxy changes. Unit conversion and error mapping live in exactly one place per provider, and each adapter is testable in isolation (`AdapterTest`).
- **Costs Introduced:** Three extra wrapper classes plus mapping boilerplate (money conversion, status mapping, trace steps) that is partly duplicated across adapters. Conversions can lose information: `BigDecimal` to `double` for PayPal can introduce floating-point representation error, and Stripe's cents require rounding to two decimals (`HALF_UP`), so currencies with different minor units would need extra handling. A thin adapter also cannot hide capabilities that exist only in one SDK, such as Iyzico installments, which other providers simply ignore.

---

### 4.4 Decorator Pattern — Composable Cross-Cutting Pipeline

#### Why It Was Chosen
A payment gateway needs several behaviours around the core payment logic that have nothing to do with routing or provider APIs: an audit trail, fraud screening, and automatic retry of transient provider failures. Each of these must be switchable on its own (the GUI exposes one checkbox per behaviour) and they must combine freely. Hardcoding them inside `CorePaymentProcessor` would mix unrelated responsibilities into one class and make each behaviour impossible to turn off independently. Subclassing would need one class per combination (`LoggingFraudRetryProcessor`, `LoggingRetryProcessor`, ...): 2^3 = 8 classes for three behaviours, doubling with every new one.

The Decorator pattern wraps the `PaymentProcessor` (`Component`) with small objects that implement the same interface. Every decorator adds one behaviour and then delegates to the object it wraps, so the chain can be assembled at runtime in any combination and order.

| Class | GoF Role | Behaviour |
|---|---|---|
| `PaymentProcessor` | `Component` | Common interface (`processPayment`, `processRefund`), shared with the Proxy |
| `CorePaymentProcessor` | `ConcreteComponent` | Strategy routing + adapter call |
| `PaymentProcessorDecorator` | `Decorator` (abstract) | Holds `wrapped` (non-null) and forwards both operations by default |
| `LoggingDecorator` | `ConcreteDecorator` | Writes `START`/`END` audit lines with `getMaskedCardNumber()` only, measures time with `System.nanoTime()`, appends a `Logging` step. The audit list can be shared, so logs survive when the GUI rebuilds the chain |
| `FraudCheckDecorator` | `ConcreteDecorator` | Blocks amounts above `10000`, cards starting with `6666` and the e-mail `fraud@bad.com`. A risky payment returns `BLOCKED_BY_FRAUD` **without calling** the wrapped component. Refunds pass through (already ADMIN-only via the Proxy) |
| `RetryDecorator` | `ConcreteDecorator` | Re-invokes the wrapped component while the result is `PROVIDER_ERROR`, up to `maxRetries` (default 3). `SUCCESS`, `DECLINED`, `BLOCKED_BY_FRAUD` stop immediately. Records the attempt count as a step. Applies to refunds as well |

The composition root `GatewayService` builds the chain for each request from the GUI checkboxes:

```text
PaymentGatewayProxy -> [LoggingDecorator] -> [FraudCheckDecorator] -> [RetryDecorator] -> CorePaymentProcessor
```

Because `PaymentResult` is immutable, decorators never mutate it. They return a copy with `withPrependedStep(...)` (FraudCheck, Retry: steps executed before delegating) or `withAppendedStep(...)` (Logging: completion step). A typical trace in the GUI therefore reads `Proxy → FraudCheck → Retry → Strategy → Adapter → Logging`.

#### Sequence Diagram (Decorator)
*(Source file: `docs/diagrams/decorator-sequence.mmd`)*

```mermaid
sequenceDiagram
    autonumber
    participant Proxy as PaymentGatewayProxy (Client of Component)
    participant Log as LoggingDecorator (ConcreteDecorator)
    participant Fraud as FraudCheckDecorator (ConcreteDecorator)
    participant Retry as RetryDecorator (ConcreteDecorator)
    participant Core as CorePaymentProcessor (ConcreteComponent)

    Note over Proxy, Core: Chain assembled per request from GUI checkboxes: Logging(FraudCheck(Retry(Core)))

    rect rgb(232, 245, 233)
        Note over Proxy, Core: Scenario 1 - Safe payment, transient failure recovered by Retry
        Proxy->>Log: processPayment(request)
        activate Log
        Log->>Log: audit "PAYMENT START" with masked card, start timer
        Log->>Fraud: processPayment(request)
        activate Fraud
        Fraud->>Fraud: detectRisk(request) is empty
        Fraud->>Retry: processPayment(request)
        activate Retry
        Retry->>Core: processPayment(request) attempt 1
        Core-->>Retry: PaymentResult(PROVIDER_ERROR)
        Note right of Retry: PROVIDER_ERROR is retryable
        Retry->>Core: processPayment(request) attempt 2
        Core-->>Retry: PaymentResult(SUCCESS, trace=[Strategy, Adapter])
        Retry-->>Fraud: result with prepended Retry step (recovered on attempt 2/4)
        deactivate Retry
        Fraud-->>Log: result with prepended FraudCheck step (Risk score OK)
        deactivate Fraud
        Log->>Log: audit "PAYMENT END", elapsed ms
        Log-->>Proxy: result with appended Logging step
        deactivate Log
    end

    rect rgb(255, 235, 238)
        Note over Proxy, Core: Scenario 2 - Fraudulent payment (amount over 10000 or blacklisted card or e-mail)
        Proxy->>Log: processPayment(request)
        activate Log
        Log->>Fraud: processPayment(request)
        activate Fraud
        Fraud->>Fraud: detectRisk(request) returns reason
        Note right of Fraud: Short-circuit - Retry and Core are never called
        Fraud-->>Log: PaymentResult(BLOCKED_BY_FRAUD, trace=[FraudCheck FAIL])
        deactivate Fraud
        Log->>Log: audit "PAYMENT END BLOCKED_BY_FRAUD"
        Log-->>Proxy: result with appended Logging step
        deactivate Log
    end

    rect rgb(255, 243, 224)
        Note over Proxy, Core: Scenario 3 - Card declined (final outcome, never retried)
        Proxy->>Log: processPayment(request)
        Log->>Fraud: processPayment(request)
        Fraud->>Retry: processPayment(request)
        Retry->>Core: processPayment(request) attempt 1
        Core-->>Retry: PaymentResult(DECLINED)
        Note right of Retry: DECLINED is final, stop after 1 attempt
        Retry-->>Fraud: result with Retry step
        Fraud-->>Log: result with FraudCheck step
        Log-->>Proxy: result with Logging step
    end
```

#### Trade-off Analysis
- **Alternatives Considered:**
  1. *Inheritance hierarchy (subclassing `CorePaymentProcessor`):* Each behaviour combination becomes a separate subclass, causing class explosion, and the combination is fixed at compile time. The GUI requirement of toggling checkboxes per request cannot be met without instantiating different subclasses for every combination.
  2. *Chain of Responsibility (handler list):* Also composes behaviours, but a CoR handler typically decides whether to *handle or pass* a request, and handlers do not naturally post-process the response on the way back. Our behaviours wrap the call (Logging measures before and after, Retry re-invokes the inner call several times), which matches the Decorator's "same interface, wrap and delegate" structure better. Decorators also keep the `PaymentProcessor` type, so the Proxy can wrap a decorated chain without knowing it is decorated.
  3. *Boolean flags inside `CorePaymentProcessor` (`if (loggingEnabled) ...`):* Simplest to write, but violates the Single Responsibility and Open/Closed principles: every new concern means editing the core, and the concerns cannot be unit tested in isolation.
- **Why Decorator Was Preferred:** Each concern lives in one small class with its own tests (`DecoratorTest`), new concerns are added without touching existing code, and any subset can be combined at runtime. The Proxy and Decorator share the `PaymentProcessor` interface, so the whole pipeline is built from interchangeable layers.
- **Costs Introduced:**
  - *Ordering sensitivity:* The same decorators in a different order behave differently. `FraudCheck` must sit **outside** `Retry` so a fraudulent payment is rejected once and never retried, and `Logging` is outermost so even fraud-blocked requests are audited. If `Retry` wrapped `FraudCheck`, every retry would repeat the fraud check, and if `Logging` were innermost, blocked payments would leave no audit line. The order is therefore fixed in one place (`GatewayService.buildPipeline`) rather than left to callers.
  - *Many small objects and deeper call stacks:* A request passes through up to five `PaymentProcessor` layers, which makes debugging harder. The `PipelineStep` trace mitigates this by showing exactly which layer did what.
  - *Identity and type checks break:* A decorated processor is not an instance of `CorePaymentProcessor`, so code cannot call core-specific methods (such as `setSelectionStrategy`) through the chain. `GatewayService` keeps a direct reference to the core for that purpose.
  - *Retry is only safe for idempotent failures:* Retrying `PROVIDER_ERROR` assumes the failed attempt did not charge the card. Our simulated SDKs guarantee this. A real system would need idempotency keys.

---

## 5. AI Tool Usage Declaration

In accordance with the CSE351 Academic Integrity and AI Tool Usage policy, we declare the following use of AI assistance:
- **Tool Used:** Google Antigravity (Gemini)
- **Purpose:** Used as a development and design assistant for project architecture brainstorming, Maven/Java boilerplate scaffolding, JUnit 5 test case design, Mermaid UML diagram syntax drafting, and documentation structure review.
- **Verification & Ownership:** Every class, design pattern choice, trade-off analysis, and test case has been reviewed, tested (`mvn test`), and understood by all group members. Each group member is prepared to explain any part of the submitted architecture and code.
