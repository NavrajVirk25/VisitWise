package ca.kpu.visitwise

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import ca.kpu.visitwise.data.drugs.DrugDatabase
import ca.kpu.visitwise.data.local.VisitWiseDatabase
import ca.kpu.visitwise.data.remote.HealthCanadaApi
import ca.kpu.visitwise.data.remote.MedlinePlusConnectApi
import ca.kpu.visitwise.data.remote.MedlinePlusTopicsApi
import ca.kpu.visitwise.data.remote.OllamaApi
import ca.kpu.visitwise.data.remote.OverpassApi
import ca.kpu.visitwise.data.remote.QUERY_TIMEOUT_SECONDS
import ca.kpu.visitwise.data.remote.WhisperApi
import ca.kpu.visitwise.data.remote.createHttpClient
import ca.kpu.visitwise.data.remote.createRetrofit
import ca.kpu.visitwise.data.repository.AiSummaryRepository
import ca.kpu.visitwise.data.repository.AppDataRepository
import ca.kpu.visitwise.data.repository.DoseRepository
import ca.kpu.visitwise.data.repository.DrugRepository
import ca.kpu.visitwise.data.repository.HealthInfoRepository
import ca.kpu.visitwise.data.repository.HealthRepository
import ca.kpu.visitwise.data.repository.LocalAppDataRepository
import ca.kpu.visitwise.data.repository.MedicationRepository
import ca.kpu.visitwise.data.repository.NearbyCareRepository
import ca.kpu.visitwise.data.repository.ProfileRepository
import ca.kpu.visitwise.data.repository.SettingsRepository
import ca.kpu.visitwise.data.repository.TranscriptionRepository
import ca.kpu.visitwise.data.repository.VisitRepository
import ca.kpu.visitwise.lock.AppLock
import ca.kpu.visitwise.lock.DeviceScreenLock
import ca.kpu.visitwise.lock.ScreenLock
import ca.kpu.visitwise.nearby.DeviceLocationSource
import ca.kpu.visitwise.nearby.LocationSource
import okhttp3.OkHttpClient
import retrofit2.create
import java.time.Clock
import java.util.concurrent.TimeUnit

/**
 * Holds the objects that many screens share, such as repositories, the database
 * and API clients. Each object is created once here and handed to ViewModels,
 * which is manual dependency injection.
 *
 * @param appContext The application Context. Only this one is safe to keep for the app's
 * whole life; holding an Activity here would leak it after the Activity closes.
 */
class AppContainer(private val appContext: Context) {

    /**
     * The single Room database. Created by lazy, on first use, so app start-up does not wait
     * for it and screens that never touch the database never build it.
     */
    val database: VisitWiseDatabase by lazy { VisitWiseDatabase.create(appContext) }

    /**
     * The device clock, in the phone's time zone. Shared so every screen agrees on "now" and
     * on where a day starts; tests replace it with a fixed clock instead.
     */
    val clock: Clock = Clock.systemDefaultZone()

    /** The single [MedicationRepository], shared by every medication screen and Home. */
    val medicationRepository: MedicationRepository by lazy {
        MedicationRepository(database.medicationDao(), database.medicationIngredientDao())
    }

    /** The single [DoseRepository], shared by Home and the medication list. */
    val doseRepository: DoseRepository by lazy {
        DoseRepository(database.medicationDao(), database.doseLogDao(), clock)
    }

    /** The single [HealthRepository], shared by the health log screens and visit preparation. */
    val healthRepository: HealthRepository by lazy {
        HealthRepository(database.healthEntryDao())
    }

    /** The single [VisitRepository], shared by Home and every visit screen. */
    val visitRepository: VisitRepository by lazy {
        VisitRepository(database.visitDao(), database.visitItemDao())
    }

    /**
     * The file that holds the profile. It lives in files/datastore/, which the backup rules
     * exclude. If it is ever corrupted it starts again empty rather than crashing on every launch.
     */
    private val profileDataStore: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            produceFile = { appContext.preferencesDataStoreFile(PROFILE_FILE_NAME) },
        )
    }

    /** The single [ProfileRepository], shared by Home, the health log and Profile. */
    val profileRepository: ProfileRepository by lazy { ProfileRepository(profileDataStore) }

    /**
     * The file that holds the app's own settings, such as the app lock, kept apart from the
     * profile so Remove data leaves them alone. Like the profile, it lives in files/datastore/
     * and starts again empty (lock off) if it is ever corrupted.
     */
    private val settingsDataStore: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            produceFile = { appContext.preferencesDataStoreFile(SETTINGS_FILE_NAME) },
        )
    }

    /** The single [SettingsRepository], shared by Settings and the app lock. */
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(settingsDataStore) }

    /** Whether the phone has a screen lock, which the app lock needs. */
    val screenLock: ScreenLock by lazy { DeviceScreenLock(appContext) }

    /** The optional app lock, started by [VisitWiseApp] and unlocked by its lock screen. */
    val appLock: AppLock by lazy { AppLock(settingsRepository, screenLock, clock) }

    /** The single [AppDataRepository], used by Profile (Remove data) and Settings (demo data). */
    val appDataRepository: AppDataRepository by lazy {
        LocalAppDataRepository(database, profileRepository, clock)
    }

    /**
     * Health Canada's drug list, bundled with the app. A separate database from the patient's,
     * because it is reference data that is replaced with each app update.
     */
    private val drugDatabase: DrugDatabase by lazy { DrugDatabase.create(appContext) }

    /** The one HTTP client all online lookups share, so they share one connection pool. */
    private val httpClient: OkHttpClient by lazy { createHttpClient() }

    /** Medicine lookups: the bundled drug list first, Health Canada's online service second. */
    val drugRepository: DrugRepository by lazy {
        DrugRepository(
            drugDatabase.drugDao(),
            createRetrofit(httpClient, HealthCanadaApi.BASE_URL).create<HealthCanadaApi>(),
        )
    }

    /** Plain-language explanations of medicines and health words from MedlinePlus. */
    val healthInfoRepository: HealthInfoRepository by lazy {
        HealthInfoRepository(
            createRetrofit(httpClient, MedlinePlusConnectApi.BASE_URL).create<MedlinePlusConnectApi>(),
            createRetrofit(httpClient, MedlinePlusTopicsApi.BASE_URL).create<MedlinePlusTopicsApi>(),
        )
    }

    /**
     * Hospitals, clinics and doctors' offices near the patient, from OpenStreetMap: the main
     * Overpass server first, then a mirror when it is busy. Overpass may spend up to
     * [QUERY_TIMEOUT_SECONDS] on a search after waiting in its queue, so it gets longer than that.
     */
    val nearbyCareRepository: NearbyCareRepository by lazy {
        val client = httpClient.newBuilder()
            .readTimeout(QUERY_TIMEOUT_SECONDS + OVERPASS_EXTRA_SECONDS, TimeUnit.SECONDS)
            .build()
        NearbyCareRepository(
            listOf(OverpassApi.BASE_URL, OverpassApi.MIRROR_BASE_URL).map { url ->
                createRetrofit(client, url).create<OverpassApi>()
            },
        )
    }

    /** Where the phone is, for the Find care nearby screen. */
    val locationSource: LocationSource by lazy { DeviceLocationSource(appContext) }

    /**
     * AI visit summaries from Ollama on the user's own computer, at the address and with the
     * model set in local.properties (see app/build.gradle.kts). A local model can take minutes
     * on a slower computer, so it gets a much longer read timeout than the other lookups.
     */
    val aiSummaryRepository: AiSummaryRepository by lazy {
        val client = httpClient.newBuilder().readTimeout(AI_TIMEOUT_MINUTES, TimeUnit.MINUTES).build()
        AiSummaryRepository(
            createRetrofit(client, BuildConfig.OLLAMA_BASE_URL).create<OllamaApi>(),
            BuildConfig.OLLAMA_MODEL,
        )
    }

    /**
     * Speech-to-text from whisper.cpp's server on the user's own computer, at the address set in
     * local.properties. A piece of audio is at most 20 seconds and takes a second or two, so a
     * minute is plenty even on a slow computer.
     */
    val transcriptionRepository: TranscriptionRepository by lazy {
        val client = httpClient.newBuilder().readTimeout(WHISPER_TIMEOUT_SECONDS, TimeUnit.SECONDS).build()
        TranscriptionRepository(createRetrofit(client, BuildConfig.WHISPER_BASE_URL).create<WhisperApi>())
    }

    private companion object {
        /** How long to wait for Whisper to transcribe one piece of audio. */
        const val WHISPER_TIMEOUT_SECONDS = 60L

        /** Extra time for Overpass's answer: a busy server queues the search before running it. */
        const val OVERPASS_EXTRA_SECONDS = 20L

        /** How long to wait for a local AI summary before giving up. */
        const val AI_TIMEOUT_MINUTES = 5L

        /** Name of the profile's file in the app's private DataStore folder. */
        const val PROFILE_FILE_NAME = "profile"

        /** Name of the settings' file in the app's private DataStore folder. */
        const val SETTINGS_FILE_NAME = "settings"
    }
}
