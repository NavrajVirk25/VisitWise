# VisitWise

VisitWise is an Android app that helps patients understand and act on their doctor's visits.

- **Before the visit:** prepare a list of questions.
- **During the visit:** transcribe the conversation live, with the doctor's permission.
- **After the visit:** read an AI plain-language summary, check new medications against Health Canada's Drug Product Database, and track doses, symptoms and vitals until the next visit.

The AI explains and organizes; it never diagnoses.

> Course project for **INFO 3245 – Mobile Programming**, Kwantlen Polytechnic University, Fall 2026.

**Version 1.0** (`versionCode 1`) · Android 8.0 (API 26) and newer · targets Android 17 (API 37)

## Features

- **Visits:** record a visit with one-tap live transcription (the AI works out who is speaking), or type or paste notes; add follow-ups; see past and planned visits.
- **AI visit summary:** a plain-language summary in a fixed format, checked and editable before it is saved. Names, contact details and ID numbers are removed from the transcript before the AI sees it.
- **Medications:** search Health Canada's drug list (bundled on the phone, with the online database for anything missing), with warnings for duplicate ingredients and allergies; dose schedule, refill date, dose logging and adherence.
- **Dose reminders:** a notification at each dose time, skipped for doses already taken. Off until turned on in Settings.
- **Health log:** blood pressure, heart rate, blood glucose, weight, temperature and symptoms, with averages, out-of-range flags and 30-day trend charts.
- **Prepare next visit:** a question list for the next appointment.
- **Health information:** plain-language explanations of medicines and medical words from MedlinePlus.
- **Find care nearby:** hospitals, clinics and doctors' offices in Surrey, BC on a map, nearest first, with directions and call buttons.
- **App lock:** fingerprint, face or phone PIN when the app opens or after 5 minutes away; hidden in recent apps. Off until turned on in Settings.
- **No account:** all data stays on the phone. **Profile → Remove data** deletes everything.

Not included yet: AI-suggested questions, a one-page PDF summary for the doctor, and a dark theme.

## Screens

A bottom bar links the five main tabs: **Home · Meds · AI · Visits · Profile**. Settings opens from the gear icon on Profile.

Other screens open from them: Record Visit · Visit details · Add medication · About this medicine · Health Log · Prepare Next Visit · Find care nearby (from the Care nearby tile on Home).

## Requirements

**To use the app:** a phone or emulator with Android 8.0 or newer. Live transcription with the phone's own recognizer needs Google's speech service (included on Play Store devices and Google Play emulator images).

**To build it:** Android Studio (its bundled JDK is enough), the Android SDK for API 37, and Git.

**For AI summaries and Whisper transcription:** a computer running [Ollama](https://ollama.com) and, optionally, [whisper.cpp](https://github.com/ggml-org/whisper.cpp). See [Getting started](#getting-started).

## Getting started

1. **Clone** the repo in Android Studio: **File → New → Project from Version Control**, then paste the repo URL.
2. **Create an emulator:** a Pixel device with a **Google Play** system image.
3. **Allow the microphone:** on macOS, **System Settings → Privacy & Security → Microphone** → allow Android Studio / the emulator.
4. **Every time the emulator starts:** open **Extended Controls (…) → Microphone** and turn on **Enable Host Microphone Access**. It turns off on every restart; without it, transcription hears nothing.
5. **Set up the local AI** (visit summaries). VisitWise uses Ollama, which runs the AI on your own computer, so transcripts never go to an online AI service. On a Mac with Homebrew:
   ```
   brew install ollama
   brew services start ollama      # runs it in the background, also after a restart
   ollama pull qwen2.5:7b          # the model, about 4.7 GB
   ```
   The emulator reaches Ollama at `10.0.2.2`, which is the default, so nothing else is needed. On Android 17 the app asks once for permission to connect to devices on your network; allow it.
6. **Set up Whisper** (optional; much more accurate than the phone's own recognizer, especially on the emulator). Install it once:
   ```
   brew install whisper.cpp
   mkdir -p "$HOME/Library/Application Support/whisper.cpp"
   curl -L -o "$HOME/Library/Application Support/whisper.cpp/ggml-large-v3-turbo-q5_0.bin" \
     https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-large-v3-turbo-q5_0.bin
   ```
   Then run `tools/start_whisper_server.sh` and leave it running while you record. Without it, Record Visit falls back to the phone's recognizer.
7. **Sync Gradle** and **Run** the `app` configuration. In debug builds, **Profile → gear → Load demo data** gives a fictional patient with a visit transcript to summarize.

## Configuration

Settings are read from `local.properties` in the project root, which is ignored by Git. All are optional; the defaults suit the emulator.

| Key | Default | Use |
| --- | --- | --- |
| `ollama.url` | `http://10.0.2.2:11434/` | Where the app finds Ollama |
| `ollama.model` | `qwen2.5:7b` | The model that writes summaries (`llama3.2:3b` for a computer with 8 GB of memory) |
| `whisper.url` | `http://10.0.2.2:8178/` | Where the app finds the whisper.cpp server |

**Real phone over USB:** run `adb reverse tcp:11434 tcp:11434` and `adb reverse tcp:8178 tcp:8178` after connecting, and set `ollama.url=http://127.0.0.1:11434/` and `whisper.url=http://127.0.0.1:8178/`.

Plain HTTP is only allowed to `10.0.2.2`, `localhost` and `127.0.0.1` (`res/xml/network_security_config.xml`). A server anywhere else must use HTTPS.

## Building a release

1. **Raise the version** in `app/build.gradle.kts`: `versionCode` by 1 for every upload, and `versionName` as users should see it.
2. **Run the checks:** `./gradlew assembleDebug testDebugUnitTest lintDebug` (the same as CI), and the instrumented tests on an emulator.
3. **Build and sign:** in Android Studio, **Build → Generate Signed App Bundle or APK**. Choose **Android App Bundle** for Google Play or **APK** to install directly, and sign with the team's upload key. Keep the keystore and its passwords out of Git.
   - `./gradlew assembleRelease` / `bundleRelease` build the same thing unsigned, in `app/build/outputs/`.
   - Release builds are shrunk and optimized with R8, and leave out the demo data button.
4. **Test the signed build on a real phone** before publishing: open each tab, add a medication, look one up, open Find care nearby, and turn on reminders and the app lock. R8 problems only show up in release builds.
5. **Tag the release** in Git, for example `git tag v1.0 && git push origin v1.0`.

**Before a public release:** visit summaries and Whisper transcription rely on servers on the developer's computer, which patients will not have. On a patient's phone, recording, typing and everything else works, but summaries do not until the AI runs on the phone or on a secure (HTTPS) server.

## Permissions and privacy

| Permission | Why | When it is asked |
| --- | --- | --- |
| Microphone | Live transcription | On Record Visit, after the patient confirms the doctor agreed |
| Location (approximate or precise) | Sort medical centres by distance | When Find care nearby opens |
| Notifications | Dose reminders | When reminders are turned on |
| Local network (Android 17) | Reach Ollama / Whisper on the computer | When a summary or Whisper is first used |
| Internet, network state | Health Canada and MedlinePlus lookups, map tiles | Not asked (normal permissions) |

- Health data stays on the phone and is excluded from cloud backup (`res/xml/backup_rules.xml`, `data_extraction_rules.xml`). It can still move to a new phone through a direct device-to-device transfer.
- The location is never sent: the medical centres are bundled with the app and sorted on the phone.
- Online lookups only send the search word or medicine name.
- Transcripts only go to the configured Ollama and Whisper servers, after names and contact details are removed.

## Tests

- **653 unit tests** (`./gradlew testDebugUnitTest`): pure logic and ViewModels with fake repositories.
- **58 instrumented tests** (`./gradlew connectedDebugAndroidTest`, on an emulator): Room DAOs, repositories and migrations on in-memory databases, the bundled drug database, and screen checks.

CI (`.github/workflows/ci.yml`) builds, runs the unit tests and runs Android Lint on every pull request and every push to `main`.

## Tech stack

- Kotlin, XML layouts with View Binding, Material 3
- Architecture: Activity → ViewModel → Repository → Room / online services, with manual dependency injection through `AppContainer`
- Room (the patient's data, plus a separate read-only drug database in `assets/`), DataStore Preferences
- Retrofit + kotlinx-serialization-json, Kotlin coroutines and Flow
- MapLibre Android with OpenFreeMap's map style (no API key)
- WorkManager (dose reminders), androidx.biometric (app lock)
- Trend charts drawn by a custom Canvas view (`tracking/TrendChartView.kt`)

## Project structure

```
app/src/main/java/ca/kpu/visitwise/
├── home/          Home tab and greeting logic
├── visits/        Record Visit (with live transcription), Visits tab, visit details
├── medications/   Meds tab, Add medication
├── tracking/      Health Log, trend charts, Prepare Next Visit
├── ai/            AI tab, visit summary format, prompt and privacy scrub
├── settings/      Settings (opened from Profile)
├── profile/       Profile tab: details, allergies, Remove data
├── healthinfo/    About this medicine / Look up a word (MedlinePlus)
├── nearby/        Find care nearby: map and list of medical centres, phone location
├── reminders/     Dose reminders: next-reminder logic, WorkManager job, notifications
├── lock/          App lock: when to lock, lock screen, fingerprint/face/PIN prompt
├── data/          Room tables and DAOs (local/), bundled drug list (drugs/),
│                  medical centres (places/), Health Canada and MedlinePlus clients
│                  (remote/), repositories (repository/)
├── demo/          Fictional demo patient, loaded from Settings in debug builds
├── core/          Shared helpers (toolbar, bottom bar navigation, edge-to-edge insets)
├── AppContainer.kt
└── VisitWiseApp.kt

tools/             Scripts that rebuild the bundled data and start the Whisper server
```

## Contributing

- `main` always builds and runs. Never commit to it directly.
- Create a branch for each change, commit in small steps under your own name, push, and open a pull request.
- A teammate reviews every pull request before it is merged.
- Never commit `local.properties`, keystores, build folders or screenshots.

## Team

Navraj Singh, Naman Bhandari, Amandeep Sura.

## Data sources and licences

- [Health Canada Drug Product Database](https://www.canada.ca/en/health-canada/services/drugs-health-products/drug-products/drug-product-database.html): API and data extract, used under Health Canada's terms and conditions. The marketed human drugs are bundled as `app/src/main/assets/databases/drugs.db`; the online API is only asked about medicines missing from it. To refresh it, run `python3 tools/build_drug_database.py` and raise the `DrugDatabase` version.
- [MedlinePlus](https://medlineplus.gov/) (U.S. National Library of Medicine): plain-language drug information (MedlinePlus Connect) and health topic explanations.
- [OpenStreetMap](https://www.openstreetmap.org/copyright) (© OpenStreetMap contributors, ODbL): hospitals, clinics and doctors' offices in and around Surrey, downloaded through the [Overpass API](https://overpass-api.de/) and bundled as `app/src/main/assets/nearby/surrey_care.json`. To refresh it, run `python3 tools/build_surrey_care.py`.
- [OpenFreeMap](https://openfreemap.org/) (OpenMapTiles schema, OpenStreetMap data): the map on Find care nearby, drawn by [MapLibre Android](https://maplibre.org/) (BSD licence).
- [whisper.cpp](https://github.com/ggml-org/whisper.cpp) with OpenAI's Whisper large-v3-turbo model (MIT licence): live transcription.
- [Ollama](https://ollama.com) with [Qwen2.5 7B](https://ollama.com/library/qwen2.5) (Alibaba Cloud, Apache 2.0 licence): visit summaries.

## Disclaimer

VisitWise is a student project. It is not a medical device and does not give medical advice. All testing uses fictional conversations; no real patient data is used.
