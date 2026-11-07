package ca.kpu.visitwise.data.drugs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Checks strength formatting, DIN recognition, LIKE escaping and turning rows into DrugInfo. */
class DrugInfoTest {

    @Test
    fun formatStrength_joinsAmountAndUnit() {
        assertEquals("5 MG", formatStrength("5", "MG", "", ""))
    }

    @Test
    fun formatStrength_liquidPerVolume() {
        assertEquals("160 MG / 5 ML", formatStrength("160", "MG", "5", "ML"))
        assertEquals("9 MG / ML", formatStrength("9", "MG", null, "ML"))
    }

    @Test
    fun formatStrength_nothingListed_isNull() {
        assertNull(formatStrength("", " ", null, null))
        assertNull(formatStrength(null, null, "5", "ML"))
    }

    @Test
    fun dinFrom_acceptsTheDinAsPrintedOnTheBox() {
        assertEquals("00878928", dinFrom("00878928"))
        assertEquals("00878928", dinFrom(" DIN 00878928 "))
        assertEquals("00878928", dinFrom("din: 0087 8928"))
    }

    @Test
    fun dinFrom_anythingElse_isNull() {
        assertNull(dinFrom("NORVASC"))
        assertNull(dinFrom("0087892"))
        assertNull(dinFrom("008789281"))
        assertNull(dinFrom("Dinoprostone"))
    }

    @Test
    fun escapeForLike_escapesWildcards() {
        assertEquals("5\\%", escapeForLike("5%"))
        assertEquals("a\\_b", escapeForLike("a_b"))
        assertEquals("a\\\\b", escapeForLike("a\\b"))
        assertEquals("tylenol", escapeForLike("tylenol"))
    }

    @Test
    fun toDrugInfo_keepsIngredientsInHealthCanadasOrder() {
        val info = TestDrugs.coldMedicine.toDrugInfo()

        assertEquals("02039842", info.din)
        assertEquals("ACETAMINOPHEN", info.ingredients.first().name)
        assertEquals(4, info.ingredients.size)
        assertEquals(false, info.fromLiveService)
    }
}
