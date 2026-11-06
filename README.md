# VisitWise

*Working name. Final name to be decided by Nov 13, 2026.*

VisitWise is an Android app that helps patients understand and act on their doctor's visits.

- **Before the visit:** prepare a list of questions.
- **During the visit:** transcribe the conversation live, with the doctor's permission.
- **After the visit:** read an AI plain-language summary, check new medications against Health Canada's Drug Product Database, and track doses, symptoms and vitals until the next visit.

The AI explains and organizes; it never diagnoses.

> Course project for **INFO 3245 – Mobile Programming**, Kwantlen Polytechnic University, Fall 2026.

## Features

| Tier | Features | Status |
| --- | --- | --- |
| Must | 7 screens with a shared theme; visits with typed notes and follow-ups; medications with dose schedule and refill date; dose logging and adherence; health log with averages and out-of-range flags; next-visit question list; profile and settings; Room database | Done |
| Should | Live transcription with a Doctor / Patient toggle and paste-transcript fallback; Gemini visit summary; Health Canada drug lookup with duplicate-ingredient and allergy warnings; MedlinePlus explanations; privacy scrub; trend charts; dose reminders; app lock (fingerprint, face or phone PIN); unit tests | Planned |
| Could | AI-suggested questions; one-page PDF summary for the doctor; dark theme | Planned if time allows |

## Screens

Home · Record Visit · Visit Summary · Medications · Health Log · Prepare Next Visit · Settings

## Tech stack

- Kotlin, XML layouts with View Binding, Material 3
- Architecture: Activity → ViewModel → Repository → Room / online services
- Room, DataStore Preferences, Retrofit + kotlinx.serialization, Kotlin coroutines and Flow, WorkManager, MPAndroidChart
- Manual dependency injection through `AppContainer` in `VisitWiseApp`
- Minimum SDK 26 (Android 8.0)

## Project structure

```
app/src/main/java/ca/kpu/visitwise/
├── home/          Home screen and greeting logic
├── visits/        Record Visit, Visit Summary
├── medications/   Medications
├── tracking/      Health Log, Prepare Next Visit
├── settings/      Settings
├── data/          Room tables and DAOs (local/), repositories (repository/)
├── demo/          Fictional demo patient, loaded from Settings in debug builds
├── core/          Shared helpers (toolbar, edge-to-edge insets)
├── AppContainer.kt
└── VisitWiseApp.kt
```

## Getting started

1. **Clone** the repo in Android Studio: **File → New → Project from Version Control**, then paste the repo URL.
2. **Create an emulator:** a Pixel device with a **Google Play** system image. Live transcription needs Google's speech service, which Play images include.
3. **Allow the microphone:** on macOS, **System Settings → Privacy & Security → Microphone** → allow Android Studio / the emulator.
4. **Every time the emulator starts:** open **Extended Controls (…) → Microphone** and turn on **Enable Host Microphone Access**. It turns off on every restart; without it, transcription hears nothing.
5. **Add your Gemini API key** (free from Google AI Studio) to `local.properties` in the project root:
   ```
   GEMINI_API_KEY=your_key_here
   ```
   `local.properties` is ignored by Git. Never commit a key or paste it anywhere else.
6. **Sync Gradle** and **Run** the `app` configuration.

## Team workflow

- `main` always builds and runs. Never commit to it directly.
- Create a branch for each feature (for example `medications`), commit in small steps under your own name, push, and open a pull request.
- A teammate reviews every pull request before it is merged.
- Pull before you start; push when you stop.

## Team

| Role | Owner | Screens |
| --- | --- | --- |
| A: Visits and AI | TBD | Record Visit, Visit Summary |
| B: Medications | TBD | Medications, Home |
| C: Data and tracking | TBD | Health Log, Prepare Next Visit, Settings |

Team: Navraj Singh, Naman, Aman.

## Data sources

- [Health Canada Drug Product Database](https://www.canada.ca/en/health-canada/services/drugs-health-products/drug-products/drug-product-database.html): API and data extract, used under Health Canada's terms and conditions.
- [MedlinePlus](https://medlineplus.gov/) (U.S. National Library of Medicine): plain-language health topic explanations.
- [Gemini API](https://ai.google.dev/) (Google): visit summaries.

## Disclaimer

VisitWise is a student project. It is not a medical device and does not give medical advice. All testing uses fictional conversations; no real patient data is used. On Gemini's free tier, Google may use submitted text to improve its models, so a real release would need a paid tier or an on-device model.
