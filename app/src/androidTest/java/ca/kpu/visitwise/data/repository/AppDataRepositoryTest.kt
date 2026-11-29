package ca.kpu.visitwise.data.repository

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.kpu.visitwise.data.local.DoseLog
import ca.kpu.visitwise.data.local.HealthEntry
import ca.kpu.visitwise.data.local.HealthEntryType
import ca.kpu.visitwise.data.local.MEDICATION_NAME_SEPARATOR
import ca.kpu.visitwise.data.local.TEST_NOW
import ca.kpu.visitwise.data.local.TEST_TODAY
import ca.kpu.visitwise.data.local.Visit
import ca.kpu.visitwise.data.local.VisitItem
import ca.kpu.visitwise.data.local.VisitStatus
import ca.kpu.visitwise.data.local.VisitWiseDatabase
import ca.kpu.visitwise.data.local.createInMemoryDatabase
import ca.kpu.visitwise.data.local.testIngredient
import ca.kpu.visitwise.data.local.testMedication
import ca.kpu.visitwise.reminders.FakeDoseReminderScheduler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Clock
import java.time.ZoneOffset
import java.util.UUID

/**
 * Checks loading the demo data and deleting everything against a real (in-memory) Room database
 * and a real DataStore file.
 */
@RunWith(AndroidJUnit4::class)
class AppDataRepositoryTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val clock = Clock.fixed(TEST_NOW, ZoneOffset.UTC)

    // A new file for each test, because two DataStores cannot share one.
    private val profileFile = File(context.cacheDir, "profile_test_${UUID.randomUUID()}.preferences_pb")
    private val settingsFile = File(context.cacheDir, "settings_test_${UUID.randomUUID()}.preferences_pb")
    private val dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val reminderScheduler = FakeDoseReminderScheduler()

    private lateinit var database: VisitWiseDatabase
    private lateinit var profileRepository: ProfileRepository
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var repository: AppDataRepository

    @Before
    fun setUp() {
        database = createInMemoryDatabase()
        val dataStore = PreferenceDataStoreFactory.create(scope = dataStoreScope) { profileFile }
        profileRepository = ProfileRepository(dataStore)
        val settingsDataStore = PreferenceDataStoreFactory.create(scope = dataStoreScope) { settingsFile }
        settingsRepository = SettingsRepository(settingsDataStore)
        repository = createRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
        dataStoreScope.cancel()
        profileFile.delete()
        settingsFile.delete()
    }

    @Test
    fun loadDemoData_savesTheExpectedRowsAndProfile() = runBlocking {
        repository.loadDemoData()

        // 33 dose logs before today, plus today's two 08:00 doses, past due at TEST_NOW's 12:00.
        assertEquals(
            mapOf(
                "medications" to 3,
                "medication_ingredients" to 5,
                "dose_logs" to 35,
                "health_entries" to 31,
                "visits" to 2,
                "visit_items" to 5,
            ),
            rowCounts(),
        )
        val profile = profile()
        assertEquals("Jordan", profile.firstName)
        assertEquals(1985, profile.birthYear)
        assertEquals(175, profile.heightCm)
        assertEquals(listOf("Penicillin"), profile.allergies.toList())
    }

    @Test
    fun loadDemoData_appearsOnTheScreensQueries() = runBlocking {
        repository.loadDemoData()

        val active = database.medicationDao().observeActive().first()
        assertEquals(listOf("NIGHTTIME COLD & FLU", "NORVASC", "TYLENOL EXTRA STRENGTH"), active.map { it.name })

        val bloodPressure = database.healthEntryDao().observeByType(HealthEntryType.BLOOD_PRESSURE).first()
        assertEquals(14, bloodPressure.size)

        val nextVisit = database.visitDao().observeNextPlanned(TEST_TODAY).first()
        assertEquals(TEST_TODAY.plusDays(7), nextVisit?.date)
        val questions = database.visitItemDao().observeQuestionsFor(nextVisit?.id).first()
        assertEquals("Is my blood pressure now in a good range?", questions.first().text)

        val latestVisit = database.visitDao().observeLatestCompleted().first()
        assertEquals(TEST_TODAY.minusDays(21), latestVisit?.date)
        val openFollowUps = database.visitItemDao().observeOpenFollowUps().first()
        assertEquals(listOf("Blood test before next visit"), openFollowUps.map { it.text })
    }

    @Test
    fun loadDemoData_acetaminophenIsFoundInBothMedications() = runBlocking {
        repository.loadDemoData()

        val duplicate = database.medicationIngredientDao().observeDuplicateIngredients().first().single()

        assertEquals("ACETAMINOPHEN", duplicate.baseName)
        assertEquals(
            listOf("NIGHTTIME COLD & FLU", "TYLENOL EXTRA STRENGTH"),
            duplicate.medicationNames.split(MEDICATION_NAME_SEPARATOR).sorted(),
        )
    }

    @Test
    fun loadDemoData_twice_givesTheSameResult() = runBlocking {
        repository.loadDemoData()
        val firstCounts = rowCounts()
        val firstSnapshot = snapshot()
        val firstProfile = profile()

        repository.loadDemoData()

        assertEquals(firstCounts, rowCounts())
        assertEquals(firstSnapshot, snapshot())
        assertEquals(firstProfile, profile())
    }

    @Test
    fun loadDemoData_replacesWhatWasThere() = runBlocking {
        fillWithOwnData()

        repository.loadDemoData()

        val names = database.medicationDao().observeActive().first().map { it.name }
        assertTrue("Own Medication" !in names)
        assertEquals("Jordan", profile().firstName)
        assertEquals(listOf("Penicillin"), profile().allergies.toList())
    }

    @Test
    fun deleteAllData_afterDemoData_leavesEveryTableAndTheProfileEmpty() = runBlocking {
        repository.loadDemoData()

        repository.deleteAllData()

        assertEverythingIsEmpty()
    }

    @Test
    fun deleteAllData_afterOwnData_leavesEveryTableAndTheProfileEmpty() = runBlocking {
        fillWithOwnData()

        repository.deleteAllData()

        assertEverythingIsEmpty()
    }

    @Test
    fun deleteAllData_cancelsRemindersAndTurnsThemOff() = runBlocking {
        settingsRepository.setRemindersEnabled(true)
        fillWithOwnData()

        repository.deleteAllData()

        // Otherwise a waiting reminder could still name a medicine that was just removed.
        assertEquals(1, reminderScheduler.cancelCount)
        assertFalse(settingsRepository.observeRemindersEnabled().first())
    }

    @Test
    fun deleteAllData_updatesAQueryAlreadyOpen() = runBlocking {
        repository.loadDemoData()
        val sawMedications = CompletableDeferred<Unit>()

        // Stays open across the delete, like a screen that is still collecting its query.
        val emptied = async(Dispatchers.IO) {
            database.medicationDao().observeActive()
                .onEach { if (it.isNotEmpty()) sawMedications.complete(Unit) }
                .first { it.isEmpty() }
        }
        sawMedications.await()
        repository.deleteAllData()

        assertTrue(withTimeout(TIMEOUT_MILLIS) { emptied.await() }.isEmpty())
    }

    @Test
    fun deleteAllData_calledFromTheMainThread_works() = runBlocking {
        repository.loadDemoData()

        // clearAllTables throws on the main thread, which is where viewModelScope calls this
        // from, so the repository has to move the work to a background dispatcher itself.
        withContext(Dispatchers.Main) { repository.deleteAllData() }

        assertEverythingIsEmpty()
    }

    @Test
    fun deleteAllData_leavesNoOldPagesInTheWriteAheadLog() = runBlocking {
        // A real file, because an in-memory database has no write-ahead log.
        val fileName = "app_data_test_${UUID.randomUUID()}.db"
        val fileDatabase = Room.databaseBuilder(context, VisitWiseDatabase::class.java, fileName).build()
        try {
            val fileRepository = createRepository(fileDatabase)
            fileRepository.loadDemoData()

            fileRepository.deleteAllData()

            val writeAheadLog = File("${context.getDatabasePath(fileName).path}-wal")
            assertEquals(0L, writeAheadLog.length())
        } finally {
            fileDatabase.close()
            context.deleteDatabase(fileName)
        }
    }

    private suspend fun assertEverythingIsEmpty() {
        val counts = rowCounts()
        assertEquals(USER_TABLES, counts.keys)
        counts.forEach { (table, count) -> assertEquals("Rows left in $table", 0, count) }
        assertEquals(Profile(), profile())
    }

    private suspend fun fillWithOwnData() {
        database.medicationDao().insertWithIngredients(
            testMedication("Own Medication"),
            listOf(testIngredient("IBUPROFEN")),
        )
        val visit = Visit(status = VisitStatus.COMPLETED, date = TEST_TODAY, reason = "Own", createdAt = TEST_NOW)
        database.visitDao().insert(visit)
        database.healthEntryDao().insert(
            HealthEntry(type = HealthEntryType.WEIGHT, value = 70.0, recordedAt = TEST_NOW),
        )
        profileRepository.saveDetails(firstName = "Sam", birthYear = null, heightCm = null)
        profileRepository.addAllergy("Latex")
    }

    private suspend fun profile(): Profile = profileRepository.observeProfile().first()

    private fun createRepository(database: VisitWiseDatabase): AppDataRepository =
        LocalAppDataRepository(database, profileRepository, settingsRepository, reminderScheduler, clock)

    /**
     * The number of rows in every table the database really holds. The names are read from
     * SQLite rather than listed by hand, so a table added later cannot be missed.
     */
    private fun rowCounts(): Map<String, Int> =
        userTables().associateWith { table ->
            database.query("SELECT COUNT(*) FROM `$table`", null).use { cursor ->
                cursor.moveToFirst()
                cursor.getInt(0)
            }
        }

    private fun userTables(): List<String> =
        database.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' " +
                "AND name NOT IN ('android_metadata', 'room_master_table', 'sqlite_sequence')",
            null,
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.getString(0))
            }
        }

    /**
     * What the patient can see. Row IDs are set to 0 where Room generates them: SQLite does not
     * reuse them after a delete, so they differ between loads without the data being different.
     */
    private suspend fun snapshot(): List<Any?> {
        val medications = database.medicationDao().observeActive().first()
        val logs: List<DoseLog> = database.doseLogDao()
            .observeBetween(TEST_NOW.minusSeconds(SECONDS_IN_30_DAYS), TEST_NOW)
            .first()
            .map { it.copy(id = 0) }
        val healthEntries: List<HealthEntry> = database.healthEntryDao()
            .observeRecordedSince(TEST_NOW.minusSeconds(SECONDS_IN_30_DAYS))
            .first()
            .map { it.copy(id = 0) }
        val visits = database.visitDao().observeAll().first()
        val items: List<VisitItem> = visits.flatMap { visit ->
            database.visitItemDao().observeForVisit(visit.id).first().map { it.copy(id = 0) }
        }
        return listOf(medications, logs, healthEntries, visits, items)
    }

    private companion object {
        /** Every table the app stores data in. */
        val USER_TABLES = setOf(
            "medications",
            "medication_ingredients",
            "dose_logs",
            "health_entries",
            "visits",
            "visit_items",
        )

        const val SECONDS_IN_30_DAYS = 30L * 24 * 60 * 60

        /** Long enough for Room's change tracking, which runs in the background. */
        const val TIMEOUT_MILLIS = 5_000L
    }
}
