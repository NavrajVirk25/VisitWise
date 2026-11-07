package ca.kpu.visitwise.medications

import ca.kpu.visitwise.data.drugs.TestDrugs
import ca.kpu.visitwise.data.drugs.toDrugInfo
import ca.kpu.visitwise.data.local.ActiveIngredient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks the allergy and doubled-ingredient rules and how a picked medicine fills the form. */
class MedicineSafetyTest {

    private val novamoxin = TestDrugs.novamoxin.toDrugInfo()
    private val coldMedicine = TestDrugs.coldMedicine.toDrugInfo()

    @Test
    fun allergy_matchesIngredientName_ignoringCaseAndSalt() {
        val matches = allergyMatches("NOVAMOXIN", novamoxin.ingredients.map { it.name }, listOf("Amoxicillin"))

        assertEquals(listOf(AllergyMatch("NOVAMOXIN", "AMOXICILLIN (AMOXICILLIN TRIHYDRATE)", "Amoxicillin")), matches)
    }

    @Test
    fun allergy_partOfAName_matches() {
        val matches = allergyMatches("SEPTRA", listOf("SULFAMETHOXAZOLE"), listOf("sulfa"))

        assertEquals(1, matches.size)
    }

    @Test
    fun allergy_drugClass_isNotRecognised() {
        // A stated limitation: penicillin is a class, and amoxicillin's name does not contain it.
        assertTrue(allergyMatches("NOVAMOXIN", novamoxin.ingredients.map { it.name }, listOf("Penicillin")).isEmpty())
    }

    @Test
    fun allergy_veryShortNames_areIgnored() {
        assertTrue(allergyMatches("NOVAMOXIN", listOf("AMOXICILLIN"), listOf("am", " ", "")).isEmpty())
    }

    @Test
    fun allergy_acrossCurrentMedicines() {
        val active = listOf(
            ActiveIngredient(1, "NORVASC", "AMLODIPINE", "AMLODIPINE (AMLODIPINE BESYLATE)"),
            ActiveIngredient(2, "NOVAMOXIN", "AMOXICILLIN", "AMOXICILLIN (AMOXICILLIN TRIHYDRATE)"),
        )

        assertEquals(listOf("NOVAMOXIN"), allergyMatches(active, listOf("amoxicillin")).map { it.medicationName })
    }

    @Test
    fun sharedIngredient_isFoundByBaseName() {
        val active = listOf(ActiveIngredient(1, "TYLENOL EXTRA STRENGTH", "ACETAMINOPHEN", "ACETAMINOPHEN"))

        assertEquals(
            listOf(SharedIngredient("ACETAMINOPHEN", "TYLENOL EXTRA STRENGTH")),
            sharedIngredients(coldMedicine, active),
        )
    }

    @Test
    fun sharedIngredient_noneWhenNothingInCommon() {
        val active = listOf(ActiveIngredient(1, "NORVASC", "AMLODIPINE", "AMLODIPINE (AMLODIPINE BESYLATE)"))

        assertTrue(sharedIngredients(coldMedicine, active).isEmpty())
    }

    @Test
    fun ingredientsToSave_haveBaseNames() {
        val rows = TestDrugs.norvasc.toDrugInfo().toMedicationIngredients()

        assertEquals("AMLODIPINE", rows.single().baseName)
        assertEquals("AMLODIPINE (AMLODIPINE BESYLATE)", rows.single().fullName)
        assertEquals("5 MG", rows.single().strength)
    }

    @Test
    fun strength_onlyForASingleIngredient() {
        assertEquals("5 MG", strengthFor(TestDrugs.norvasc.toDrugInfo()))
        assertEquals("", strengthFor(coldMedicine))
    }

    @Test
    fun doseUnit_fromForm() {
        assertEquals(DoseUnit.TABLET, doseUnitFor("TABLET (EXTENDED-RELEASE)"))
        assertEquals(DoseUnit.CAPSULE, doseUnitFor("CAPSULE"))
        assertEquals(DoseUnit.MILLILITRE, doseUnitFor("SOLUTION"))
        assertEquals(DoseUnit.DROP, doseUnitFor("DROPS"))
        assertEquals(DoseUnit.PUFF, doseUnitFor("AEROSOL, METERED DOSE"))
        assertNull(doseUnitFor("CREAM"))
        assertNull(doseUnitFor(null))
    }

    @Test
    fun readableIngredientName_dropsSaltAndCapitals() {
        assertEquals("Amlodipine", readableIngredientName("AMLODIPINE (AMLODIPINE BESYLATE)"))
        assertEquals("Chlorpheniramine maleate", readableIngredientName("CHLORPHENIRAMINE MALEATE"))
    }
}
