package ca.kpu.visitwise.medications

import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks [baseIngredientName] with the name formats Health Canada uses and with messy input. */
class BaseIngredientNameTest {

    @Test
    fun saltInBrackets_isRemoved() {
        assertEquals("AMLODIPINE", baseIngredientName("AMLODIPINE (AMLODIPINE BESYLATE)"))
    }

    @Test
    fun bracketWithoutSpace_isRemoved() {
        assertEquals("AMLODIPINE", baseIngredientName("AMLODIPINE(AMLODIPINE BESYLATE)"))
    }

    @Test
    fun nameWithoutBrackets_isUnchanged() {
        assertEquals("ACETAMINOPHEN", baseIngredientName("ACETAMINOPHEN"))
    }

    @Test
    fun multiWordNameWithoutBrackets_isKept() {
        assertEquals(
            "DEXTROMETHORPHAN HYDROBROMIDE",
            baseIngredientName("DEXTROMETHORPHAN HYDROBROMIDE"),
        )
    }

    @Test
    fun surroundingSpaces_areTrimmed() {
        assertEquals("ACETAMINOPHEN", baseIngredientName("   ACETAMINOPHEN  "))
    }

    @Test
    fun repeatedInnerSpaces_areCollapsed() {
        assertEquals(
            "VITAMIN D",
            baseIngredientName("  VITAMIN    D   (CHOLECALCIFEROL) "),
        )
    }

    @Test
    fun lowerCase_isUpperCased() {
        assertEquals("METFORMIN", baseIngredientName("metformin (metformin hydrochloride)"))
    }

    @Test
    fun nothingBeforeBracket_keepsWholeName() {
        assertEquals("(UNKNOWN)", baseIngredientName(" (unknown) "))
    }

    @Test
    fun blankName_staysEmpty() {
        assertEquals("", baseIngredientName("   "))
    }
}
