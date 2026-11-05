package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.data.local.Medication
import ca.kpu.visitwise.data.local.MedicationDao
import kotlinx.coroutines.flow.Flow

/**
 * The one place ViewModels go to read and change medications. For now it only passes calls on
 * to Room; later it will also combine Room with the Health Canada lookup.
 *
 * @param medicationDao Room access to the `medications` table.
 */
class MedicationRepository(private val medicationDao: MedicationDao) {

    /** Medications the patient still takes, sorted by name. Emits again after every change. */
    fun observeActive(): Flow<List<Medication>> = medicationDao.observeActive()

    /** Saves a new [medication] and returns its row ID. */
    suspend fun add(medication: Medication): Long = medicationDao.insert(medication)

    /**
     * Marks [medication] as no longer taken. The row is kept, not deleted, so its dose history
     * stays available for visit preparation.
     */
    suspend fun stop(medication: Medication) {
        medicationDao.update(medication.copy(active = false))
    }

    /** Permanently deletes [medication], together with its ingredients and dose logs. */
    suspend fun delete(medication: Medication) {
        medicationDao.delete(medication)
    }
}
