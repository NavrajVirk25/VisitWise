VisitWise — Project Report (working draft)
Oct 25, 2026 · @Navraj Singh
Cover page
Item
Detail
App name
VisitWise (working name; final name by Nov 13)
Team
Navraj Singh, Naman, Aman (student IDs to add)
Course
INFO 3245 S50 Mobile Programming, KPU, Professor Xing Liu
Submission
Dec 4, 2026
Overview
VisitWise helps patients understand and act on their doctor's visits. Patients forget much of what doctors tell them; VisitWise captures the visit and turns it into something they can follow. The AI explains and organizes; it never diagnoses.
• Before the visit: a list of questions to ask.
• During the visit: live transcription, with the doctor's permission.
• After the visit: an AI plain-language summary, medication checks against Health Canada's Drug Product Database, and tracking of doses, symptoms and vitals.
Features by tier
Tier
Features
Must (Nov 13)
7 screens with a shared theme; visits with typed notes and follow-ups; medications with dose schedule and refill date; dose logging and adherence; health log with averages and out-of-range flags; next-visit question list; profile and settings; Room database and ViewModels
Should (Nov 28)
Live transcription with Doctor / Patient toggle and paste fallback; Gemini summary (structured JSON); Health Canada lookup with duplicate-ingredient and allergy warnings; MedlinePlus explanations; privacy scrub; trend charts; dose reminders; app lock (fingerprint, face or phone PIN); unit tests
Could
AI-suggested questions; one-page PDF summary; dark theme
Top-level diagram
Screens talk only to their ViewModel; ViewModels talk to one shared repository; the repository talks to Room and the online services (Gemini, Health Canada, MedlinePlus) and provides the offline fallback. The diagram is drawn once the project skeleton exists.
Implementation
VisitWise uses 7 separate Activities: Home, Record Visit, Visit Summary, Medications, Health Log, Prepare Next Visit and Settings. We chose Activities over fragments because they match the project sheet's wording exactly, use what was taught in class (Intents), and keep each screen simple to explain. Each Activity has its own ViewModel; all ViewModels share one repository. Home links to the other screens with cards and Intents. The remaining sections (database tables, repository, online services and fallbacks) are filled in as each feature is built.
Colour theme. Research on colour and mood is still early and depends heavily on context (Elliot, 2015). Green helped stress recovery mainly when paired with nature imagery, not as a colour alone (Michels et al., 2021), and a small rehabilitation-centre study found green walls rated best for depression, anxiety and stress (University of Moratuwa, 2021). We therefore chose a low-saturation teal (between blue and green) on a soft off-white background, and rely on clarity, whitespace and consistency for calm rather than on colour claims. Every text colour meets the WCAG AA contrast minimum of 4.5:1 (WebAIM), and warnings never rely on colour alone: each carries an icon and text.
Role
Colour
Contrast
Primary (teal)
#0F6B66
6.3:1 with white text
Primary container
#D3EEEA, text #00423F
9.3:1
Secondary (slate blue)
#3E6587
6.2:1 with white text
Background / cards
#F6F9F8 / #FFFFFF
n/a
Text / secondary text
#1A2B29 / #4D5E5B
14.8:1 / 6.9:1
Warning
#FFF1D6, text #7A4F00
6.4:1
Error (errors only)
#B3261E
6.5:1
Input outlines
#6F7F7C
4.2:1
App icon ("shared space"). Two overlapping speech bubbles, teal for the doctor and slate blue for the patient; the light-teal overlap is the shared understanding the app creates. It is an adaptive icon (foreground, background and a monochrome layer for themed icons), uses only the theme colours, and contains no text, so it survives a name change. The design-tool SVGs used a mask and a clip path, which Android vector drawables do not support, so they were redrawn as plain paths before import.
Coding standards (Oct 25). The team follows Google's current Android guidance instead of the class-sample style: View Binding instead of findViewById (Android Developers), ViewModels exposing state as StateFlow and collected with repeatOnLifecycle, repositories even for a single data source (architecture recommendations), and edge-to-edge inset handling, which Android 15 enforces for apps targeting SDK 35 (edge-to-edge guide). One deliberate exception: Google recommends a single Activity with the Navigation component, but we use 7 Activities to match the project sheet's wording and keep each screen independent. The rules are written down in a project rules file that the AI coding assistant reads before every task, so every AI-assisted change follows them.
Security and privacy design (Oct 26). VisitWise has no login screen by design. All data stays on the phone and there is no server, so a password would protect nothing the phone does not already protect, and a forgotten password would mean lost health records. Real accounts would need a backend; Google now recommends passkeys through Credential Manager for that (Android Developers Blog), which is out of scope. Instead the app offers an opt-in app lock (Should tier, Week 5, Settings) using BiometricPrompt with fingerprint or face and the phone's own PIN, pattern or password as fallback (Android Developers). The lock asks again when the app reopens or after a few minutes in the background, and hides the screen in the recent-apps preview. The biometric-plus-PIN combination is not supported on Android 10 and below, so those versions need a fallback path. Together with on-device storage and the privacy scrub before text reaches the AI, this is the app's privacy answer.
Database design (draft, Oct 26). The patient's data lives in 6 linked Room tables. Every table has an auto-generated id; dates and times are stored as numbers through Room type converters; every foreign-key column is indexed. Profile and settings (age, height, allergies, app lock) are kept in DataStore, and the Health Canada drug data in a separate read-only bundled database.
Table
One row is
Columns
Links
visits
A visit, past or planned
status (planned / completed), date, reason, doctor name (optional, never sent to the AI), transcript, AI summary (JSON), notes, created at
none
visit_items
A follow-up or a question
visit (optional), type (follow-up / question), text, due date, done, created at
visits; deleted with its visit
medications
A medicine the patient takes
name, DIN (optional), strength, dose amount, dose unit, doses per day, dose times, quantity on hand, start date, active, prescribed at visit (optional)
visits; link cleared if the visit is deleted
medication_ingredients
One active ingredient
medication, base ingredient name (salt removed, upper case), full name as listed, strength
medications; deleted with its medication
dose_logs
One scheduled dose
medication, scheduled time, taken time, status (taken / skipped / missed); one row per medication and time
medications; deleted with its medication
health_entries
One reading or symptom
type (blood pressure, heart rate, weight, blood glucose, temperature, symptom), value, second value (diastolic), text, severity 1 to 10 (symptoms), recorded at
none
Computation
Reads from
Dose schedule, adherence
medications, dose_logs (taken / scheduled)
Refill date
medications (quantity on hand / (dose amount x doses per day))
Duplicate-ingredient warning
medication_ingredients: a base name in more than one active medication
Allergy match
medication_ingredients compared with the profile's allergy list
Averages, trends, out-of-range flags
health_entries
Home: next visit and questions ready
visits (planned, earliest date) and visit_items
Follow-ups and questions share one table because both are checklist items attached to a visit; this keeps the schema at 6 tables. The design is a draft to confirm after the Oct 30 Data Storage lecture.
Code snippets
Planned: refill calculation, duplicate-ingredient check, Gemini JSON parsing, transcription restart loop.
Test screens
One screenshot per screen with a short explanation, retaken in week 6 for the final look.
New concepts learned
Entries are added as each new concept is used. Each says what it is, why we used it, and what tripped us up.
Concept
What it is and why we used it
What tripped us up
Emulator host microphone
The emulator feeds silence unless "Enable Host Microphone Access" is on; it resets when the emulator restarts. Needed for live transcription without a phone.
The setting's label differs from older documentation ("Virtual microphone uses host audio input").
SpeechRecognizer
Android's built-in speech-to-text service. Results arrive through RecognitionListener callbacks: partial results while speaking, a final result after.
One session ends after a 1 to 2 second pause, so a whole visit needs an automatic restart loop. It also worked in airplane mode on our emulator.
Runtime permissions
RECORD_AUDIO must be declared in the manifest and granted by the user while the app runs, using the Activity Result API (registerForActivityResult).
The launcher must be created as a class property, not inside a click listener.
Package visibility
Since Android 11, an app must declare in a <queries> block which other services it needs to see. Without it, isRecognitionAvailable() can report false.
Not covered in class; easy to miss.
Activity lifecycle and rotation
Rotating the screen destroys and recreates the activity, so the recognizer stops and on-screen text is lost.
Must keep the transcript in a ViewModel for the real Record Visit screen.
REST API with Retrofit and Gson
Retrofit turns a Kotlin interface into HTTP calls; Gson maps JSON to data classes. One approach for Gemini, Health Canada and MedlinePlus.
Google's old Gemini Android SDK is deprecated; its replacement (Firebase AI Logic) needs Firebase and App Check, so we call the REST API directly.
Coroutines
Network calls cannot run on the main thread. A suspend function launched in lifecycleScope runs without freezing the screen and is cancelled when the activity is destroyed.
A catch-all handler must rethrow CancellationException; rotation cancels the request.
API key in local.properties and BuildConfig
Gradle reads the key from local.properties (ignored by Git) into a BuildConfig constant, so it never appears in source code or GitHub.
A pasted key with a hidden accented character crashed the app, and the error message printed the key. Never show exception messages to users or paste logs without checking them.
View Binding
Generates a typed class per layout, so views are reached as binding.viewName; wrong IDs fail at compile time instead of crashing. Replaces findViewById.
The project template used findViewById; the coding rules now forbid it.
Material 3 theming
The palette is mapped once to theme roles (colorPrimary, colorSurface...) that every component reads, so all screens stay consistent.
Without colorSurfaceContainer the lifted app bar turned Material's default lavender.
Edge-to-edge and insets
Apps targeting Android 15 draw behind the system bars; the app pads content by the bar insets and uses AppBarLayout with fitsSystemWindows.
Each screen must handle the top and bottom bars or content hides under them.
Kotlin extension functions
Add functions to existing classes (setUpToolbar on AppCompatActivity) without inheritance, removing repeated setup code from 7 screens.
Deciding between a base class and extensions; extensions keep each screen independent.
Android Lint and Compat libraries
Lint flags code that misbehaves on older Android versions; AndroidX Compat classes (ViewCompat, ContextCompat) give one API that works on all of them.
accessibilityHeading in XML is ignored below API 28, so it is set through ViewCompat in code.
Git branches and pull requests
Each feature is built on its own branch and merged into main through a reviewed pull request, keeping main always working.
A new app ID needed a Gradle sync and uninstalling the old app before the emulator could launch it.
TLS certificates and network security config
HTTPS servers prove their identity with a certificate chain ending at a trusted root. Android lets an app add one verified root for one domain in res/xml/network_security_config.xml while every other connection keeps the normal checks.
Health Canada's chain ends at a newer Sectigo root missing from the emulator's trust list; the app reported it as "No internet". The insecure trust-all workaround must never be used.
Defensive JSON parsing
Real APIs do not always match their documentation, so responses are read as a generic JsonElement and converted to a list whether the server sent one object or many.
Health Canada returns a single object when one product matches and a list otherwise; the documentation does not say so.
Relational schema design
The patient's data is split into 6 linked tables with foreign keys, so each computation reads from one clear source; settings live in DataStore and drug reference data in a separate read-only database.
Deciding what deleting a row should do to linked rows (delete them, or just clear the link), and merging follow-ups and questions into one table.
Room with KSP
Entities become tables and DAO interfaces list the queries; KSP generates the SQL code at build time, so a broken query fails the build instead of the app. Flow queries re-emit when data changes, and @Transaction saves a medication and its ingredients together or not at all.
Room pulled in an older coroutines version than the test library, which crashed the tests until both were pinned to the same version.
Repository, ViewModel and StateFlow
Screens observe a single StateFlow from their ViewModel; the ViewModel gets its repository through a factory from AppContainer and never holds a Context. SavedStateHandle keeps a half-filled form even if Android kills the app in the background.
ViewModel tests failed until the ViewModel was created after the test rule swapped in a test dispatcher.
RecyclerView with ListAdapter and DiffUtil
The list adapter compares old and new lists and updates only the rows that changed, so adding or stopping a medication animates one card instead of redrawing the list.
The add button floats over the list, so the list needs bottom padding for the last card to stay visible.
Derived state with combine() and a ticker
Today's doses are calculated from medication schedules and combined with stored logs; a minute ticker re-evaluates them so "next dose" and missed doses move on as time passes, and the screen rolls over at midnight.
Dose times are wall-clock times, so converting them to exact moments needs the time zone; tests use a zone without daylight saving so rule changes cannot break them.
Room migrations
Changing a table means raising the database version and migrating existing data. Room's AutoMigration compares the exported schemas and generates the SQL; MigrationTestHelper proves old data survives.
A new NOT NULL column needs a default for existing rows; a test library crashed until the app pinned kotlinx-serialization to a compatible version.
Validation versus reference-range flags
Validation rejects impossible input (a blood pressure of 300/80); flags mark real readings outside general ranges (148/92) without blocking them. Thresholds live in one file, each with its source, and the app informs rather than diagnoses.
Glucose has different targets before and after meals; the app does not know which, so it uses the after-meal limit to avoid false alarms.
ConcatAdapter and ItemTouchHelper
ConcatAdapter joins the summary card and the entry list into one scrolling RecyclerView; ItemTouchHelper adds swipe-to-delete, with a menu option too because swiping is hard to find with a screen reader.
Material's selected chip defaulted to lavender until it was given the app's teal.
Room relations and transactions
A visit and its follow-ups are saved in one @Transaction and read back together with @Relation (VisitWithItems), so the screen never sees a visit without its items. A planned visit becomes completed by updating the same row, so its questions stay attached.
REPLACE inserts are dangerous on a parent row: SQLite deletes and re-inserts it, and the cascade would delete its child rows, so visits are only ever updated.
DataStore Preferences
Google's replacement for SharedPreferences: reads arrive as a Flow, writes are suspend functions that run off the main thread, and each edit is atomic. Used for the profile, which is a few values rather than rows to search or join.
Saving three fields with three separate edits is not atomic; one edit must write them together. Only one DataStore may exist per file, so it is created once in AppContainer.
Secure deletion and SQLite's write-ahead log
SQLite writes changes to a -wal file first and copies them into the database later. Deleting all data therefore also runs PRAGMA wal_checkpoint(TRUNCATE), which empties that file, and a test checks it.
clearAllTables emptied the tables but left about 160 KB of old data, including the patient's name, readable in the -wal file. "Deleted" on screen is not the same as deleted on disk.
Deterministic demo data
Demo records are built relative to the injected Clock with fixed patterns instead of random numbers, so every load looks the same and tests can check exact counts. The button only exists in debug builds (BuildConfig.DEBUG).
Patterns must match the app's own rules: 9 tablets would not trigger the 7-day refill alert, and "every 7th dose missed" gave 76% adherence instead of the intended 85%.
Conclusion
Written in week 6: what works, what we would add next, what we learned as a team.
References
• Android Emulator 28.0.23 release notes (host microphone setting): Android Studio blog
• Home blood pressure threshold 135/85 mmHg (Hypertension Canada): CMAJ
• Blood glucose targets 4.0 to 7.0 and 5.0 to 10.0 mmol/L: MyHealth Alberta
Build log (working notes, remove before submission)
One row per step, newest first. Roles are not split yet; the team builds the whole project together for now.
Date
Step
Status
Notes
Oct 25
W1 S1: emulator set up for speech
Done
Pixel 8 AVD. Host microphone access is on. Google Play image confirmed (Google Play appears in Extended Controls). SpeechTest project created (Empty Views Activity, Kotlin, Kotlin DSL, minSdk 24). Google search bar mic test passed (host mic and speech service work). Gemini Agent built the test screen; code review pending.
Oct 25, W1 S4: GitHub repo created. Private repo VisitWise (package ca.kpu.visitwise, minimum SDK 26), first commit "Initial project setup" under Navraj Singh. Verified that local.properties and the build folders are not on GitHub. Teammates being added as collaborators. Second commit stopped tracking the .idea folder (personal IDE settings that cause merge conflicts). Third commit added the adaptive app icon; verified on the emulator home screen.
Oct 25, W1 S5: Skeleton and Home (merged into main through pull request #1). Three commits: the 7-Activity skeleton with theme, View Binding, shared toolbar and edge-to-edge insets; the Home redesign (greeting, Today card, Next visit card, Record a visit button, shortcut tiles, greetingFor() with unit tests); and the polished top bar (brand mark, Settings action, lift on scroll). Android Lint flagged accessibilityHeading as API 28+ only; fixed with ViewCompat.setAccessibilityHeading(), which works on all supported versions. Claude Code is now the coding agent; its project rules file is kept on Nav's machine only (excluded from Git).
Oct 25: README added (merged through pull request #2): project overview, feature tiers, setup steps for teammates (emulator microphone, API key), team workflow, data sources and disclaimer.
End of Oct 25: status and next session
[x] Emulator, speech test, Gemini test, offline drug data, scripted conversation
[x] GitHub repo, app icon, theme, 7-screen skeleton, Home layout
[x] Merge the skeleton pull request into main, then pull main and delete the skeleton branch
[x] Retest the Health Canada API with DIN 00878928
[ ] Teammates: accept invites, set git name and email, clone, set up emulator; agree roles A, B, C
[x] Draft the 6 database tables (before the Oct 30 Data Storage lecture)
[ ] Ask Professor Liu about comments in project code; shortlist app names (decide by Nov 13)
[ ] Add the app lock to the README feature list (with the next feature branch) and tell Naman and Aman
[ ] Apply for the GitHub Student Developer Pack (GitHub Pro), then protect main: pull request required, CI check "build" must pass. Until then, merge only when CI shows a green check
[ ] Week 2, first feature: Medications screen saves and loads through a repository and ViewModel
[ ] Confirm the database design and the 7-Activity approach after the Oct 30 lecture
Step 1 test results (filled after running the SpeechTest app)
Test
Result
Permission denied
Message shown, no crash
Speak one sentence
Live partial text, then the final line added
Silence after Start
"No match" or "No speech input" shown, no crash
60 s continuous speech
Keeps transcribing while speech is continuous
1 to 2 s pause mid-sentence
Session ends. Continuous transcription needs an auto-restart loop (Week 4)
Host mic toggle off
Nothing heard, timeout shown, no crash
Airplane mode
Still works, so recognition runs on the device on this image
Rotate while listening
Listening stops and the transcript is lost (Week 4: ViewModel)
Back while listening
Listening stops, no crash
Step 2 test results (ApiTest app, Gemini via Retrofit, model gemini-3.5-flash-lite)
Test
Result
Ask a question
Answer shown
Send with empty box
"Enter a question" error
Send tapped repeatedly
Empty box: the error showed twice, no request sent (expected). The button is disabled before the request starts
Airplane mode
"No internet connection", no crash
Wrong key
Error message shown, no crash
Rotate while waiting
Request cancelled, answer lost (Week 4: ViewModel)
First run
Crash: a corrupted character in the key made OkHttp reject the header; the uncaught exception closed the app. Fixed with a clean key and a catch-all handler
Step 3 test results (ApiTest app, Health Canada Drug Product Database lookup)
Test
Result
Lookup on Oct 25, evening
"No internet connection" while Gemini worked. The Health Canada API itself returned server errors (checked in the emulator's browser and independently). Retest pending
Lesson
Our error handling labelled every IOException as "no internet", hiding the real cause. The real app needs separate messages for timeout, server down and no connection, and must use saved drug data when the service is down
Retest, Oct 26. The API answered normally in the Mac's browser and in the emulator's Chrome, but the app still failed. Logcat showed the real cause: SSLHandshakeException: Trust anchor for certification path not found. The app's network library could not verify Health Canada's security certificate, while Chrome could (Chrome can fetch missing certificate pieces on its own; apps cannot). Our code had labelled this "No internet connection" because it is a kind of IOException. A second problem: when one product matches, the API returns a single JSON object instead of a list, which our code did not expect. Decision: the bundled Health Canada data becomes the primary drug source; the live API is optional and must never be fixed by turning certificate checks off.
Fixed, Oct 26. The chain ends at Sectigo Public Server Authentication Root R46 (valid to 2046), a newer root that the emulator's Android trust list does not include, while macOS and Chrome do. We downloaded the root from Sectigo's official site, confirmed with openssl verify that it signed Health Canada's chain, and added it through a network security configuration trusted for health-products.canada.ca only. The lookup now handles both a single object and a list, and shows "Couldn't connect securely" for certificate failures. Result for DIN 00878928: NORVASC (Human), BGP PHARMA ULC, amlodipine (amlodipine besylate) 5 mg. Gemini unaffected.
Oct 26: engineering standards (merged). Health data (database and DataStore) excluded from cloud backup; StrictMode in debug builds; GitHub Actions CI runs assembleDebug, testDebugUnitTest and lintDebug on every pull request; Lint baseline cleaned. Coding rules updated for kotlinx.serialization instead of Gson, predictive back, large-screen layouts and no health data in logs. Branch protection needs GitHub Pro for private repositories, so it waits for the Student Developer Pack.
Oct 26: Room database layer (merged after CI passed). Room 2.8 with KSP: 6 entities, type converters, one DAO per table, the database created once in AppContainer, and the schema exported to app/schemas for version history. The duplicate-ingredient check is a single SQL query. baseIngredientName() and the converters have JUnit tests; cascade deletes, the duplicate query and the next-planned-visit query have instrumented tests on the emulator. README now lists the app lock.
Nov 4: Medications feature (merged, pull request #5). First full feature through every layer: MedicationsActivity and AddMedicationActivity, their ViewModels (StateFlow, SavedStateHandle, viewModelFactory), MedicationRepository, Room. Pure, unit-tested functions for default dose times, refill date, refill-soon warning and form validation. 70 unit tests and 10 instrumented tests pass; Lint clean apart from the known Gradle and AGP update notices. Verified on the emulator: validation errors, rotation, refill warning, stop with confirmation.
Nov 4: Dose logging, adherence and Home Today card (merged, pull request #6). Scheduled doses are calculated from each medication's dose times; only taken and skipped actions are stored. Home shows today's progress, the next dose with Mark taken and Skip (Snackbar Undo), weekly adherence and refill alerts; medication cards show today's dose chips and per-medication adherence. A 60-minute grace period keeps a dose "due" before it counts as missed. Medications gained createdAt, so doses before a medication was added never count as missed; this is the first schema change (database version 2, Room AutoMigration, verified by a MigrationTest). 116 unit tests and 18 instrumented tests pass.
Nov 4: Health Log (merged, pull request #7). Six entry types (blood pressure, heart rate, weight, blood glucose, temperature, symptom) with a type-specific add form, a summary card (latest reading, 7-day average, count, out-of-range count) and flagged entries with icon and text. Validation rejects impossible values; flags mark real readings outside general reference ranges, all kept in ReferenceRanges.kt with sources. A note on screen says ranges are guides, not a diagnosis. 161 unit tests and 20 instrumented tests pass.
Nov 5: Visits, follow-ups and next-visit prep (merged, pull request #8). Record Visit (typed notes; speech joins this screen in Week 4) saves a visit and its follow-ups in one transaction, and offers to complete a visit that was planned for today. Visit summaries list past visits with follow-up progress; a detail screen has a tickable checklist and delete with Undo. Prepare Next Visit plans a visit, manages questions, and shows "Since your last visit": adherence, out-of-range readings and open follow-ups, reusing the tested functions. Home's Next visit card shows the date and questions ready. The doctor's name is optional and stays on the phone. 222 unit tests and 26 instrumented tests pass.
Nov 5: Settings, profile, delete-all-data and demo data (merged, pull request #9). Must tier complete. The profile (first name, birth year, height, allergies) lives in DataStore Preferences, not Room, because it is a few values that are never queried. Settings validates each field, keeps typing through rotation and process death, and shows an approximate age. Home greets the patient by name, and the Health Log shows BMI with its WHO adult range (hidden for under-20s, who need age-based charts). "Delete all my data" clears every table and the profile, then truncates SQLite's write-ahead log: Claude Code found that deleted details, including the patient's name, were still readable in the -wal file after clearAllTables. A debug-only "Load demo data" button replaces everything with the fictional patient from our test script (Jordan, Dr. Morgan, amlodipine, acetaminophen plus a night-time cold medicine that also contains it, 148/92 trending down, about 85% adherence). It is built from the shared Clock with no randomness, and today's doses that are already past due are logged as taken, so the demo looks the same at any time of day. Profile saves are a single atomic DataStore write. 345 unit tests and 36 instrumented tests pass.
Test script (fictional, about 90 seconds, no real patient data; used for every transcription and AI test and for the demo)
DOCTOR: Hi Jordan, I'm Dr. Morgan. What brings you in today?
PATIENT: My blood pressure was high at the pharmacy last week. And my right knee has been sore for about a month.
DOCTOR: Okay. Let me check your blood pressure first. (pause) It's 148 over 92. That's higher than we'd like.
PATIENT: Is that serious?
DOCTOR: It's called high blood pressure, or hypertension. It's common, and we can treat it. I'm starting you on amlodipine, 5 milligrams. Take one tablet every morning.
PATIENT: Okay. Any side effects?
DOCTOR: Some people get swollen ankles. If that happens, let me know.
PATIENT: And the knee?
DOCTOR: It sounds like mild arthritis. You can take acetaminophen for the pain when you need it.
PATIENT: I already take a cold medicine at night. Is that okay?
DOCTOR: Check the label. Many cold medicines also contain acetaminophen, so you could take too much. (pause)
PATIENT: I'll check. Oh, and I'm allergic to penicillin.
DOCTOR: Good to know, I'll note that. Please check your blood pressure at home every morning and write it down. And get a blood test before your next visit.
PATIENT: When should I come back?
DOCTOR: In four weeks. Bring your blood pressure readings.
PATIENT: Thank you, doctor.
Script element
Feature it tests
Names (Jordan, Dr. Morgan)
Privacy scrub before text goes to the AI
Hypertension, arthritis
MedlinePlus explanations
Amlodipine 5 mg every morning
Medication entry, dose schedule, refill date
Acetaminophen plus a cold medicine
Duplicate-ingredient warning
Penicillin allergy
Allergy match
148 over 92, daily readings
Health log and out-of-range flag
Blood test, return in four weeks
Follow-up items, next-visit prep
Pauses
Transcription restart loop
Script test 1: SpeechTest, Oct 25 (one person reading both parts)
The recognizer stopped after pauses of under 1 second, so it needed many manual restarts. Drug names and medical terms were recognized correctly; everyday words and numbers were not.
Said
Transcribed
Impact
amlodipine, acetaminophen, hypertension, 5 milligrams, 4 weeks
Correct
Good: the key medical terms survive
my right knee has been sore
my lightning has been sold
Symptom lost
148 over 92
1:48.92
Blood pressure unreadable
I'll note that
I'm not that
Meaning reversed
allergic to penicillin (first try)
allergic to pencil in
Allergy missed on the first try
Conclusions for the real build: the restart loop is essential; the AI summary must be editable before saving; vitals are entered by hand in the Health Log rather than read from the transcript; the paste-transcript fallback stays.
Script test 2: Gemini summary, Oct 25 (clean script pasted into ApiTest, model gemini-3.5-flash-lite)
The summary was accurate and in plain language, grouped into what was discussed, new medications, instructions and follow-ups. It added no diagnosis or advice beyond the conversation.
Observation
What we do in the real build
One small addition: "noted this in your chart" (the doctor only said "I'll note that")
Keep the prompt rule "add nothing not in the conversation"; the patient can edit before saving
Acetaminophen listed as a new medication, though it was only a suggestion with no dose
The JSON format separates prescribed medications from suggestions
The reply is Markdown, so a TextView shows raw asterisks
Ask Gemini for structured JSON and display each field ourselves
Offline drug data, Oct 25. Downloaded Health Canada's Drug Product Database extract (marketed products, data dated Oct 5, 2026). It holds 11,463 marketed human drug products with 16,104 active-ingredient rows. Reduced to DIN, brand and ingredients, it is about 830 KB, small enough to ship inside the app so drug lookups work with no internet. The live API then only supplies newer products.
Demo DIN
Product
Active ingredients
00878928
NORVASC
Amlodipine 5 mg
00559407
TYLENOL EXTRA STRENGTH
Acetaminophen 500 mg
02039842
EXTRA STRENGTH COLD MEDICATION NIGHTTIME RELIEF
Dextromethorphan, chlorpheniramine, pseudoephedrine, acetaminophen 500 mg
00406716
NOVAMOXIN
Amoxicillin 500 mg
Findings for the medication checks: ingredient names include the salt in brackets ("AMLODIPINE (AMLODIPINE BESYLATE)"), so the duplicate check compares the base name before the bracket. An allergy listed as "penicillin" does not match amoxicillin by name; matching drug classes would need the therapeutic class file, so name matching is a stated limitation.
Defense practice (working notes, remove before submission)
Questions the professor could ask about each step, with model answers. Read the question, answer it aloud, then check.
Week 1, Step 1: Speech recognition test
Q1. What happens, in order, between tapping Start listening for the first time and seeing "Listening..."?
1. On launch, onCreate calls setupRecognizer(). It checks isRecognitionAvailable(); if true, it creates one SpeechRecognizer and attaches a RecognitionListener.
2. Tapping Start runs checkSelfPermission for RECORD_AUDIO. On first use it is not granted, so the permission launcher shows Android's Allow / Deny dialog.
3. If the user allows, the launcher's callback calls startListening(). It disables Start, enables Stop, builds a RecognizerIntent (free-form language model, partial results on) and passes it to the recognizer.
4. When the microphone is ready, Android calls onReadyForSpeech, which sets the status to "Listening...".
   Q2. Why does rotating the emulator stop the recording and wipe the transcript? How will the real app avoid it?
   Rotation is a configuration change: Android destroys the activity and creates a new one. onDestroy runs, which destroys the recognizer, and the TextViews are rebuilt empty. In VisitWise the transcript lives in a ViewModel, which survives rotation, and listening restarts when the screen is recreated.
   Q3. Why is speechRecognizer declared as SpeechRecognizer? and called with ?.
   It may never be created if speech recognition is not available. The ? lets the variable hold null, and ?. calls the method only when it is not null, so the app cannot crash on a missing recognizer.
   Q4. Why is RECORD_AUDIO in the manifest and also requested in code?
   The manifest declares that the app may ask for the microphone. Because it is a dangerous permission, the user must also grant it while the app runs. Without the runtime request, the recognizer fails with an insufficient-permissions error.
   Q5. What is the <queries> block for?
   Since Android 11, apps cannot see other apps or services unless they declare them. The block declares the speech recognition service, so isRecognitionAvailable() can find Google's speech service.
   Q6. Why does a 1 to 2 second pause end transcription, and how will Record Visit keep going?
   The recognizer is designed for short commands and ends a session when the speaker pauses. Record Visit will start a new session automatically after each result or "no match" error, until the user taps Stop.
   Week 1, Step 2: Gemini API test
   Q1. Walk us through what happens when the user taps Send.
1. The prompt is trimmed; if it is empty, the EditText shows an error and nothing is sent.
2. sendPrompt() disables the button and shows the spinner before anything else, so a second tap cannot send a second request.
3. lifecycleScope.launch starts a coroutine. It builds a GeminiRequest and calls the Retrofit suspend function, passing the model name and the key from BuildConfig as a header.
4. Retrofit sends the POST, Gson turns the JSON reply into data classes, and the first candidate's text is shown.
5. The finally block always re-enables the button and hides the spinner, success or failure.
   Q2. Why a coroutine, and why no Dispatchers.IO?
   Android forbids network calls on the main thread because the screen would freeze. A suspend function pauses the coroutine without blocking the thread. Retrofit's suspend support already runs the request on a background thread, so the coroutine can stay on the main thread and update views directly.
   Q3. Where is the API key and why isn't it in GitHub?
   It is in local.properties, which Git ignores. Gradle copies it into a BuildConfig constant at build time, so it never appears in the source code. It is still inside the built app, so a real release would use Firebase AI Logic or a server instead.
   Q4. Why does catch (e: CancellationException) { throw e } come first?
   When the activity is destroyed, Android cancels the coroutine by throwing CancellationException. Our last catch handles every Exception, so without rethrowing first it would swallow the cancellation and try to update a screen that no longer exists.
   Q5. Why don't we show e.message to the user?
   An exception message can contain sensitive data. On our first run, the error message printed the full API key. We show only a friendly message or the exception's class name.
   Q6. Why did we call the REST API instead of using a Gemini SDK?
   Google's old Android Gemini SDK is deprecated. Its replacement, Firebase AI Logic, needs a Firebase project and App Check. Calling the REST API with Retrofit is simpler and uses the same approach as our Health Canada and MedlinePlus calls.
   Q7. Why is GeminiClient an object with a lazy Retrofit instance?
   An object is a singleton: one instance for the whole app. Building Retrofit is relatively expensive, so we build it once, on first use (lazy), and every call reuses it.
   Q8. Why are the response fields nullable when Kotlin has null safety?
   Gson creates objects without calling Kotlin's constructor, so it can put null into a field declared non-null. If the server leaves a field out, a non-null type would hide the null until it crashes. Making every response field nullable forces the code to handle missing data.
   Week 1, Step 5: App skeleton
   Q1. What happens when the user taps the Medications card on Home?
   bindCard() attached a click listener to that card. It calls openScreen(MedicationsActivity::class.java), which starts an explicit Intent. Android finds MedicationsActivity registered in the manifest and creates it; its onCreate inflates the layout through View Binding and sets up the toolbar with an up arrow.
   Q2. Why View Binding instead of findViewById?
   View Binding generates a class per layout with a typed field for every view ID. A wrong ID or wrong type fails at compile time instead of crashing at runtime, and there is no null or casting code to write.
   Q3. How does the up arrow know where to go?
   Each screen declares android:parentActivityName=".home.HomeActivity" in the manifest, and setUpToolbar() turns the arrow on. AppCompat reads the parent from the manifest. Home uses launchMode singleTop, so going up returns to the existing Home instead of creating a second copy.
   Q4. What is edge-to-edge and how does the app handle it?
   Apps targeting Android 15 draw behind the status and navigation bars. The shared toolbar sits in an AppBarLayout with fitsSystemWindows="true", which handles the top; applySystemBarInsetsExceptTop() pads the rest of the screen by the bottom and side insets, so nothing hides under the system bars.
   Q5. What are the Application class and AppContainer for?
   VisitWiseApp is created once, before any screen, and holds one AppContainer. The container will create the database, API clients and repositories once and hand them to ViewModels. This is manual dependency injection: every screen shares the same instances without a library like Hilt.
   Q6. Why are colours set as theme roles instead of in each layout?
   The palette is mapped once to Material 3 roles such as colorPrimary and colorOnSurface. Every component reads those roles, so the whole app stays consistent and a colour change happens in one place. Layouts use ?attr/colorPrimary, never hex values.
   Week 1, Step 6: Home redesign
   Q1. Why does Home show "Today" first instead of a menu of equal cards?
   Dashboard guidance says the most important information goes first and the screen stays uncluttered. A patient's most frequent need is today's doses, so it gets the top spot; the signature feature, Record a visit, gets the one prominent button; other screens become quieter shortcut tiles.
   Q2. How is the greeting chosen, and how do you know it is right?
   greetingFor(hourOfDay) is a pure Kotlin function that returns the morning, afternoon or evening string resource. Because it has no Android dependencies, it is covered by JUnit tests at the boundary hours (0, 11, 12, 17, 18, 23).
   Q3. Why ViewCompat.setAccessibilityHeading instead of the XML attribute?
   The XML attribute only works on Android 9 (API 28) and later, and the app supports Android 8 (API 26). ViewCompat applies it where the platform supports it and does nothing safely elsewhere. Android Lint caught this before the commit.
   Q4. What does lift on scroll do?
   The app bar uses the page background so there is no visible strip. When content scrolls under it, AppBarLayout switches to the slightly darker surface-container colour, so the bar separates from the content only when it needs to.
   Design decision: app lock instead of a login screen
   Q1. Why doesn't VisitWise have a login screen?
   All data stays on the phone and there is no server. A password checked on the same phone that holds the data adds friction but little protection, and with no server a forgotten password would mean losing the patient's records. Real accounts would need a backend with passkeys, which is out of scope.
   Q2. How is a patient's data protected instead?
   An optional app lock uses BiometricPrompt: fingerprint or face, with the phone's own PIN, pattern or password as fallback. The system draws the dialog, so the app never handles a password. It locks again when the app reopens or after a few minutes in the background, and hides the screen in the recent-apps preview. Data also never leaves the phone except the scrubbed text sent for summarizing.
   Week 1, Step 3: Health Canada lookup
   Q1. The lookup said "No internet connection" while Gemini worked. How did you find the real cause?
   We checked the API in a browser (it worked), then logged the exception: SSLHandshakeException, trust anchor not found. The certificate chain ends at a newer Sectigo root that the emulator's Android trust list lacks. Our code had grouped it with IOException, which is why the message was misleading.
   Q2. How did you fix it, and why is that safe?
   We downloaded the root from Sectigo, verified with openssl that it really signed Health Canada's chain, and trusted it in a network security config for health-products.canada.ca only. All other connections keep Android's normal checks. We never disable certificate validation, which would expose every connection to interception.
   Q3. Why is the bundled Health Canada data still the main source?
   The live API was down one evening, needed a certificate fix, and returns an undocumented response shape. The bundled extract has all 11,463 marketed human drugs, works offline and is instant, so the live API only adds newer products.
   Week 1, Step 7: Room database
   Q1. How does the duplicate-ingredient check work?
   When a medication is saved, each ingredient's base name is stored without its salt, using baseIngredientName() ("AMLODIPINE (AMLODIPINE BESYLATE)" becomes "AMLODIPINE"). One SQL query joins ingredients to active medications, groups by base name and keeps groups with more than one distinct medication. It returns a Flow, so the warning updates by itself when a medication is added or stopped.
   Q2. What happens to dose logs when a medication is deleted?
   The dose_logs and medication_ingredients tables have foreign keys to medications with ON DELETE CASCADE, so the database deletes them automatically. A medication's link to the visit where it was prescribed uses SET NULL, so deleting a visit keeps the medication. Instrumented tests prove both.
   Q3. Why is the database created in AppContainer with by lazy?
   Each database instance has its own connections and change tracking, so the app must have exactly one. AppContainer lives as long as the app; by lazy builds the database on first use only, so start-up does not wait for it. It uses the application Context, because keeping an Activity would leak it.
   Q4. Why export the schema to app/schemas?
   Room writes a JSON description of each database version. Committed to Git, it shows exactly what changed when a table changes, which is what a migration must handle. Without a migration, users would lose their data on an app update.
   Week 2, Step 8: Medications
   Q1. Walk us through what happens when the user taps Save on the add-medication form.
   AddMedicationViewModel reads the draft from its SavedStateHandle and runs validateMedicationInput. If a field is invalid, uiState lists it and the screen shows the error on that field. If everything is valid, it builds a Medication and calls MedicationRepository.add in viewModelScope; Room inserts the row, the list's Flow emits again, and the screen closes back to the updated list.
   Q2. How is the refill date calculated?
   refillDate() divides the quantity on hand by the daily use (dose amount x doses per day), rounds down to whole days and adds them to today. Rounding down means the app never promises a day of medicine the patient does not have. needsRefillSoon() flags 7 days or fewer, including overdue dates. Both are pure functions with JUnit tests.
   Q3. Why does the ViewModel survive rotation, and what is SavedStateHandle for?
   Rotation destroys and recreates the Activity, but its ViewModel is kept, so the list and form state stay. If Android kills the whole app in the background, the ViewModel is lost too; SavedStateHandle saves the form's typed values so they come back when the user returns.
   Q4. Why does stopping a medication not delete it?
   Stop marks it inactive with copy(active = false) and keeps the row, so its dose history stays available for next-visit preparation. Delete removes it permanently, and the foreign keys delete its dose logs and ingredients with it.
   Week 2, Step 9: Dose logging and adherence
   Q1. Why aren't scheduled doses stored in the database?
   They can be calculated: a medication's dose times plus a date give that day's doses. Storing them would mean creating rows every day and keeping them in sync whenever a schedule changes. Only what the patient does (taken or skipped) is stored, so the data can never disagree with the schedule.
   Q2. How is adherence calculated?
   adherencePercent() counts doses from the last 7 days that are past their grace period, then divides the ones logged as taken by that total. Skipped and missed both count as not taken. It returns null instead of 0% when nothing was due yet, so a new user is not shown a failing score.
   Q3. Why a 60-minute grace period?
   Patients do not take medicine to the minute. Within an hour of the dose time it shows as due, not missed, and it only counts against adherence after that. The rule lives in one function, isPastDue, used by both the screen and the adherence maths.
   Q4. You added a column after release-style data existed. How did you avoid losing data?
   The database went from version 1 to 2 with a Room AutoMigration, which generated ALTER TABLE medications ADD COLUMN createdAt with a default of 0. Zero means 1970, so old rows behave exactly as before. A MigrationTest builds a version 1 database, migrates it and checks the medication survives.
   Week 2, Step 10: Health Log
   Q1. What is the difference between validation and a flag?
   Validation rejects values that cannot be real, such as a systolic pressure of 300 or a systolic lower than the diastolic, so they are never saved. A flag marks a real reading outside a general reference range, such as 148/92, which is saved with an "Above usual range" label. Both are pure functions with unit tests.
   Q2. Where do the thresholds come from, and is the app diagnosing?
   All thresholds are in ReferenceRanges.kt with a source for each, for example Hypertension Canada's home threshold of 135/85 and Diabetes Canada's glucose targets. The app does not diagnose: it labels readings as above or below a general range, and the screen tells the patient to discuss readings with their doctor.
   Q3. How is the 7-day average for blood pressure calculated?
   summarize() takes the entries from the last 7 x 24 hours and averages the systolic and diastolic numbers separately, giving for example 125/82. It returns no average when there are no entries, so the card shows an empty state instead of 0.
   Week 2, Step 11: Visits and next-visit prep
   Q1. How is a planned visit turned into a recorded one?
   A visit row has a status, PLANNED or COMPLETED. When the patient records a visit on or after a planned date, the app asks whether this is that visit. Yes fills the form from it; on Save the same row is updated to COMPLETED with the notes and follow-ups, so the questions prepared for it stay attached. It does not complete immediately, so the patient can still add notes and follow-ups first.
   Q2. Why do visits never use an insert with REPLACE?
   SQLite carries out REPLACE as a delete followed by an insert. Deleting a visit triggers the cascading foreign key, which would delete all its follow-ups and questions. Existing visits are therefore changed with @Update.
   Q3. What does "Since your last visit" show, and how is it calculated?
   sinceLastVisitSummary() takes the start of the last completed visit's day and reports the days since, medication adherence over that period (adherencePercent), out-of-range readings per type (flagFor) and open follow-ups. Because it reuses the same tested functions, it always agrees with the Medications and Health Log screens.
   Q4. How is the doctor's name protected?
   It is optional, stored only in the phone's database, excluded from cloud backup with the rest of the health data, and documented in code as never sent to the AI. The privacy scrub in Week 5 also removes names from transcripts before any AI request.
   Week 2, Step 12: Settings, profile and demo data
   Q1. Why is the profile stored in DataStore and not in Room?
   It is a handful of values (name, birth year, height, allergies) that are read as a whole and never searched or joined, so a table would add a schema, a DAO and migrations for nothing. DataStore Preferences reads as a Flow, writes off the main thread and applies each edit atomically. SharedPreferences, the older option, can block the main thread, and EncryptedSharedPreferences is deprecated.
   Q2. Why store the birth year instead of the age?
   Age changes every year, so a stored age would silently go wrong. We store what does not change and calculate the rest, the same rule we use for doses. Storing only the year (not the full date) also keeps less personal data, at the cost that the age is approximate, so the screen says "about 41".
   Q3. What exactly does "Delete all my data" delete?
   Every Room table (clearAllTables on a background thread), the profile in DataStore, and the contents of SQLite's write-ahead log, which still held deleted rows after the tables were cleared. It runs under NonCancellable, so leaving the screen halfway cannot leave the profile behind after the tables are gone. After it finishes, any half-typed form is discarded so pressing Save cannot write deleted details back.
   Q4. How do you calculate BMI, and why is it not a diagnosis?
   Weight in kilograms divided by height in metres squared, rounded to one decimal, using the latest weight from the health log and the height from the profile. The range comes from the WHO adult cut-offs (under 18.5, 18.5 to 24.9, 25.0 to 29.9, 30 or more), and the range is chosen from the rounded number so the label always matches what is on screen. BMI does not account for muscle, age or body shape, so the app shows it as information with a "not a diagnosis" note, and hides it for people under 20, who need age-based charts.
   Q5. Why is the demo data not random, and could a real user load it by accident?
   It is built from the shared Clock with fixed patterns, so every load gives the same screens and the instrumented tests can check exact counts, including that loading twice gives the same result. The button is inside a section shown only when BuildConfig.DEBUG is true, so a release build never shows it, and it asks for confirmation because it replaces all data.