package ca.kpu.visitwise.medications

import ca.kpu.visitwise.data.local.ActiveIngredient
import ca.kpu.visitwise.data.local.DuplicateIngredient
import ca.kpu.visitwise.data.local.MEDICATION_NAME_SEPARATOR
import ca.kpu.visitwise.data.local.Medication
import ca.kpu.visitwise.data.local.MedicationDao
import ca.kpu.visitwise.data.local.MedicationIngredient
import ca.kpu.visitwise.data.local.MedicationIngredientDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * In-memory stand-in for Room's [MedicationDao] and [MedicationIngredientDao], so ViewModel
 * tests run on the JVM without a database. It behaves like the real DAOs for the calls the
 * screens make; the real SQL is checked by the instrumented tests.
 */
class FakeMedicationDao : MedicationDao, MedicationIngredientDao {

    private val medications = MutableStateFlow<List<Medication>>(emptyList())
    private val ingredients = MutableStateFlow<List<MedicationIngredient>>(emptyList())
    private var nextId = 1L
    private var nextIngredientId = 1L

    /** Every stored medication, active or not, for tests to inspect. */
    val all: List<Medication> get() = medications.value

    /** Every stored ingredient, for tests to inspect. */
    val allIngredients: List<MedicationIngredient> get() = ingredients.value

    override suspend fun insert(medication: Medication): Long {
        val id = nextId++
        medications.update { it + medication.copy(id = id) }
        return id
    }

    override suspend fun insertIngredients(ingredients: List<MedicationIngredient>) {
        this.ingredients.update { stored -> stored + ingredients.map { it.copy(id = nextIngredientId++) } }
    }

    override suspend fun update(medication: Medication) {
        medications.update { list -> list.map { if (it.id == medication.id) medication else it } }
    }

    override suspend fun delete(medication: Medication) {
        medications.update { list -> list.filterNot { it.id == medication.id } }
        ingredients.update { list -> list.filterNot { it.medicationId == medication.id } }
    }

    override suspend fun getById(id: Long): Medication? = medications.value.find { it.id == id }

    override fun observeActive(): Flow<List<Medication>> =
        medications.map { list -> list.filter { it.active }.sortedBy { it.name.lowercase() } }

    override fun observeForMedication(medicationId: Long): Flow<List<MedicationIngredient>> =
        ingredients.map { list -> list.filter { it.medicationId == medicationId } }

    override suspend fun getForMedication(medicationId: Long): List<MedicationIngredient> =
        ingredients.value.filter { it.medicationId == medicationId }

    override fun observeDuplicateIngredients(): Flow<List<DuplicateIngredient>> =
        observeActiveIngredients().map { active ->
            active.groupBy { it.baseName }
                .mapValues { (_, rows) -> rows.distinctBy { it.medicationId } }
                .filterValues { it.size > 1 }
                .toSortedMap()
                .map { (baseName, rows) ->
                    DuplicateIngredient(baseName, rows.joinToString(MEDICATION_NAME_SEPARATOR) { it.medicationName })
                }
        }

    override fun observeActiveIngredients(): Flow<List<ActiveIngredient>> =
        combine(medications, ingredients) { meds, rows ->
            val active = meds.filter { it.active }.associateBy { it.id }
            rows.mapNotNull { row ->
                active[row.medicationId]?.let { ActiveIngredient(it.id, it.name, row.baseName, row.fullName) }
            }.sortedBy { it.medicationName.lowercase() }
        }
}
