# Blupie

**Intent-First Mindful UPI Expense Tracker & Private On-Device AI Ledger for Android**

> *Pause before you pay.* Blupie helps you track UPI and manual expenses locally on your device, reflect on impulse spends, and chat with your financial ledger using a 100% offline, on-device LLM—with zero cloud accounts, zero SMS scraping, and zero data leaving your phone.

---

## Screenshots

| Home | Insights | Ask Blupie (On-Device AI) | Settings |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/home.jpg" width="220" alt="Blupie Home Screen" /> | <img src="docs/screenshots/insights.jpg" width="220" alt="Blupie Insights Screen" /> | <img src="docs/screenshots/ask-blupie.jpg" width="220" alt="Ask Blupie On-Device AI" /> | <img src="docs/screenshots/settings.jpg" width="220" alt="Blupie Settings Screen" /> |

---

## Key Features

- **Intent-First & Manual Logging:** Capture why you are spending before paying via UPI or log expenses manually with category tags and notes.
- **Auto-Track UPI Notifications:** Optional on-device `NotificationListenerService` parses incoming UPI payment notifications locally—no SMS permissions or bank logins required.
- **Ask Blupie (100% Offline On-Device AI):** Powered by **LiteRT-LM** (`gemma3-270m-it-q8.litertlm`) running locally on CPU:
  - Auto-loads on send and unloads after 2.5 minutes of idle time to save memory.
  - **Fresh Ledger Grounding:** Injects live, deterministic ledger summaries (`GroundedFinancialContextBuilder` & `LedgerQueryAnalyzer`) so answers stay grounded in your actual spending data.
- **Insights & Daily Spend Pace:** Visual daily spend pace bars, monthly comparisons, and a searchable history filtered by reason, note, or UPI ID.
- **Privacy-First Vault:** All data stays in local SQLite (Room) with optional **Biometric / Device PIN App Lock** and local **CSV export**.
- **Custom Model Fine-Tuning (`training/`):** Includes dataset generation, LoRA SFT fine-tuning for Gemma 3 (`270M` / `1B`), and `.litertlm` export scripts.

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Language** | Kotlin (JVM 17) + Coroutines & Flow |
| **UI** | Jetpack Compose, Material 3, Navigation Compose |
| **Architecture** | Offline-First, Clean Architecture + Unidirectional Data Flow (UDF) |
| **Local Storage** | Room (SQLite) + Jetpack DataStore (Preferences) |
| **DI & Background** | Hilt + WorkManager |
| **QR & Camera** | CameraX + ML Kit Barcode Scanning + ZXing |
| **Security** | AndroidX Biometric (Fingerprint / Device PIN) |
| **On-Device AI** | LiteRT-LM (`litertlm-android`) + Gemma 3 (`270M`) |
| **SDK Targets** | `minSdk 26` · `targetSdk 35` · `compileSdk 35` |

---

## Project Structure

```text
blupie/
├── app/
│   ├── schemas/                  # Room database schema exports
│   └── src/
│       ├── main/java/com/blupie/app/
│       │   ├── core/             # AI grounding, models, money formatting, UPI validation
│       │   ├── data/             # Room DB, DAOs, repositories, Hilt DI, DataStore
│       │   ├── domain/           # Expense state machine & domain contracts
│       │   ├── platform/         # LiteRT-LM runtime, UPI notifications, CSV & QR export
│       │   └── ui/               # Compose screens, ViewModels, rangoli/glass design system
│       └── test/                 # JUnit 5 unit tests
├── docs/screenshots/             # App screenshots
├── training/                     # Gemma 3 LoRA fine-tuning & .litertlm export pipeline
├── prd.md                        # Product requirements & low-level design spec
└── build.gradle.kts
```

---

## Getting Started

### 1. Build & Run the Android App

```bash
# Clone the repository
git clone https://github.com/NeuroKaran/blupie.git
cd blupie

# Build debug APK
./gradlew assembleDebug

# Run unit tests
./gradlew testDebugUnitTest
```

Or open the project directly in **Android Studio** and run on a physical device or emulator (API 26+).

### 2. Enable On-Device AI (*Ask Blupie*)

1. Download or export a compatible `.litertlm` model (e.g., `gemma3-270m-it-q8.litertlm` or a fine-tuned model from [`training/`](training/README.md)).
2. Copy the `.litertlm` file to your Android device's `Downloads` folder.
3. Open **Ask Blupie** or **Settings → On-device AI** and select the model file.

---

## Fine-Tuning Your Own Model

See [`training/README.md`](training/README.md) for instructions on generating the synthetic ledger dataset, fine-tuning `google/gemma-3-270m-it` with LoRA, and exporting to `.litertlm`.

