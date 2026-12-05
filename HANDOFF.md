# Multi-Provider Payment Gateway — Ekip Geliştirme ve Görev Devir Rehberi (HANDOFF)

Selam ekip! Projenin temel iskeletini, ortak arayüzlerini (kontratları), **Strategy Pattern**, **Proxy Pattern** katmanlarını ve kendi JUnit 5 unit testlerimi tamamladım. Kod şu an temiz derleniyor ve tüm çekirdek testler yeşil geçiyor.

Bu belge; projeyi nasıl çalıştıracağınızı, mimarinin nasıl işlediğini ve **birbirimizin dosyalarıyla çakışmadan (merge conflict yaşamadan)** kendi kısımlarınızı nasıl geliştireceğinizi adım adım özetler.

---

## 1. Hızlı Başlangıç (İlk Kurulum)

Bilgisayarınızda **JDK 17+** ve **Maven** kurulu olmalıdır.

```bash
# 1. Repoyu klonlayın
git clone https://github.com/yasininal/multi-provider-payment-gateway.git
cd multi-provider-payment-gateway

# 2. Projeyi derleyip mevcut testleri çalıştırın
mvn test
```

Eğer `BUILD SUCCESS` görüyorsanız ortamınız hazır demektir. IntelliJ IDEA veya VS Code'da doğrudan `pom.xml` dosyasının olduğu klasörü açabilirsiniz.

---

## 2. Genel Mimari ve Akış

Sistemde her ödeme/iade isteği şu 4 katmandan sırayla geçer:

```text
[Swing GUI]
     │
     ▼
1. PROXY      (PaymentGatewayProxy)    → [TAMAMLANDI] API Key, Rol (ADMIN/MERCHANT/GUEST), Rate Limit
     │
     ▼
2. DECORATOR  (Logging/Fraud/Retry)    → [ARKADAŞ 2]  Dinamik açılıp kapanabilen kontroller
     │
     ▼
3. STRATEGY   (CorePaymentProcessor)   → [TAMAMLANDI] En ucuz / Para birimi / Güvenilirlik / Manuel seçim
     │
     ▼
4. ADAPTER    (Stripe/PayPal/Iyzico)   → [ARKADAŞ 1]  Farklı simüle SDK'ları tek arayüze çevirme
```

### Halihazırda Hazır Olan Paketler (Dokunmanıza Gerek Yok)
- `com.paymentgateway.model`: `Currency`, `UserRole`, `PaymentStatus`, `PipelineStep`, `PaymentRequest`, `RefundRequest`, `PaymentResult`
- `com.paymentgateway.core`:
  - `PaymentProvider` → **Adapter Pattern'in `Target` arayüzü** (Arkadaş 1 bunu `implements` edecek)
  - `PaymentProcessor` → **Decorator'ın `Component` ve Proxy'nin `Subject` arayüzü** (Arkadaş 2 bunu `implements` edecek)
  - `CorePaymentProcessor` → Strategy `Context` + çekirdek işlemci
- `com.paymentgateway.strategy`: `ProviderSelectionStrategy` + `LowestFeeStrategy`, `CurrencyBasedStrategy`, `ReliabilityPriorityStrategy`, `ManualSelectionStrategy`
- `com.paymentgateway.proxy`: `PaymentGatewayProxy`, `AccessControlPolicy`, `RateLimiter`

> **Önemli Bilgi (`PipelineStep`):** Her katman kendi çalıştığı adımı `PaymentResult` içine ekler.
> - **Adapter** sonucu üretirken `List.of(PipelineStep.passed("Adapter", "StripeProviderAdapter", "..."))` verir.
> - **Decorator** ise alt katmandan gelen `PaymentResult`'a `result.withPrependedStep(...)` veya `result.withAppendedStep(...)` ile kendi adımını ekler.
> - Böylece GUI'de bir işlemin geçtiği tüm katmanlar adım adım görünecektir!

---

## 3. Görev Paketi — Arkadaş 1 (Adapter Pattern + Sağlayıcı Simülasyonu)

**Branch adın:**
```bash
git checkout -b feat/adapters
```

**Çalışacağın paketler (başka paketlere dokunmana gerek yok):**
- `src/main/java/com/paymentgateway/provider/sdk/`
- `src/main/java/com/paymentgateway/provider/adapter/`
- `src/test/java/com/paymentgateway/provider/`

### A) Simüle Edilmiş 3 Farklı SDK (`provider/sdk/`)
> **KRİTİK KURAL:** Gerçek ödeme API'si veya gerçek anahtar **kesinlikle kullanılmayacak**. Tümü Java içinde simüle edilecek.

Adapter Pattern'in gerçek değerini göstermek için 3 SDK'nın metot isimleri, parametre tipleri ve dönüş modelleri **bilerek birbirinden farklı** olmalı:

1. **`SimulatedStripeSdk`**
   - Ödeme metodu örneği: `StripeChargeResponse createCharge(int amountInCents, String isoCurrency, String cardToken)` *(Tutar kuruş/cent cinsinden `int`!)*
   - İade metodu örneği: `StripeRefundResponse createRefund(String chargeId, int amountInCents)`
   - Simülasyon anahtarları: `setOnline(boolean)` (outage simülasyonu) ve `setFailNextAttempts(int)` (RetryDecorator'ı test etmek için geçici ağ hatası simülasyonu).
2. **`SimulatedPayPalSdk`**
   - Ödeme metodu örneği: `PayPalReceipt sendPayment(double totalAmount, String currencyCode, String payerEmail)` *(Tutar `double` + e-posta bazlı!)*
   - İade metodu örneği: `PayPalReceipt reversePayment(String receiptId, double amount)`
   - Simülasyon anahtarları: `setServiceUp(boolean)` + `setFailNextAttempts(int)`.
3. **`SimulatedIyzicoSdk`**
   - Ödeme metodu örneği: `IyzicoPosResult executePosPayment(BigDecimal price, String cardNo, int installmentCount, String currencyIso)` *(Taksit sayısı destekli yerel POS API'si!)*
   - İade metodu örneği: `IyzicoPosResult cancelOrRefund(String posReferenceId, BigDecimal price)`
   - Simülasyon anahtarları: `setActive(boolean)` + `setFailNextAttempts(int)`.

### B) 3 Adapter Sınıfı (`provider/adapter/`)
Hepsi `com.paymentgateway.core.PaymentProvider` arayüzünü `implements` edecek:

| Adapter Sınıfı | `getProviderName()` | Örnek Komisyon (`estimateFee`) | Desteklenen Para Birimleri | Güvenilirlik (`getReliabilityScore`) |
|---|---|---|---|---|
| `StripeProviderAdapter` | `"Stripe"` | `%2.9 + 0.30` | `USD, EUR, GBP` | `0.99` |
| `PayPalProviderAdapter` | `"PayPal"` | `%3.5` | `USD, EUR, GBP` | `0.97` |
| `IyzicoProviderAdapter` | `"Iyzico"` | `%2.0` | `TRY, USD, EUR` | `0.95` |

> **Dikkat:** `getProviderName()` değerleri tam olarak `"Stripe"`, `"PayPal"`, `"Iyzico"` olsun; çünkü `CurrencyBasedStrategy` varsayılan olarak bu isimlerle eşleştirme yapıyor!

#### Örnek Adapter `charge(...)` Dönüş Şablonu:
```java
@Override
public PaymentResult charge(PaymentRequest request) {
    if (!isAvailable()) {
        PipelineStep step = PipelineStep.failed("Adapter", "StripeProviderAdapter", "Stripe SDK is currently offline");
        return PaymentResult.failure("Stripe", PaymentStatus.PROVIDER_ERROR,
                request.getAmount(), request.getCurrency(), "Stripe outage", List.of(step));
    }

    int cents = request.getAmount().movePointRight(2).intValueExact(); // BigDecimal -> int cents
    StripeChargeResponse resp = sdk.createCharge(cents, request.getCurrency().name(), "tok_" + request.getCardNumber());

    if (resp.approved()) {
        BigDecimal fee = estimateFee(request.getAmount());
        PipelineStep step = PipelineStep.passed("Adapter", "StripeProviderAdapter",
                "Adapted BigDecimal -> " + cents + " cents; Stripe tx=" + resp.chargeId());
        return PaymentResult.success(resp.chargeId(), "Stripe", request.getAmount(), fee,
                request.getCurrency(), "Approved by Stripe", List.of(step));
    } else {
        PipelineStep step = PipelineStep.failed("Adapter", "StripeProviderAdapter", resp.errorMessage());
        return PaymentResult.failure("Stripe", PaymentStatus.PROVIDER_ERROR,
                request.getAmount(), request.getCurrency(), resp.errorMessage(), List.of(step));
    }
}
```

### C) Unit Testlerin & Dokümantasyon Payın
- **Unit Testler (`provider/AdapterTest.java`):**
  - 3 adapter için başarılı ödeme ve kuruş/double/taksit çevrim kontrolü
  - Başarılı iade (`refund`)
  - Outage durumunda `isAvailable() == false` ve `PROVIDER_ERROR` dönüşü
  - Geçici hata (transient failure) simülasyonu
- **Dokümantasyon & Video Payın:**
  - Genel **Class Diagram** + **Adapter Sequence Diagramı** + Adapter Trade-off analizi
  - YouTube videosunda (~3 dk): Adapter Pattern, 3 farklı SDK'nın birleştirilmesi ve outage simülasyonu

---

## 4. Görev Paketi — Arkadaş 2 (Decorator Pattern + Swing GUI)

**Branch adın:**
```bash
git checkout -b feat/decorators-gui
```

**Çalışacağın paketler:**
- `src/main/java/com/paymentgateway/decorator/`
- `src/main/java/com/paymentgateway/ui/`
- `src/test/java/com/paymentgateway/decorator/`

### A) Decorator Pattern (`decorator/`)
Hepsi `com.paymentgateway.core.PaymentProcessor` arayüzünü uygular:

1. **`PaymentProcessorDecorator` (abstract sınıf):**
   ```java
   public abstract class PaymentProcessorDecorator implements PaymentProcessor {
       protected final PaymentProcessor wrapped;

       protected PaymentProcessorDecorator(PaymentProcessor wrapped) {
           this.wrapped = Objects.requireNonNull(wrapped, "wrapped processor must not be null");
       }
   }
   ```
2. **`LoggingDecorator`:**
   - İşlem öncesi ve sonrası zaman ölçer (`System.nanoTime()`), kartı **mutlaka `request.getMaskedCardNumber()`** ile maskeler.
   - Bir `List<String> auditLogs` tutar (`getAuditLogs()` metodu ile GUI'deki log paneline aktarılabilir).
   - Dönen sonuca `result.withAppendedStep(PipelineStep.passed("Decorator", "LoggingDecorator", "Logged tx in X ms (card " + request.getMaskedCardNumber() + ")"))` ekler.
3. **`FraudCheckDecorator`:**
   - Ödeme tutarı belirlenen limiti (örn. `10000`) aşıyorsa **veya** kart numarası/e-posta kara listedeyse (örn. `"6666"` ile başlayan test kartı veya `"fraud@bad.com"`):
     - Alt katmanı (`wrapped`) **çağırmadan** doğrudan `PaymentResult.failure("N/A", PaymentStatus.BLOCKED_BY_FRAUD, ...)` döner!
   - Risk yoksa `wrapped.processPayment(request)` çağırır ve başına `PipelineStep.passed("Decorator", "FraudCheckDecorator", "Risk score OK")` ekler.
4. **`RetryDecorator`:**
   - Parametre: `int maxRetries` (örn. 3).
   - `wrapped.processPayment(request)` sonucu `PaymentStatus.PROVIDER_ERROR` ise en fazla `maxRetries` kez tekrar dener.
   - Başarılı olursa veya başka bir hata (`DECLINED`, `BLOCKED_BY_FRAUD`) gelirse hemen durur; toplam deneme sayısını `PipelineStep` olarak ekler.

### B) Swing GUI (`ui/`)
Tek bir temiz pencere (`PaymentGatewayFrame`) + başlatıcı (`Main.java`):
- **Sol Panel (İstek & Kontroller):**
  - Tutar, Para Birimi (`TRY/USD/EUR/GBP`), Kart No (varsayılan simüle kart `4111-1111-1111-4242`), E-posta, Taksit sayısı
  - **API Key / Rol Seçici (Proxy testi için):**
    - `ADMIN-KEY-001 (ADMIN)`
    - `MERCHANT-KEY-001 (MERCHANT)`
    - `GUEST-KEY-001 (GUEST)`
    - `INVALID-KEY (Unauthorized)`
  - **Strateji Seçici (Strategy testi için):** `Lowest Fee`, `Currency-Based`, `Highest Reliability`, `Manual Selection` (+ manuel sağlayıcı seçimi)
  - **Decorator Checkbox'ları:** `[x] Logging`, `[x] Fraud Check`, `[x] Auto-Retry` *(her işlemde seçili checkbox'lara göre zincir dinamik sarılır!)*
  - **Sağlayıcı Durumu (Outage Simülasyonu):** `[ ] Stripe Outage`, `[ ] PayPal Outage`, `[ ] Iyzico Outage`
  - Butonlar: **"Process Payment"** ve seçili satır için **"Refund Selected"** + **"Reset Rate Limit"**
- **Sağ Panel (Canlı Sonuç & Görselleştirme):**
  - **Canlı Pipeline Trace:** `result.getTrace()` listesini satır satır (`[PASS]` yeşil / `[FAIL]` kırmızı) gösteren alan.
  - **İşlem Geçmişi Tablosu (`JTable`):** Tx ID, Provider, Status, Amount, Fee, Currency.
  - **Audit Log Alanı:** `LoggingDecorator`'ın ürettiği maskelenmiş log satırları.

> **Geliştirme İpucu:** Arkadaş 1'in branch'i `main`'e merge edilmeden önce GUI'yi test ederken kendi tarafında geçici 1-2 basit mock `PaymentProvider` ile arayüzü tamamlayabilirsin; 8 Aralık entegrasyonunda `CorePaymentProcessor`'a gerçek `StripeProviderAdapter`, `PayPalProviderAdapter`, `IyzicoProviderAdapter` listesini bağlayacağız.

### C) Unit Testlerin & Dokümantasyon Payın
- **Unit Testler (`decorator/DecoratorTest.java`):**
  - `FraudCheckDecorator`: Yüksek tutar veya kara liste kartı bloke edip alt katmanı çağırmadığını doğrula.
  - `LoggingDecorator`: Maskelenmiş kart numarasıyla log kaydı düştüğünü ve ham kart numarasının logda **geçmediğini** doğrula.
  - `RetryDecorator`: İlk 2 denemede `PROVIDER_ERROR` verip 3. denemede başaran sahte processor ile kurtarmayı doğrula.
  - Kombinasyon testi: `Logging(Fraud(Retry(Core)))` zincirinin birlikte çalıştığını doğrula.
- **Dokümantasyon & Video Payın:**
  - **Decorator Sequence Diagramı** + Decorator Trade-off analizi
  - YouTube videosunda (~3.5 dk): Decorator Pattern + **Canlı GUI Demo** (normal ödeme, fraud engelleme, yetkisiz refund, outage failover)

---

## 5. Git Kuralları ve Takvim

- **`main` dalına doğrudan push atmayın.** Kendi branch'inizde çalışıp bitince Pull Request (PR) açın, birlikte inceleyip birleştirelim.
- **PR açmadan önce mutlaka çalıştırın:** `mvn test` (tüm testler yeşil olmalı).
- **Takvim:**
  - **6–7 Aralık:** Arkadaş 1 (`feat/adapters`) ve Arkadaş 2 (`feat/decorators-gui`) geliştirme + testler
  - **8 Aralık:** PR'ların `main`'de birleştirilmesi, GUI + Adapter + Decorator + Proxy tam entegrasyonu ve 5 UML diyagramının son hali
  - **9 Aralık:** Tasarım dokümantasyonu son kontrol (AI kullanım beyanı + Pattern Mapping Table + Trade-off'lar) ve **İngilizce YouTube videosu çekimi** (maks. 10 dk, Unlisted, 3 kişi konuşacak)
  - **10 Aralık:** **Son Teslim Günü** (geç teslim yok!)

Herhangi bir arayüz veya metot konusunda sorunuz olursa hemen yazın, hızlıca netleştirelim. Kolay gelsin!
