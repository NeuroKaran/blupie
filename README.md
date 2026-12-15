<div align="center">

# Blupie

### *Pause before you pay.*
**An intent-first, offline-first mindful UPI expense tracker & private on-device AI ledger for Android.**

[![Kotlin](https://img.shields.io/badge/Kotlin-2.x-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Android](https://img.shields.io/badge/Android-API%2026%E2%80%9335-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com)
[![On-Device AI](https://img.shields.io/badge/On--Device%20AI-LiteRT--LM%20%C2%B7%20Gemma%203-0EA5E9?style=for-the-badge)](https://ai.google.dev/edge)
[![Privacy](https://img.shields.io/badge/Privacy-100%25%20Local%20%C2%B7%20Zero%20Cloud-1E293B?style=for-the-badge)](#privacy--vault)

<p>
  <a href="#screenshots">Screenshots</a> •
  <a href="#why-blupie">Why Blupie</a> •
  <a href="#architecture">Architecture</a> •
  <a href="#tech-stack">Tech Stack</a> •
  <a href="#getting-started">Getting Started</a> •
  <a href="#fine-tuning-your-own-model">Fine-Tuning</a>
</p>

</div>

---

## Screenshots

<table>
  <tr>
    <td align="center"><strong>Home</strong></td>
    <td align="center"><strong>Insights</strong></td>
    <td align="center"><strong>Ask Blupie (Offline AI)</strong></td>
    <td align="center"><strong>Settings</strong></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/home.jpg" width="210" alt="Blupie Home Screen" /></td>
    <td align="center"><img src="docs/screenshots/insights.jpg" width="210" alt="Blupie Insights Screen" /></td>
    <td align="center"><img src="docs/screenshots/ask-blupie.jpg" width="210" alt="Ask Blupie On-Device AI" /></td>
    <td align="center"><img src="docs/screenshots/settings.jpg" width="210" alt="Blupie Settings Screen" /></td>
  </tr>
  <tr>
    <td align="center"><sub>Monthly spend, manual & UPI logging, recent activity</sub></td>
    <td align="center"><sub>Daily spend pace, search & filter by reason/UPI ID</sub></td>
    <td align="center"><sub>Private CPU assistant with fresh ledger grounding</sub></td>
    <td align="center"><sub>Model manager, App Lock & UPI notification listener</sub></td>
  </tr>
</table>

---

## Why Blupie?

Most expense trackers either **scrape your SMS/bank feeds** to log money after it's already gone, or **upload your financial life to the cloud**.

**Blupie flips the model:**
- **Intent-First Spending:** Capture *why* you're paying and an optional note to your future self before launching a UPI app—or pause & skip impulse spends and watch your savings grow.
- **Zero Cloud. Zero SMS Permissions.** Every rupee, note, and category stays in an encrypted-ready local SQLite database on your phone.
- **Anti-Rot On-Device AI:** Ask natural questions about your spending (*"Where did most of my money go this month?"*, *"How much did I save by pausing?"*) powered by **Gemma 3 (270M)** running 100% locally via **LiteRT-LM**—no internet required.
- **Crafted Visual Identity:** Cerulean atmospheric gradients, frosted glassmorphism, procedural Indian **Rangoli / Kolam** `Canvas` linework, and a 3D brushed-silver `₹` coin.

---

## Key Features

| Feature | What it does |
| :--- | :--- |
| **Mindful UPI & Manual Logging** | Scan UPI QRs (CameraX + ML Kit), hand off to installed UPI apps, or log manual spends with intent notes and categories. |
| **Auto-Track UPI Notifications** | Optional on-device `NotificationListenerService` parses incoming UPI payment notifications locally—no SMS or accessibility permissions. |
| **Ask Blupie (On-Device CPU AI)** | Runs `gemma3-270m-it-q8.litertlm` via LiteRT-LM on CPU (`maxNumTokens = 768`). Auto-loads when you send a message and auto-unloads after **2.5 min** idle (or **15s** in background). |
| **Fresh Ledger Grounding** | `GroundedFinancialContextBuilder` & `LedgerQueryAnalyzer` inject live, deterministic ledger facts into every prompt to prevent hallucinated numbers. |
| **Insights & Searchable History** | Daily spend pace bar chart, month-over-month navigation, paused impulse savings, and instant search by reason, note, or UPI ID. |
| **Privacy & Vault** | Biometric / Device PIN **App Lock**, local **CSV Vault export**, and zero analytics or backend servers. |

---

## Architecture

Blupie follows **Offline-First Clean Architecture** with **Unidirectional Data Flow (UDF)**:

```mermaid
flowchart LR
    A["UPI Notification / QR / Manual"] --> B["Expense State Machine"]
    B --> C[("Room SQLite + DataStore")]
    C --> D["GroundedFinancialContextBuilder & LedgerQueryAnalyzer"]
    D --> E["LiteRT-LM (Gemma 3 270M · CPU)"]
    E --> F["Ask Blupie UI"]
    C --> G["Home & Insights UI"]
```

<details>
<summary><strong>Explore Project Structure</strong></summary>

```text
blupie/
├── app/
│   ├── schemas/                  # Room database schema exports
│   └── src/
│       ├── main/java/com/blupie/app/
│       │   ├── core/             # AI grounding, models, money formatting (paise), UPI validation
│       │   ├── data/             # Room DB, DAOs, repositories, Hilt DI, DataStore
│       │   ├── domain/           # Expense state machine & repository contracts
│       │   ├── platform/         # LiteRT-LM runtime, UPI notifications, CSV & QR export
│       │   └── ui/               # Compose screens, ViewModels, Rangoli & glass design system
│       └── test/                 # JUnit 5 unit tests (grounding, state machine, ViewModels)
├── docs/screenshots/             # App screenshots
├── training/                     # Gemma 3 LoRA fine-tuning & .litertlm export pipeline
├── prd.md                        # Product requirements & low-level design spec
└── build.gradle.kts
```

</details>

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Language** | Kotlin (JVM 17) + Coroutines & Flow |
| **UI & Design** | Jetpack Compose, Material 3, Navigation Compose, Procedural `Canvas` Rangoli |
| **Local Persistence** | Room v3 (SQLite, 5 entities) + Jetpack DataStore (Preferences) |
| **DI & Background** | Hilt + WorkManager |
| **QR & Camera** | CameraX + ML Kit Barcode Scanning + ZXing |
| **Security** | AndroidX Biometric (Fingerprint / Device PIN) |
| **On-Device AI** | LiteRT-LM (`litertlm-android`) + Gemma 3 (`270M`) |
| **SDK Targets** | `minSdk 26` (Android 8.0) · `targetSdk 35` · `compileSdk 35` |

---

## Getting Started

### 1. Build & Run

```bash
git clone https://github.com/NeuroKaran/blupie.git
cd blupie

# Build debug APK
./gradlew assembleDebug

# Run unit tests
./gradlew testDebugUnitTest
```

Or open the project in **Android Studio** and run directly on a physical device or emulator (API 26+).

### 2. Enable *Ask Blupie* (On-Device AI)

1. Download or export a compatible `.litertlm` model (e.g., `gemma3-270m-it-q8.litertlm` or a fine-tuned model from [`training/`](training/README.md)).
2. Copy the `.litertlm` file to your phone's `Downloads` folder.
3. Open **Ask Blupie** or **Settings → On-device AI** and select the model file.

---

## Fine-Tuning Your Own Model

Want to customize Blupie's on-device assistant? The [`training/`](training/README.md) directory includes the full pipeline to generate a synthetic ledger dataset, run LoRA SFT on `google/gemma-3-270m-it` (or `1B`), and export to `.litertlm` via `ai-edge-torch`.
