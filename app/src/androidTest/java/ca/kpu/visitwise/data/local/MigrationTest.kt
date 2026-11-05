package ca.kpu.visitwise.data.local

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.kpu.visitwise.medications.scheduledDosesFor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.ZoneOffset

/**
 * Checks that updating the app from database version 1 to 2 keeps the user's medications.
 *
 * [MigrationTestHelper] builds a real version 1 database from the exported app/schemas/1.json,
 * then runs the migration and checks the result matches 2.json exactly.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        VisitWiseDatabase::class.java,
    )

    @Test
    fun migrate1To2_keepsMedicationAndSetsCreatedAtToZero() {
        createVersion1WithMedication()

        // Also fails if the migrated tables differ in any way from schema 2.json.
        helper.runMigrationsAndValidate(TEST_DB, 2, true).use { db ->
            db.query("SELECT name, startDate, doseTimes, createdAt FROM medications").use { cursor ->
                assertEquals(1, cursor.count)
                assertTrue(cursor.moveToFirst())
                assertEquals(MEDICATION_NAME, cursor.getString(0))
                assertEquals(TEST_TODAY.toEpochDay(), cursor.getLong(1))
                assertEquals(DOSE_TIMES, cursor.getString(2))
                assertEquals(0L, cursor.getLong(3))
            }
        }
    }

    @Test
    fun migratedMedication_readsBackThroughRoomWithAllItsDoses() = runTest {
        createVersion1WithMedication()

        // Opening the old file with the real database class makes Room run the AutoMigration,
        // exactly as it does when a user updates the app.
        val database = Room.databaseBuilder(
            ApplicationProvider.getApplicationContext(),
            VisitWiseDatabase::class.java,
            TEST_DB,
        ).build()
        helper.closeWhenFinished(database)

        val medication = database.medicationDao().observeActive().first().single()
        assertEquals(Instant.EPOCH, medication.createdAt)
        // createdAt 0 hides no doses, so the start date alone decides, as in version 1.
        assertEquals(2, scheduledDosesFor(medication, TEST_TODAY, ZoneOffset.UTC).size)
    }

    /** Creates [TEST_DB] at version 1, with the columns that version had, holding one medication. */
    private fun createVersion1WithMedication() {
        helper.createDatabase(TEST_DB, 1).use { db ->
            db.execSQL(
                """
                INSERT INTO medications (name, doseAmount, doseUnit, dosesPerDay, doseTimes, startDate, active)
                VALUES (?, 1.0, 'tablet', 2, ?, ?, 1)
                """,
                arrayOf<Any>(MEDICATION_NAME, DOSE_TIMES, TEST_TODAY.toEpochDay()),
            )
        }
    }

    private companion object {
        /** A separate file, so the test never touches the app's real database. */
        const val TEST_DB = "migration-test.db"
        const val MEDICATION_NAME = "METFORMIN"

        /** Dose times as version 1 stores them (see Converters). */
        const val DOSE_TIMES = "08:00,20:00"
    }
}
