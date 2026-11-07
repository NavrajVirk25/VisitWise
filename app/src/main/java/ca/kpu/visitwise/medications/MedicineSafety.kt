package ca.kpu.visitwise.medications

import ca.kpu.visitwise.data.drugs.DrugInfo
import ca.kpu.visitwise.data.local.ActiveIngredient
import ca.kpu.visitwise.data.local.MedicationIngredient

/**
 * A medicine ingredient that matches one of the patient's allergies.
 *
 * @property medicationName The medicine, for example "NOVAMOXIN".
 * @property ingredient The matching ingredient as Health Canada lists it.
 * @property allergy The allergy as the patient wrote it, for example "Amoxicillin".
 */
data class AllergyMatch(
    val medicationName: String,
    val ingredient: String,
    val allergy: String,
)

/**
 * An ingredient that a new medicine shares with one the patient already takes, which could mean
 * a double dose (for example acetaminophen in both a pain reliever and a cold medicine).
 *
 * @property ingredient The shared base ingredient, for example "ACETAMINOPHEN".
 * @property otherMedication The medicine already taken that also contains it.
 */
data class SharedIngredient(
    val ingredient: String,
    val otherMedication: String,
)

/**
 * Checks [ingredients] (Health Canada names) of [medicationName] against the patient's
 * [allergies], ignoring case. An allergy matches when its name appears in the ingredient's name,
 * so "sulfa" matches "SULFAMETHOXAZOLE" and "amoxicillin" matches
 * "AMOXICILLIN (AMOXICILLIN TRIHYDRATE)".
 *
 * Names only: an allergy to a drug class is not recognised, so "penicillin" does not match
 * amoxicillin. That needs Health Canada's drug class data, which the app does not have, and the
 * screens say so. Allergies shorter than 3 letters are skipped, since they would match almost
 * anything.
 */
fun allergyMatches(
    medicationName: String,
    ingredients: List<String>,
    allergies: Collection<String>,
): List<AllergyMatch> {
    val usable = allergies.map { it.trim() }.filter { it.length >= MIN_ALLERGY_LENGTH }
    return ingredients.flatMap { ingredient ->
        usable.filter { allergy -> ingredient.contains(allergy, ignoreCase = true) }
            .map { allergy -> AllergyMatch(medicationName, ingredient, allergy) }
    }.distinct()
}

/** [allergyMatches] for every medication in [active], in the same order. */
fun allergyMatches(active: List<ActiveIngredient>, allergies: Collection<String>): List<AllergyMatch> =
    active.flatMap { allergyMatches(it.medicationName, listOf(it.fullName), allergies) }.distinct()

/**
 * The ingredients of [drug] that a medication in [active] also contains, compared by base name,
 * so different salts of the same drug still count as the same ingredient.
 */
fun sharedIngredients(drug: DrugInfo, active: List<ActiveIngredient>): List<SharedIngredient> {
    val newBases = drug.ingredients.map { baseIngredientName(it.name) }.toSet()
    return active
        .filter { it.baseName in newBases }
        .map { SharedIngredient(it.baseName, it.medicationName) }
        .distinct()
}

/**
 * The ingredients of [drug] as rows to save with the new medication. The medicationId is filled
 * in when the medication is inserted.
 */
fun DrugInfo.toMedicationIngredients(): List<MedicationIngredient> =
    ingredients.map { ingredient ->
        MedicationIngredient(
            medicationId = 0,
            baseName = baseIngredientName(ingredient.name),
            fullName = ingredient.name,
            strength = ingredient.strength,
        )
    }

/**
 * The strength to put in the form for [drug]: its one ingredient's strength, such as "5 MG".
 * Blank for a medicine with several ingredients, where one strength would be misleading; the
 * ingredients are listed on the form instead.
 */
fun strengthFor(drug: DrugInfo): String =
    drug.ingredients.singleOrNull()?.strength.orEmpty()

/**
 * The dose unit that suits a pharmaceutical [form] from Health Canada, for example
 * "TABLET (EXTENDED-RELEASE)" gives [DoseUnit.TABLET]. Null when no unit clearly fits, in
 * which case the form keeps whatever unit was chosen.
 */
fun doseUnitFor(form: String?): DoseUnit? {
    val text = form?.uppercase() ?: return null
    return when {
        "TABLET" in text -> DoseUnit.TABLET
        "CAPSULE" in text -> DoseUnit.CAPSULE
        "DROPS" in text -> DoseUnit.DROP
        "AEROSOL" in text || "INHAL" in text -> DoseUnit.PUFF
        "SOLUTION" in text || "SYRUP" in text || "SUSPENSION" in text || "LIQUID" in text ||
            "ELIXIR" in text -> DoseUnit.MILLILITRE
        else -> null
    }
}

/** Allergy names shorter than this are not matched; "an" would otherwise match most drugs. */
private const val MIN_ALLERGY_LENGTH = 3
