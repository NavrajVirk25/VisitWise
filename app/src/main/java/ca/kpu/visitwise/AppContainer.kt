package ca.kpu.visitwise

import android.content.Context
import ca.kpu.visitwise.data.local.VisitWiseDatabase
import ca.kpu.visitwise.data.repository.DoseRepository
import ca.kpu.visitwise.data.repository.HealthRepository
import ca.kpu.visitwise.data.repository.MedicationRepository
import ca.kpu.visitwise.data.repository.VisitRepository
import java.time.Clock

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

    /** The single [MedicationRepository], shared by every medication screen. */
    val medicationRepository: MedicationRepository by lazy {
        MedicationRepository(database.medicationDao())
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
}
