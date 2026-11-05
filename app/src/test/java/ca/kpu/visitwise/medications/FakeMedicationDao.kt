package ca.kpu.visitwise.medications

import ca.kpu.visitwise.data.local.Medication
import ca.kpu.visitwise.data.local.MedicationDao
import ca.kpu.visitwise.data.local.MedicationIngredient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * In-memory stand-in for Room's [MedicationDao], so ViewModel tests run on the JVM without a
 * database. It behaves like the real DAO for the calls the medication screens make.
 */
class FakeMedicationDao : MedicationDao {

    private val medications = MutableStateFlow<List<Medication>>(emptyList())
    private var nextId = 1L

    /** Every stored medication, active or not, for tests to inspect. */
    val all: List<Medication> get() = medications.value

    override suspend fun insert(medication: Medication): Long {
        val id = nextId++
        medications.update { it + medication.copy(id = id) }
        return id
    }

    override suspend fun insertIngredients(ingredients: List<MedicationIngredient>) = Unit

    override suspend fun update(medication: Medication) {
        medications.update { list -> list.map { if (it.id == medication.id) medication else it } }
    }

    override suspend fun delete(medication: Medication) {
        medications.update { list -> list.filterNot { it.id == medication.id } }
    }

    override fun observeActive(): Flow<List<Medication>> =
        medications.map { list -> list.filter { it.active }.sortedBy { it.name.lowercase() } }
}
