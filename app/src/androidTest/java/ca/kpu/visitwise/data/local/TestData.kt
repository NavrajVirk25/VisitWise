package ca.kpu.visitwise.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import ca.kpu.visitwise.medications.baseIngredientName
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** Fixed point in time so test results never depend on when the tests run. */
val TEST_NOW: Instant = Instant.parse("2026-10-26T12:00:00Z")

/** Fixed "today" matching [TEST_NOW]. */
val TEST_TODAY: LocalDate = LocalDate.of(2026, 10, 26)

/**
 * Builds a database that lives only in memory, so each test starts empty and nothing is
 * written to the device.
 */
fun createInMemoryDatabase(): VisitWiseDatabase =
    Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(),
        VisitWiseDatabase::class.java,
    ).build()

/** A medication with typical values; tests only pass the fields they care about. */
fun testMedication(name: String, active: Boolean = true): Medication =
    Medication(
        name = name,
        doseAmount = 1.0,
        doseUnit = "tablet",
        dosesPerDay = 2,
        doseTimes = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
        startDate = TEST_TODAY,
        active = active,
        createdAt = TEST_NOW,
    )

/**
 * An ingredient built from its Health Canada name, the same way the app will build one.
 * medicationId is filled in by [MedicationDao.insertWithIngredients].
 */
fun testIngredient(fullName: String): MedicationIngredient =
    MedicationIngredient(
        medicationId = 0,
        baseName = baseIngredientName(fullName),
        fullName = fullName,
    )
