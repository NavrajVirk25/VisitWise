package ca.kpu.visitwise

import android.content.Context
import ca.kpu.visitwise.data.local.VisitWiseDatabase
import ca.kpu.visitwise.data.repository.MedicationRepository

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

    /** The single [MedicationRepository], shared by every medication screen. */
    val medicationRepository: MedicationRepository by lazy {
        MedicationRepository(database.medicationDao())
    }
}
