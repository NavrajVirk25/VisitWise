package ca.kpu.visitwise.data.repository

import androidx.room.withTransaction
import ca.kpu.visitwise.data.local.VisitWiseDatabase
import ca.kpu.visitwise.demo.DemoData
import ca.kpu.visitwise.demo.buildDemoData
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.time.Clock

/**
 * Actions that touch everything the app has stored at once. An interface so ProfileViewModel
 * (Remove data) and SettingsViewModel (demo data) can be tested with a fake instead of a
 * real database.
 */
interface AppDataRepository {

    /** Permanently deletes every table and the profile. */
    suspend fun deleteAllData()

    /** Replaces everything stored with the fictional patient from [buildDemoData]. */
    suspend fun loadDemoData()
}

/**
 * Stores and wipes the app's data on this phone, in the Room database and the profile file.
 *
 * Both actions run under NonCancellable. Once started they must finish, even if the patient
 * leaves the screen and its ViewModel is cancelled: stopping halfway through a delete would leave
 * the profile behind after the tables were emptied.
 *
 * @param clock Source of "now" for the demo data; tests pass a fixed clock.
 * @param ioDispatcher Where the work runs. Room's clearAllTables is a blocking call that throws
 * on the main thread.
 */
class LocalAppDataRepository(
    private val database: VisitWiseDatabase,
    private val profileRepository: ProfileRepository,
    private val clock: Clock,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AppDataRepository {

    override suspend fun deleteAllData() {
        withContext(NonCancellable + ioDispatcher) { clearEverything() }
    }

    override suspend fun loadDemoData() {
        withContext(NonCancellable + ioDispatcher) {
            val demoData = buildDemoData(clock)
            // Outside the transaction below, because Room refuses to run clearAllTables in one.
            clearEverything()
            // One transaction, so the screens never see a half-loaded patient.
            database.withTransaction { insertRows(demoData) }
            profileRepository.replace(demoData.profile)
        }
    }

    private suspend fun clearEverything() {
        database.clearAllTables()
        emptyWriteAheadLog()
        profileRepository.clear()
    }

    /**
     * SQLite first writes changes to a separate "-wal" file. clearAllTables empties the database
     * file but leaves that one at full size, with the deleted details still readable inside it,
     * so it is cut down to nothing here. The pragma answers with a row, so it must be a query.
     */
    private fun emptyWriteAheadLog() {
        database.query(TRUNCATE_WRITE_AHEAD_LOG, null).use { it.moveToFirst() }
    }

    private suspend fun insertRows(demoData: DemoData) {
        demoData.medications.forEach { (medication, ingredients) ->
            database.medicationDao().insertWithIngredients(medication, ingredients)
        }
        demoData.doseLogs.forEach { database.doseLogDao().insert(it) }
        demoData.healthEntries.forEach { database.healthEntryDao().insert(it) }
        demoData.visits.forEach { (visit, items) -> database.visitDao().insertWithItems(visit, items) }
    }

    private companion object {
        const val TRUNCATE_WRITE_AHEAD_LOG = "PRAGMA wal_checkpoint(TRUNCATE)"
    }
}
