# Product Requirements & Low-Level Technical Design (PRD + LLD)
**Product Name:** Blupie *(Intent-First Mindful UPI Expense Tracker)*  
**Package ID:** `com.blupie.app`  
**Platform:** Android (Native)  
**Architecture Paradigm:** Offline-First, Single-Activity, Unidirectional Data Flow (UDF)  
**Document Scope:** Product Requirements, Framework Selection, Design System Engineering Spec (100% Commercial-Free Assets), Low-Level Design (LLD), 10-Screen State Contracts, and Engineering Roadmap. *Final motion curves, micro-interactions, and transition choreography remain cleanly decoupled and owned by Design.*

---

## 1. Product Vision & Core Principle

Most expense trackers fail because they log money passively after the fact (via SMS scraping or bank aggregators) or demand heavy manual entry with zero behavioral payoff. **Blupie** flips the model around a single rule:

> **Pause before you pay. No expense is logged without capturing the user's intent and a message to their future self.**

### Target Scope (MVP — v1.0)
- **Local-First & Zero-Backend:** All financial intent, notes, and ledger records live exclusively on the user's device in SQLite. No cloud account, no bank credentials, no SMS-reading permission, and no Android Accessibility Service.
- **Honest Data Provenance:** Because a consumer expense tracker is not an NPCI-registered Payment Service Provider (PSP), every completed expense is explicitly tagged as `User-Confirmed` rather than bank-settled.
- **Resilient UPI Handoff:** Designed around real-world Indian UPI constraints—avoiding the failure modes of unsigned `upi://pay` deep links while still supporting fast handoff to installed UPI apps.
- **Future Me Reflection Loop:** Every spend captures an optional note addressed to the user's future self, surfaced back after configurable intervals (7 or 30 days) via local notifications, alongside tracking money saved from **Paused & Skipped** impulse spends.

### Explicit Non-Goals (v1.0)
- Acting as a Payment Aggregator, Payment Gateway, or UPI PSP.
- Guaranteeing bank-level settlement verification without a server-side PSP webhook ([PayU UPI Intent Docs](https://docs.payu.in/docs/upi-smart-intent-non-sdk-flow), [Google Pay UPI Callback API](https://developers.google.com/pay/india/api/psp/callback/overview)).
- iOS support (deferred until Android product-market fit; iOS restricts app-to-app UPI intent discovery even more strictly).

---

## 2. Framework & Tech Stack Decision

### Why Native Android (Kotlin + Jetpack Compose)

| Layer | Selected Technology | Rationale |
| :--- | :--- | :--- |
| **Language** | **Kotlin 2.x** + Coroutines & Flow | First-class null safety, sealed hierarchies for state machines, and structured concurrency for DB/IO operations. |
| **UI Framework** | **[Jetpack Compose](https://developer.android.com/develop/ui/compose/documentation)** | Declarative UI enables frosted glassmorphism surfaces, procedural `Canvas` Indian Rangoli linework, AGSL grain shaders, and custom 3D silver coin `graphicsLayer` animations without cross-platform bridge overhead. |
| **Architecture** | **Clean Architecture + MVI / UDF** | Strict separation between `domain` (pure Kotlin), `data` (Room + DataStore), `platform` (UPI intents, CameraX), and `ui` (state-driven screens). |
| **Local Database** | **[Room](https://developer.android.com/training/data-storage/room)** (SQLite) | Compile-time SQL verification, reactive `Flow` queries, WAL mode, and deterministic schema migrations (`version = 3`, 5 entities). |
| **On-Device AI** | **[LiteRT-LM](https://ai.google.dev/edge)** (`litertlm-android`) + **Gemma 3** | Offline CPU-only inference (`gemma3-270m-it-q8.litertlm`) with auto-load on send, 2.5m idle unload, and fresh per-turn ledger grounding. |
| **Preferences / Flags** | **Jetpack DataStore (Preferences)** | Type-safe, asynchronous storage for lightweight state (`activeHandoffId`, `defaultUpiPkg`, `defaultReflectionDays`, `biometricLockEnabled`). |
| **Dependency Injection** | **[Hilt](https://developer.android.com/training/dependency-injection/hilt-android)** | Standard Android DI with built-in ViewModel, Navigation, and WorkManager integration ([Hilt + Jetpack](https://developer.android.com/training/dependency-injection/hilt-jetpack)). |
| **Background Scheduling** | **[WorkManager](https://developer.android.com/develop/background-work/background-tasks/persistent)** | Guaranteed execution across app restarts and device reboots for abandoned-handoff nudges and 7/30-day "Future Me" reminders. |
| **QR Scanning** | **[CameraX](https://developer.android.com/jetpack/androidx/releases/camera) + [ML Kit Barcode Scanning](https://developers.google.com/ml-kit/vision/barcode-scanning/android)** *(or [Google Code Scanner](https://developers.google.com/ml-kit/vision/barcode-scanning))* | CameraX + ML Kit `MlKitAnalyzer` ([Android Media Docs](https://developer.android.com/media/camera/camerax/mlkitanalyzer)) supports Blupie's custom frosted-Rangoli viewfinder frame; Google Code Scanner is an optional permissionless fallback. |
| **SDK Targets** | `minSdk = 26` (Android 8.0), `targetSdk = 35`, `compileSdk = 35` | Covers >97% of active Indian Android devices while supporting modern `ActivityResultContracts`, notification channels, AGSL shaders (API 33+), and WorkManager (`compileSdk >= 33` per [WorkManager Release Notes](https://developer.android.com/jetpack/androidx/releases/work)). |

---

## 3. Design System Engineering Spec & Commercial-Free Assets

Blupie's locked-in visual direction combines a **grainy cerulean-to-ice-white atmospheric gradient**, **modern frosted glassmorphism**, **delicate Indian Rangoli / Kolam linework**, and a **minimalist 3D brushed-silver rupee (`₹`) coin**.

### 3.1 Commercial-Safe Production Asset Stack
Every production asset is selected for clean commercial distribution and zero third-party royalty/copyright risk:

| Asset Layer | Production Implementation | License / Ownership |
| :--- | :--- | :--- |
| **Editorial Serif Headlines** | **[Playfair Display](https://fonts.google.com/specimen/Playfair+Display)** | **SIL Open Font License (OFL)** — free to bundle in commercial apps ([OFL terms](https://github.com/google/fonts/blob/main/ofl/plusjakartasans/OFL.txt)). |
| **UI, Body & ₹ Numerals** | **[Plus Jakarta Sans](https://fonts.google.com/specimen/Plus+Jakarta+Sans)** (`fontFeatureSettings = "tnum"`) | **SIL Open Font License (OFL)** — free for commercial apps with crisp `₹` and tabular numeric alignment ([Fontsource](https://fontsource.org/fonts/plus-jakarta-sans/about)). |
| **Iconography & PSP Logos** | **[Lucide](https://lucide.dev/license)** (ISC), **[Phosphor](https://iconset.io/guides/open-source-icon-sets)** (MIT), or **Material Symbols** (Apache 2.0); **Runtime `PackageManager` Icons** for UPI Apps | Permissive open-source licenses for UI icons (include attribution in Settings → Open Source Licenses). **Never bundle trademarked GPay/PhonePe/Paytm/BHIM logos in the APK**; load each installed UPI app's official icon and label dynamically via `PackageManager` at runtime. |
| **Indian Rangoli Motifs** | **100% Original Procedural Compose `Canvas` / SVG** | Authored in-house as parametric polar-symmetry vector paths (`RangoliCanvasLayer`). Zero third-party reference images shipped in APK; infinitely sharp at any DPI (~3 KB). |
| **Atmospheric Gradient + Grain** | **Compose `Brush.radialGradient` + Procedural Grain** | Uses an Android 13+ AGSL `RuntimeShader` noise overlay (`~3–5%` opacity) with a lightweight tileable procedural alpha-noise PNG fallback for API 26–32. |
| **3D Brushed-Silver `₹` Coin** | **Original [Blender](https://www.blender.org/) Render / Lottie / Vector** | Modeled and rendered directly in open-source Blender (static WebP + lightweight spin/shimmer Lottie) or Compose `graphicsLayer` 3D tilt—ensuring 100% original IP ownership. |

### 3.2 Glassmorphism Performance Strategy (API 26–35)
- **Glass Card Primitive (`BlupieGlassCard`):** Semi-transparent ice-white fill (`#FFFFFF` at `42–62%` alpha over the cerulean mesh) + 1dp top-left-to-bottom-right specular border gradient (`#FFFFFF` 75% → `#FFFFFF` 15%) + subtle soft elevation shadow.
- **Backdrop Blur Guardrail:** Apply live `Modifier.blur()` / `RenderEffect` selectively on static headers, modal sheets, and floating navigation docks (API 31+); avoid heavy per-item live blur inside scrolling `LazyColumn` lists on mid-range Indian Android devices to guarantee locked 60/120fps scrolling.

### 3.3 Current Navigation & Product Topology (Implemented)
The implemented app streamlines the original 10-screen mockups into a focused **3-tab bottom dock** plus dedicated modal/flow routes (`BlupieRoutes.kt`):
1. **3-Tab Bottom Dock (`Home`, `Pay`, `Insights`):** `Home` (`home`) shows the monthly spend hero, `Manual` quick-log button, recent activity, and top-right shortcuts for **Ask Blupie** (`ai/chat`) and **Settings** (`settings`). `Pay` (`pay`) provides quick QR/UPI payment entry, and `Insights` (`insights`) combines the **Daily Spend Pace** chart, monthly navigation, **Ask Blupie** offline banner, and searchable/filterable **History**.
2. **Settings & Privacy Vault (`settings`):** Consolidates **On-device AI · Ask Blupie** model management (`Replace Model` / `Remove Copy`), **App Lock** (biometric/device PIN), **Auto-track UPI notifications** (`BlupieNotificationListenerService`), CSV Vault export, and **Open Source Licenses**.
3. **Intent-Preserving "Log a Spend" & `Pause & Skip`:** Tapping `Manual` or `Log a Spend` enters `intent/new` (`IntentCaptureScreen`), upholding Section 1's intent-first rule while allowing `AmountPayeeScreen` to save directly as `CONFIRMED_SUCCESS` (`MANUAL_NO_HANDOFF`) or pause & skip impulse spends.
4. **QR-First & Zero-Amount Guardrails:** Scanning a dynamic UPI QR populates `amountPaise` automatically if `am` is present, and `ReconcileScreen` blocks `Succeeded` confirmation if `editableAmountPaise == 0L`.
5. **List & Hero Currency Formatting:** Hero balances (`₹3,688.00`) display Indian digit grouping with two decimal places (`alwaysShowPaise = true`); compact ledger rows (`-₹33`, `-₹500`) omit `.00` when paise are zero (`alwaysShowPaise = false`), and `Paused & Skipped` rows omit the leading minus sign.

---

## 4. Critical Payment Architecture Decision: Dual-Mode UPI Handoff

### The Real-World UPI Constraint
Under the [NPCI UPI Linking Specifications](https://www.labnol.org/files/linking.pdf), `upi://pay` deep-link intents are designed for verified merchants (P2M) supplying a registered Merchant Category Code (`mc`), transaction reference (`tr`), and increasingly a cryptographic signature (`sign`) under [Signed Intent](https://razorpay.com/blog/upi-intent-vs-collect-success-rates/) rules. When a non-merchant app fires an unsigned `upi://pay` intent—especially toward a **personal VPA (P2P)**—major Indian UPI apps (Google Pay, PhonePe, Paytm) routinely reject the payment with generic risk-policy or limit errors ([r/androiddev](https://www.reddit.com/r/androiddev/comments/1wp68t9/unsigned_upipay_intents_from_a_nonmerchant/), [r/UPI](https://www.reddit.com/r/UPI/comments/1w8w4ob/upi_intent_payment_fails_with_risk_policy_error/), [Stack Overflow](https://stackoverflow.com/questions/64605705/android-upi-payment-intent-always-fails)).

### Selected Architecture: Dual-Mode Handoff Strategy (Phase 0 Verified)
Physical-device testing on **Xiaomi M2103K19PI (Android 13, API 33)** across 10 attempts confirmed that **Mode B2 (System Chooser `upi://pay`)** and **Mode B1 (Targeted `upi://pay`)** reliably reach the UPI PIN / payment flow (verified on `super.money`, `slice`, `Amazon Pay`, and System Chooser), whereas **Mode A (Native App Launch)** had high friction and resulted in user cancellations. Accordingly, Blupie defaults to **Mode B2 (System Chooser)** with **Mode B1** for pinned apps and **Mode A** as a fallback behind a single `UpiHandoffStrategy` interface:

| Mode | Mechanism | Reliability | When Used |
| :--- | :--- | :--- | :--- |
| **Mode B2: System Chooser `upi://pay` (Default / Recommended)** | Persist draft to Room → build `upi://pay?pa=...&pn=...&am=...&cu=INR&tn=...` → fire `Intent.createChooser(ACTION_VIEW)` → capture optional `onActivityResult` + always confirm on Screen 7. | **High (Phase 0 verified)** — avoids manual VPA entry inside UPI apps and respects user's preferred app per payment. | **Primary default** for QR scans, recent payees, and P2P/P2M intents without an immutable `sign` conflict. |
| **Mode B1: Targeted `upi://pay` (1-Tap Pinned App)** | Same `upi://pay` URI with `intent.setPackage(defaultUpiPkg)`. | **High (Phase 0 verified)** — 1-tap launch into `super.money`, `slice`, `Amazon Pay`, etc. | Used when the user pins a default UPI app in Settings / Screen 6. |
| **Mode A: Native App Launch (Fallback)** | Persist draft to Room → copy payee VPA & amount to clipboard → launch UPI app via `packageManager.getLaunchIntentForPackage(pkg)` → user pays natively → confirms on Screen 7. | **~100% PSP acceptance**, higher manual friction. | Automatic fallback when a scanned QR contains a cryptographic `sign` (and amount/note would alter it) or if a PSP blocks unsigned `upi://pay`. |

---

## 5. Low-Level Design (LLD)

### 5.1 High-Level Module & Package Structure

```text
com.blupie.app
├── core
│   ├── common          # Result wrappers, CoroutineDispatchers, Clock interface
│   ├── model           # Pure Kotlin domain models (ExpenseIntent, MoneyPaise, HandoffState)
│   └── validation      # VPA regex, amount bounds, URI sanitization
├── data
│   ├── local
│   │   ├── db          # BlupieDatabase, TypeConverters, Migrations
│   │   ├── entity      # Room @Entity tables
│   │   └── dao         # Room @Dao interfaces
│   ├── prefs           # UserPreferencesDataStore (activeHandoffId, defaultUpiPkg, appLock)
│   └── repository      # ExpenseRepositoryImpl, CategoryRepositoryImpl
├── domain
│   ├── repository      # Repository interfaces
│   ├── statemachine    # ExpenseStateMachine (valid state transitions)
│   └── usecase         # CreateDraftUseCase, LaunchUpiHandoffUseCase, ReconcileHandoffUseCase, etc.
├── platform
│   ├── upi             # UpiAppDiscovery, UpiUriBuilder, UpiUriParser, UpiResponseParser
│   ├── qr              # QrScannerGateway (CameraX + ML Kit / Google Code Scanner)
│   ├── export          # CsvVaultExporter (Storage Access Framework)
│   └── workers         # AbandonedHandoffWorker, FutureMeReflectionWorker
└── ui
    ├── designsystem    # BlupieTheme, BlupieGlassCard, GrainOverlay, RangoliCanvasLayer, SilverCoinView
    ├── contracts       # UiState, UiEvent, UiEffect per screen
    ├── onboarding      # Screen 1: Welcome & Story Onboarding
    ├── home            # Screen 2: Home Dashboard
    ├── intentcapture   # Screen 3: New Intent Capture
    ├── amountpayee     # Screen 4: Amount & Payee Entry
    ├── qrscanner       # Screen 5: Built-In UPI QR Scanner
    ├── handoff         # Screen 6: UPI App Handoff Chooser
    ├── reconcile       # Screen 7: Payment Confirmation & Reconciliation
    ├── reflection      # Screen 8: Future Me Reflection Card
    ├── insights        # Screen 9: Monthly Analytics & Paused-Spend Savings
    └── vault           # Screen 10: Activity Ledger & Offline Privacy Vault
```

---

### 5.2 Monetary Representation Rule
**Never use `Double` or `Float` for currency.** All monetary amounts are stored and calculated as **64-bit integer paise** (`Long`, where `₹250.50 = 25050L`) wrapped in a Kotlin value class. Display formatting uses **Indian numbering system grouping** (`en-IN`, e.g. `₹14,280.00` or `₹1,00,000`):

```kotlin
@JvmInline
value class MoneyPaise(val value: Long) {
    init { require(value >= 0L) { "Amount cannot be negative" } }

    fun toRupeesFormatted(alwaysShowPaise: Boolean = false): String {
        val rupees = value / 100
        val paise = value % 100
        val groupedRupees = formatIndianGrouping(rupees) // e.g., 14280 -> "14,280"
        return if (!alwaysShowPaise && paise == 0L) {
            "₹$groupedRupees"
        } else {
            "₹$groupedRupees.${paise.toString().padStart(2, '0')}"
        }
    }

    fun toUpiAmountParam(): String {
        val rupees = value / 100
        val paise = value % 100
        return "$rupees.${paise.toString().padStart(2, '0')}"
    }
}
```

---

### 5.3 Transaction Lifecycle State Machine (Process-Death Safe)

Heavy UPI apps routinely trigger [Android Process Death](https://medium.com/@anandwana/understanding-process-death-in-android-a-complete-guide-for-developers-e4c7e8e13a12) on backgrounded apps. To guarantee zero data loss:
1. Every draft is written to SQLite (`expense_intents`) **before** launching any external UPI app.
2. Its `id` (`UUID` string) is atomically saved to `DataStore` (`active_handoff_id`).
3. On `ON_RESUME` of `MainActivity` (whether returning normally or cold-restarting after process death), Blupie checks `active_handoff_id` and routes directly to **Screen 7 (Payment Confirmation)** if an unresolved `HANDOFF_LAUNCHED` record exists.

#### Allowed State Transitions

| From State | To State | Trigger | Notes |
| :--- | :--- | :--- | :--- |
| *(none)* | `DRAFT` | User starts logging intent (Screen 3) | Saved to Room immediately on "Next · Enter Amount". |
| `DRAFT` | `HANDOFF_LAUNCHED` | User taps "Open [UPI App]" (Screen 6) | Persists `handoff_launched_at` + `upi_package` + schedules 15-min `AbandonedHandoffWorker`. |
| `DRAFT` | `CONFIRMED_SUCCESS` | User chooses "Log a Spend" without UPI | Bypasses UPI handoff; `verification_source = MANUAL_NO_HANDOFF`. |
| `DRAFT` | `PAUSED_SKIPPED` | User decides not to buy after writing intent | Excluded from spend totals; counted in **"Saved from paused impulse spends"** on Screen 9 & Screen 10. |
| `HANDOFF_LAUNCHED` | `CONFIRMED_SUCCESS` | User taps "Succeeded" (Screen 7) | Stores optional callback `txn_ref`, clears `active_handoff_id`, schedules Future Me worker. |
| `HANDOFF_LAUNCHED` | `CONFIRMED_FAILED` | User taps "Failed / Cancelled" (Screen 7) | Excluded from spend totals; allows 1-tap retry (spawns new `handoff_attempts` row). |
| `HANDOFF_LAUNCHED` | `PENDING_BANK` | User taps "Still Pending" (Screen 7) | Kept out of finalized spend totals; badged `Pending Bank` in Ledger until resolved. |
| `HANDOFF_LAUNCHED` | `PAUSED_SKIPPED` | User cancels/skips payment after pausing | Excluded from spend totals; contributes to paused-spend savings metric. |
| `PENDING_BANK` | `CONFIRMED_SUCCESS` / `CONFIRMED_FAILED` | User resolves pending transaction later | Updates `resolved_at` timestamp. |

---

### 5.4 Room Database Schema (SQLite DDL & Entities)

**Database Config:** `BlupieDatabase`, `version = 1`, `exportSchema = true` (schemas exported to `/schemas` for automated migration tests), SQLite Write-Ahead Logging (WAL) enabled.

#### Table 1: `categories`
| Column | SQLite Type | Constraints | Description |
| :--- | :--- | :--- | :--- |
| `id` | `TEXT` | `PRIMARY KEY` | Stable slug (`food`, `travel`, `shopping`, `bills`, `health`, `entertainment`, `other`, or custom UUID). |
| `name` | `TEXT` | `NOT NULL` | Display label. |
| `icon_key` | `TEXT` | `NOT NULL` | Open-source icon token (Lucide/Phosphor). |
| `is_system` | `INTEGER` | `NOT NULL DEFAULT 1` | Prevents deletion of core categories. |
| `sort_order` | `INTEGER` | `NOT NULL DEFAULT 0` | Ordering index. |

#### Table 2: `expense_intents` (Core Ledger Table)
| Column | SQLite Type | Constraints | Description |
| :--- | :--- | :--- | :--- |
| `id` | `TEXT` | `PRIMARY KEY` | Client-generated UUIDv4 (idempotency key). |
| `reason` | `TEXT` | `NOT NULL` | Required user statement of why they are spending. |
| `future_me_note` | `TEXT` | `NULL` | Optional message to future self. |
| `category_id` | `TEXT` | `NOT NULL`, `FOREIGN KEY -> categories(id)` | Spending category. |
| `amount_paise` | `INTEGER` | `NOT NULL` | Stored as `Long` paise (`0` allowed during Mode A draft before final confirmation). |
| `recipient_name` | `TEXT` | `NULL` | Payee display name (from QR `pn` or manual input). |
| `recipient_vpa` | `TEXT` | `NULL` | Payee UPI ID (e.g., `chaiwala@okaxis`). |
| `state` | `TEXT` | `NOT NULL` | Enum: `DRAFT`, `HANDOFF_LAUNCHED`, `CONFIRMED_SUCCESS`, `CONFIRMED_FAILED`, `PENDING_BANK`, `PAUSED_SKIPPED`. |
| `verification_source` | `TEXT` | `NOT NULL` | Enum: `USER_CONFIRMED`, `CALLBACK_PREFILLED_USER_CONFIRMED`, `MANUAL_NO_HANDOFF`. |
| `handoff_mode` | `TEXT` | `NOT NULL` | Enum: `APP_LAUNCH_ONLY`, `UPI_INTENT_URI`, `NONE`. |
| `upi_app_package` | `TEXT` | `NULL` | Package name launched (e.g., `com.google.android.apps.nbu.paisa.user`). |
| `upi_txn_ref` | `TEXT` | `NULL` | Optional `txnRef` / `ApprovalRefNo` if returned by UPI callback. |
| `reflection_delay_days` | `INTEGER` | `NOT NULL DEFAULT 7` | Selected reflection cadence (`7` or `30`). |
| `reflection_due_at` | `INTEGER` | `NULL` | Epoch millis for scheduled "Future Me" reflection (`NULL` if `future_me_note` is blank). |
| `reflection_verdict` | `TEXT` | `NULL` | Post-reflection user rating: `WORTH_IT`, `NEUTRAL`, `COULD_SKIP`. |
| `reflection_responded_at` | `INTEGER` | `NULL` | Epoch millis when the user submitted their reflection verdict. |
| `created_at` | `INTEGER` | `NOT NULL` | Epoch millis when intent was created. |
| `updated_at` | `INTEGER` | `NOT NULL` | Epoch millis of last mutation. |
| `resolved_at` | `INTEGER` | `NULL` | Epoch millis when finalized. |

**Indices on `expense_intents`:**
- `idx_expense_state_updated ON expense_intents(state, updated_at DESC)` — fast lookup of unresolved handoffs, paused spends, and ledger feed.
- `idx_expense_category_created ON expense_intents(category_id, created_at DESC)` — fast monthly category aggregations.
- `idx_expense_reflection_due ON expense_intents(reflection_due_at)` — fast lookup of due Future Me reflections.

#### Table 3: `handoff_attempts` (Audit Trail for Retries & Diagnostics)
| Column | SQLite Type | Constraints | Description |
| :--- | :--- | :--- | :--- |
| `id` | `TEXT` | `PRIMARY KEY` | UUIDv4. |
| `expense_id` | `TEXT` | `NOT NULL`, `FOREIGN KEY -> expense_intents(id) ON DELETE CASCADE` | Parent expense intent. |
| `upi_package` | `TEXT` | `NOT NULL` | Target UPI app package. |
| `handoff_mode` | `TEXT` | `NOT NULL` | `APP_LAUNCH_ONLY` or `UPI_INTENT_URI`. |
| `raw_callback_response` | `TEXT` | `NULL` | Raw `response` extra from UPI app (truncated to 512 chars; never logs PINs or sensitive tokens). |
| `parsed_callback_status` | `TEXT` | `NULL` | `SUCCESS`, `FAILURE`, `SUBMITTED`, or `NO_CALLBACK`. |
| `launched_at` | `INTEGER` | `NOT NULL` | Epoch millis. |
| `returned_at` | `INTEGER` | `NULL` | Epoch millis when app resumed. |

#### Key DAO Queries
- `observeConfirmedExpenses(startEpoch: Long, endEpoch: Long): Flow<List<ExpenseWithCategory>>` — filters strictly `WHERE state = 'CONFIRMED_SUCCESS'`.
- `observePausedSavings(startEpoch: Long, endEpoch: Long): Flow<PausedSavingsSummary>` — `COUNT(*)` and `SUM(amount_paise)` `WHERE state = 'PAUSED_SKIPPED' AND updated_at BETWEEN :startEpoch AND :endEpoch` (plus an unbounded lifetime variant).
- `observePendingReconciliations(): Flow<List<ExpenseIntentEntity>>` — `WHERE state IN ('HANDOFF_LAUNCHED', 'PENDING_BANK') ORDER BY updated_at DESC`.
- `observeWeeklyDailyTotals(weekStartEpoch: Long, weekEndEpoch: Long): Flow<List<DailySpendRow>>` — `SUM(amount_paise)` grouped by local calendar day for Screen 9's 7-day bar chart.
- `getCategorySpendTotals(startEpoch: Long, endEpoch: Long): Flow<List<CategoryTotalRow>>` — `SUM(amount_paise)` grouped by `category_id` for confirmed spends only.
- `getDueReflections(nowEpoch: Long): List<ExpenseIntentEntity>` — `WHERE state = 'CONFIRMED_SUCCESS' AND future_me_note IS NOT NULL AND TRIM(future_me_note) != '' AND reflection_verdict IS NULL AND reflection_due_at <= :nowEpoch`.

---

### 5.5 Android 11+ Package Visibility & UPI App Discovery

On Android 11 (API 30) and above, `PackageManager.queryIntentActivities()` returns an empty list unless package visibility is explicitly declared in `AndroidManifest.xml` ([Android Developers: Package Visibility](https://developer.android.com/training/package-visibility/declaring)). **Do not request `QUERY_ALL_PACKAGES`**, as Google Play restricts it to launchers, antivirus, and device-management apps ([PTKD](https://ptkd.com/journal/android-package-visibility-query-all-packages)).

```xml
<!-- AndroidManifest.xml -->
<queries>
    <!-- Discovers all installed apps capable of handling upi://pay -->
    <intent>
        <action android:name="android.intent.action.VIEW" />
        <data android:scheme="upi" android:host="pay" />
    </intent>
    <!-- Explicit fallback visibility for major Indian UPI PSPs in Mode A -->
    <package android:name="com.google.android.apps.nbu.paisa.user" /> <!-- Google Pay -->
    <package android:name="com.phonepe.app" />                        <!-- PhonePe -->
    <package android:name="net.one97.paytm" />                        <!-- Paytm -->
    <package android:name="in.org.npci.upiapp" />                     <!-- BHIM -->
    <package android:name="in.amazon.mShop.android.shopping" />       <!-- Amazon Pay -->
    <package android:name="com.dreamplug.androidapp" />               <!-- CRED -->
    <package android:name="com.whatsapp" />                           <!-- WhatsApp Pay -->
    <package android:name="com.mobikwik_new" />                       <!-- MobiKwik -->
    <package android:name="com.freecharge.android" />                 <!-- Freecharge -->
    <package android:name="com.naviapp" />                            <!-- Navi -->
    <package android:name="indwin.c3.shareapp" />                     <!-- Slice -->
</queries>
```

---

### 5.6 QR Payload Parser & `upi://pay` URI Sanitizer

When scanning a merchant or personal UPI QR code on **Screen 5 (UPI QR Scanner)**:

```kotlin
data class ParsedUpiQr(
    val payeeVpa: String,          // 'pa' (required, validated via VPA regex)
    val payeeName: String?,        // 'pn'
    val amountPaise: Long?,        // 'am' (optional in static QRs, present in dynamic QRs)
    val merchantCode: String?,     // 'mc' (4-digit MCC if P2M)
    val txnNote: String?,          // 'tn'
    val isLikelyMerchant: Boolean  // true if 'mc' is present & != "0000"
)
```

**Parsing & Validation Rules:**
1. Reject any scanned string whose scheme is not `upi` (case-insensitive) or host is not `pay`.
2. Validate `pa` against `^[a-zA-Z0-9.\-_]{2,256}@[a-zA-Z0-9.\-]{2,64}$` (supports numeric PSP handles/sub-handles in addition to standard alphabetic handles).
3. Parse `am` strictly using `BigDecimal` (stripping whitespace/commas if any) → multiply by `100` → `longValueExact()`. Treat `am <= 0` as `null` (editable static QR) and cap at `100_000_00L` (₹1,00,000 standard NPCI per-transaction ceiling per [MobiKwik / NPCI Guidelines](https://www.mobikwik.com/blog/upi-payment-declined/)).
4. **Never mutate or re-sign** a merchant's cryptographic `sign` parameter; if launching Mode B from a static QR without an amount, only append `am` and `tn` when `sign` is absent, otherwise fall back to Mode A because modifying a signed URI invalidates its signature.

---

### 5.7 Payment Callback & Lifecycle Reconciliation Engine

Because `ActivityResultContracts.StartActivityForResult` does not fire reliably across all UPI apps—especially Google Pay ([Stack Overflow](https://stackoverflow.com/questions/62114663/google-pay-intent-chooser-not-called-onactivityresult-but-phone-pay-and-paytm-i))—Blupie treats callbacks as a **best-effort prefill**, never as the sole trigger:

1. **Before Launch (Screen 6):**
   - Persist `ExpenseIntent` with `state = HANDOFF_LAUNCHED` and insert a `HandoffAttemptEntity` row.
   - Write `active_handoff_id = expense.id` to `DataStore`.
   - Enqueue a 15-minute delayed `AbandonedHandoffWorker` (`ExistingWorkPolicy.REPLACE`, unique name `"handoff_${expense.id}"`).
2. **If `ActivityResult` Fires (Mode B1 / B2):**
   - Inspect **both** `data?.getStringExtra("response")` (`txnId=...&responseCode=00&Status=SUCCESS&txnRef=...`) **and** top-level `Intent` extras (`Status`, `txnRef`, `ApprovalRefNo`, `responseCode`), since Phase 0 testing proved several PSPs (e.g., `super.money`) emit `Status` as a top-level extra without a `response` string. Parse `Status` case-insensitively and update `HandoffAttemptEntity`.
   - Pre-highlight the matching button on **Screen 7**, while **always requiring 1-tap user confirmation** before writing `CONFIRMED_SUCCESS`. (Phase 0 also showed some apps return `rc=0` even when reaching PIN/payment, so `NO_CALLBACK` never auto-marks failure.)
3. **On `ON_RESUME` (Both Mode A & Mode B, including Post-Process-Death):**
   - Read `active_handoff_id` from `DataStore`.
   - If non-null, automatically open **Screen 7 (Payment Confirmation)** displaying the saved `reason`, `future_me_note`, and editable `amount_paise`, and clear `active_handoff_id` from auto-redirecting once Screen 7 is presented (keeping the DB state as `HANDOFF_LAUNCHED` until the user explicitly chooses `Succeeded`, `Still Pending`, `Failed`, or `Paused & Skipped`—so navigating back doesn't trap the user in a modal loop, while the unresolved item remains surfaced on Home and in `History` → `Pending`).
   - Once resolved, cancel `"handoff_${expense.id}"` in WorkManager.

---

### 5.8 Implemented Route & Screen Map (`BlupieRoutes.kt`)

Every destination in the current app maps to a UDF contract (`StateFlow<UiState>`, `Event`, `Effect`):

| # | Screen | Route (`BlupieRoutes`) | Primary Implementation | Key Responsibilities |
| :--- | :--- | :--- | :--- | :--- |
| **1** | **Onboarding** | `onboarding` | `OnboardingScreen` | First-run intro & quick entry into `intent/new` |
| **2** | **Home Dashboard** | `home` | `HomeScreen`, `HomeViewModel` | Monthly total (`₹`), `Manual` button, recent activity, Ask Blupie & Settings header actions |
| **3** | **Pay Hub** | `pay` | `PayScreen`, `QrScannerScreen` | Fast QR scan / UPI payment initiation |
| **4** | **Pay Apps** | `pay/apps?retryId={retryId}` | `PayAppsScreen`, `PayAppsViewModel` | Installed UPI app picker & retry handoff |
| **5** | **New Intent Capture** | `intent/new?manual={manual}&scanAfter={scanAfter}` | `IntentCaptureScreen`, `IntentCaptureViewModel` | Reason, category, Future Me note, reflection delay |
| **6** | **Amount & Payee** | `intent/{expenseId}/amount?manual={manual}` | `AmountPayeeScreen`, `AmountPayeeViewModel` | Amount keypad, VPA/payee, QR scan, manual save, `Pause & Skip` |
| **7** | **UPI App Handoff** | `intent/{expenseId}/handoff` | `HandoffScreen`, `HandoffViewModel` | Installed UPI app launch (Mode A/B), copy payee/amount |
| **8** | **Payment Confirmation** | `intent/{expenseId}/confirm` | `ReconcileScreen`, `ReconcileViewModel` | Confirm `Succeeded`, `Pending`, `Failed`, or `Paused & Skipped` |
| **9** | **Insights & History** | `insights` | `InsightsScreen`, `InsightsViewModel` | Daily spend pace bars, month switcher, Ask Blupie banner, search & filter ledger |
| **10** | **Ask Blupie (AI Chat)** | `ai/chat` | `AiChatScreen`, `AiChatViewModel` | Offline LiteRT-LM chat with `GroundedFinancialContextBuilder` & `LedgerQueryAnalyzer` |
| **11** | **Settings & Vault** | `settings` | `SettingsScreen`, `LedgerVaultViewModel` | On-device AI model import/remove, Biometric App Lock, Auto-track UPI notifications, CSV export, Open Source Licenses |

> **Note:** `BlupieDatabase` is at **version 3** with 5 Room entities (`CategoryEntity`, `ExpenseIntentEntity`, `HandoffAttemptEntity`, `AiChatSessionEntity`, `AiChatMessageEntity`), and `ReflectionScreen` / `ReflectionViewModel` handles Future Me reflection reviews.

---

### 5.9 On-Device AI & UPI Notification Auto-Track (Implemented)

- **Ask Blupie (`LiteRtAiRuntimeManager`):**
  - Runs `gemma3-270m-it-q8.litertlm` strictly on `Backend.CPU(...)` off the main thread (`aiDispatcher`), with `maxNumTokens = 768` KV cache and fresh per-turn `Conversation` to prevent context rot.
  - Auto-loads on demand when the user sends a prompt and unloads after **2.5 minutes (150s)** of inactivity, **15s** in background, or on `onTrimMemory`.
  - Grounded per turn by `GroundedFinancialContextBuilder`, `LedgerQueryAnalyzer`, and `ContextCompactor`.
  - Custom LoRA SFT + `.litertlm` export pipeline lives in `training/` (`generate_blupie_dataset.py`, `finetune_gemma3_blupie.py`, `export_litertlm.py`).
- **Auto-Track UPI Notifications (`BlupieNotificationListenerService`):**
  - Optional on-device `NotificationListenerService` (`PaymentNotificationParser` + `PaymentNotificationProcessor`) that captures incoming UPI app payment notifications locally without SMS or Accessibility permissions.

---

### 5.10 Background Jobs (WorkManager)

| Worker | Trigger | Action | Notification Channel |
| :--- | :--- | :--- | :--- |
| **`AbandonedHandoffWorker`** | Enqueued on UPI launch with 15-minute `initialDelay`. | Checks if `expense_intents.state == HANDOFF_LAUNCHED`. If unresolved, posts a local notification: *"Did your payment for [reason] go through?"* deep-linking directly to Screen 7. | `handoff_reconciliation` (Default importance, opt-in `POST_NOTIFICATIONS` on Android 13+). |
| **`FutureMeReflectionWorker`** | Periodic daily worker (`PeriodicWorkRequest`, 24h interval with initial delay targeting ~20:00 local time, battery-not-low constraint). | Queries `getDueReflections(now)`. If >= 1 due, posts a grouped notification surfacing the user's past `future_me_note` and deep-linking to Screen 8. | `future_me_reflections` (Low/Default importance). |

---

### 5.11 Security, Privacy & Data Ownership
- **Zero Sensitive Permissions:** No `READ_SMS`, no `BIND_ACCESSIBILITY_SERVICE`, no `QUERY_ALL_PACKAGES`, and no `INTERNET` permission required in v1.0 (verifiable in Play Store Data Safety as "No data collected or shared with third parties").
- **App Lock (`Vault` Screen 10):** Optional `BiometricPrompt` gate (AndroidX Biometric) for PIN/fingerprint protection over personal spending notes.
- **Data Portability:** Built-in local CSV/JSON export using Android's Storage Access Framework (`ACTION_CREATE_DOCUMENT`) so users own 100% of their ledger and Future Me dataset without storage permissions.

---

## 6. Revised Engineering Roadmap

| Phase | Milestone | Concrete Technical Deliverables | Exit Criteria |
| :--- | :--- | :--- | :--- |
| **Phase 0** | **UPI Reality Spike (DONE)** | Verified on **Xiaomi M2103K19PI (Android 13, API 33)** via `spike-upi/` (`com.blupie.upispike`). Mode B2 (System Chooser) & Mode B1 (Targeted: `super.money`, `slice`, `Amazon Pay`) succeeded; Mode A had friction (`User Cancelled`). Discovered top-level `Status` extra quirk & VPA-entry friction (solved by QR Scan + Recent Payees). | **Exited:** Mode B2 selected as primary default; Mode B1 for pinned app; Mode A as signed/blocked fallback. |
| **Phase 1** | **Core Domain, Room DB & State Machine** | Gradle setup (`com.blupie.app`, Kotlin, Compose, Hilt, Room, DataStore), all 3 Room tables + DAOs + exported schema, `MoneyPaise`, `ExpenseStateMachine`, unit tests. | 100% unit test coverage on state transitions, `MoneyPaise`, and Room DAO CRUD + migration tests. |
| **Phase 2** | **Blupie Design System & Asset Primitives** | `BlupieTheme` (Playfair Display + Plus Jakarta Sans), `BlupieGlassCard`, procedural `RangoliCanvasLayer`, AGSL/fallback grain overlay, 3D silver `₹` coin composable. | Smooth 60/120fps rendering on mid-range Android hardware; zero third-party copyrighted textures. |
| **Phase 3** | **UPI Discovery, QR Scanner & Handoff Engine** | `<queries>` manifest config, `UpiAppDiscovery`, `UpiUriParser`, CameraX + ML Kit Rangoli scanner (Screen 5), Mode A + Mode B launchers (Screen 6). | Launches installed UPI apps on Android 11–15; survives `adb shell am kill` process-death test without losing draft state. |
| **Phase 4** | **Reconciliation, Reflections & WorkManager** | `ON_RESUME` recovery flow (Screen 7), callback parser, `AbandonedHandoffWorker`, `FutureMeReflectionWorker`, Reflection deck (Screen 8). | Unresolved handoffs prompt reliably on return or after 15-min timeout; Future Me reflections fire on schedule. |
| **Phase 5** | **Insights, Vault Export & Release Hardening** | Weekly bar chart & paused-spend savings (Screen 9), Ledger filters + CSV export + Biometric App Lock (Screen 10), Play Store Data Safety audit. | Zero crashes across physical-device PSP matrix; signed release AAB ready. |

---

## 7. Verification & Testing Matrix

| Test Layer | Tooling | Critical Scenarios to Verify |
| :--- | :--- | :--- |
| **Unit Tests** | JUnit 5 + Turbine + Truth | `MoneyPaise` rounding/formatting; VPA regex edge cases; `UpiUriParser` malformed QRs & signed-QR preservation; `ExpenseStateMachine` illegal transition rejection & `PAUSED_SKIPPED` savings math. |
| **Database Tests** | Room In-Memory DB + `MigrationTestHelper` | Foreign key cascades on `handoff_attempts`; `CONFIRMED_SUCCESS`-only filtering in spend aggregations; schema migration integrity. |
| **Process-Death Tests** | Physical device + `adb shell am kill com.blupie.app` | Start draft → launch GPay → kill Blupie process via `adb` → return to Blupie → verify Screen 7 restores exact `reason`, `future_me_note`, and `amount_paise`. |
| **PSP & Render Matrix** | Physical device (GPay, PhonePe, Paytm, BHIM) | Verify Mode A launch, Mode B P2M vs. P2P behavior, back-button cancellation handling, OEM battery-saver behavior for WorkManager, and glassmorphism frame pacing on API 28–35. |
