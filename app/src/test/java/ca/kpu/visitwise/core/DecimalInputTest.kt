package ca.kpu.visitwise.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Checks how [parseDecimalInput] reads numbers typed into a form. */
class DecimalInputTest {

    @Test
    fun commaDecimalSeparator_isAccepted() {
        assertEquals(2.5, parseDecimalInput(" 2,5 ")!!, 0.0)
    }

    @Test
    fun infinity_isNotANumberInput() {
        assertNull(parseDecimalInput("Infinity"))
    }

    @Test
    fun text_isNotANumberInput() {
        assertNull(parseDecimalInput("abc"))
    }
}
