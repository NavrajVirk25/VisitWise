# VisitWise

VisitWise is an Android app that helps patients understand and act on their doctor's visits.

- **Before the visit:** prepare a list of questions.
- **During the visit:** transcribe the conversation live, with the doctor's permission.
- **After the visit:** read an AI plain-language summary, check new medications against Health Canada's Drug Product Database, and track doses, symptoms and vitals until the next visit.

The AI explains and organizes; it never diagnoses.

> Course project for **INFO 3245 – Mobile Programming**, Kwantlen Polytechnic University, Fall 2026.

## Features

| Tier | Features | Status |
| --- | --- | --- |
| Must | 13 screens with a shared theme; visits with typed notes and follow-ups; medications with dose schedule and refill date; dose logging and adherence; health log with averages and out-of-range flags; next-visit question list; profile and settings; Room database | Done |
| Should | **Done:** one-tap live transcription (the AI works out who is speaking) with a paste-transcript fallback; AI visit summary (structured JSON, checked and editable before saving) from a local model through Ollama; privacy scrub; Health Canada drug lookup (bundled list + online API) with duplicate-ingredient and allergy warnings; MedlinePlus explanations; **Find care nearby** (Surrey's hospitals, clinics and doctors' offices on a map, nearest first, with directions and call buttons); **trend charts** (the last 30 days of each reading on the Health Log, with the usual range shaded); **dose reminders** (a notification at each dose time, switched on in Settings); **app lock** (fingerprint, face or phone PIN, switched on in Settings) | Done |
| Could | AI-suggested questions; one-page PDF summary for the doctor; dark theme | Planned if time allows |

## Screens

A bottom bar links the five main tabs: **Home · Meds · AI · Visits · Profile**. Settings opens from the gear icon on Profile.

Other screens open from them: Record Visit (live transcription or typed notes) · Visit details · Health Log · Prepare Next Visit · Find care nearby (from the Care nearby tile on Home).

VisitWise has no accounts; all data stays on the phone. Instead of logging out, **Profile → Remove data** deletes everything entered on the phone.

## Tech stack

- Kotlin, XML layouts with View Binding, Material 3
- Architecture: Activity → ViewModel → Repository → Room / online services
- MapLibre Android for the map (no API key), with OpenFreeMap's map style
- Room (the patient's data, plus a separate read-only drug database bundled in `assets/`), DataStore Preferences, Retrofit + kotlinx-serialization-json, Kotlin coroutines and Flow
- Trend charts drawn by our own Canvas view (`tracking/TrendChartView.kt`), no chart library
- WorkManager for dose reminders
- androidx.biometric for the app lock
- Manual dependency injection through `AppContainer` in `VisitWiseApp`
- Minimum SDK 26 (Android 8.0)

## Project structure

```
app/src/main/java/ca/kpu/visitwise/
├── home/          Home tab and greeting logic
├── visits/        Record Visit (with live transcription), Visits tab, visit details
├── medications/   Meds tab
├── tracking/      Health Log, Prepare Next Visit
├── ai/            AI tab, visit summary format, prompt and privacy scrub
├── settings/      Settings (opened from Profile)
├── profile/       Profile tab: details, allergies, Remove data
├── healthinfo/    About this medicine / Look up a word (MedlinePlus)
├── nearby/        Find care nearby: map and list of medical centres, phone location
├── reminders/     Dose reminders: next-reminder logic, WorkManager job, notifications
├── lock/          App lock: when to lock, lock screen, fingerprint/face/PIN prompt
├── data/          Room tables and DAOs (local/), bundled drug list (drugs/),
│                  medical centres for the map (places/), Health Canada and MedlinePlus clients
│                  (remote/), repositories (repository/)
├── demo/          Fictional demo patient, loaded from Settings in debug builds
├── core/          Shared helpers (toolbar, bottom bar navigation, edge-to-edge insets)
├── AppContainer.kt
└── VisitWiseApp.kt
```

## Getting started

1. **Clone** the repo in Android Studio: **File → New → Project from Version Control**, then paste the repo URL.
2. **Create an emulator:** a Pixel device with a **Google Play** system image. Live transcription needs Google's speech service, which Play images include.
3. **Allow the microphone:** on macOS, **System Settings → Privacy & Security → Microphone** → allow Android Studio / the emulator.
4. **Every time the emulator starts:** open **Extended Controls (…) → Microphone** and turn on **Enable Host Microphone Access**. It turns off on every restart; without it, transcription hears nothing.
5. **Set up the local AI** (visit summaries). VisitWise uses [Ollama](https://ollama.com), which runs the AI on your own computer, so transcripts never go to an online AI service. On a Mac with Homebrew:
   ```
   brew install ollama
   brew services start ollama      # runs it in the background, also after a restart
   ollama pull qwen2.5:7b          # the model, about 4.7 GB
   ```
   Ollama only listens on your own computer (127.0.0.1:11434). The emulator reaches it at `10.0.2.2`, which is the default, so nothing else is needed. On Android 17 the app asks once for permission to connect to devices on your network; allow it from the AI tab.
   - **Real phone over USB:** run `adb reverse tcp:11434 tcp:11434` after connecting, and add `ollama.url=http://127.0.0.1:11434/` to `local.properties`.
   - **Computer with 8 GB of memory:** use a smaller model: `ollama pull llama3.2:3b` and add `ollama.model=llama3.2:3b` to `local.properties`.
   - `local.properties` is ignored by Git, so these settings stay on your computer.
6. **Set up Whisper** (live transcription; optional but much more accurate than the phone's own recognizer, especially on the emulator). Install it once:
   ```
   brew install whisper.cpp
   mkdir -p "$HOME/Library/Application Support/whisper.cpp"
   curl -L -o "$HOME/Library/Application Support/whisper.cpp/ggml-large-v3-turbo-q5_0.bin" \
     https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-large-v3-turbo-q5_0.bin
   ```
   Then, whenever you test recording, run `tools/start_whisper_server.sh` and leave it running. Record Visit uses Whisper when it is running and falls back to the phone's recognizer when it is not. For a real phone, run `adb reverse tcp:8178 tcp:8178` and add `whisper.url=http://127.0.0.1:8178/` to `local.properties`.
7. **Sync Gradle** and **Run** the `app` configuration. In debug builds, **Profile → gear → Load demo data** gives a fictional patient with a visit transcript to summarize.

## Tests

- **653 unit tests** (`./gradlew testDebugUnitTest`): pure logic and ViewModels with fake repositories.
- **58 instrumented tests** (in `app/src/androidTest`, run on an emulator): Room DAOs, repositories and migrations on in-memory databases, the bundled drug database, and screen checks.

## Release build

`./gradlew assembleRelease` builds a shrunk and optimized APK (R8) in `app/build/outputs/apk/release/`. It is unsigned: to install it or upload it to Google Play, sign it with the team's upload key (Android Studio: **Build → Generate Signed App Bundle or APK**). Keep the keystore and its passwords out of Git.

Visit summaries and Whisper transcription need Ollama and whisper.cpp on the developer's computer (see Getting started), so a release build on a patient's phone can record and type visits but cannot summarize them.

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

Team: Navraj Singh, Naman Bhandari, Amandeep Sura.

## Data sources

- [Health Canada Drug Product Database](https://www.canada.ca/en/health-canada/services/drugs-health-products/drug-products/drug-product-database.html): API and data extract, used under Health Canada's terms and conditions. The marketed human drugs from the extract are bundled as `app/src/main/assets/databases/drugs.db`; the online API is only asked about medicines missing from it. To refresh the bundled list, run `python3 tools/build_drug_database.py` and raise the `DrugDatabase` version.
- [MedlinePlus](https://medlineplus.gov/) (U.S. National Library of Medicine): plain-language drug information (MedlinePlus Connect) and health topic explanations.
- [OpenStreetMap](https://www.openstreetmap.org/copyright) (© OpenStreetMap contributors, ODbL): hospitals, clinics and doctors' offices in and around Surrey for Find care nearby, downloaded through the [Overpass API](https://overpass-api.de/) and bundled as `app/src/main/assets/nearby/surrey_care.json`. The phone sorts them by distance itself, so the patient's location is never sent. To refresh the list, run `python3 tools/build_surrey_care.py`.
- [OpenFreeMap](https://openfreemap.org/) (OpenMapTiles schema, OpenStreetMap data): the map drawn on Find care nearby, by [MapLibre Android](https://maplibre.org/) (BSD licence). No API key or account.
- [whisper.cpp](https://github.com/ggml-org/whisper.cpp) with OpenAI's Whisper large-v3-turbo model (MIT licence): live transcription, run locally on the developer's computer.
- [Ollama](https://ollama.com) with [Qwen2.5 7B](https://ollama.com/library/qwen2.5) (Alibaba Cloud, Apache 2.0 licence): visit summaries, run locally on the developer's computer.

## Disclaimer

VisitWise is a student project. It is not a medical device and does not give medical advice. All testing uses fictional conversations; no real patient data is used. AI summaries come from a model on the user's own computer, with names, contact details and ID numbers removed from the transcript first; a real release would need the model on the phone itself or a secure server, since patients will not run Ollama.
