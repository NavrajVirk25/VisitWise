package ca.kpu.visitwise.nearby

import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks how distances are rounded for the list. */
class ShortDistanceTest {

    @Test
    fun underAKilometre_isWholeTensOfMetres() {
        assertEquals(ShortDistance.Metres(450), shortDistance(447.0))
        assertEquals(ShortDistance.Metres(0), shortDistance(3.0))
    }

    @Test
    fun fromAKilometre_isKilometresToOneDecimal() {
        assertEquals(ShortDistance.Kilometres(1.2), shortDistance(1_249.0))
        assertEquals(ShortDistance.Kilometres(4.9), shortDistance(4_940.0))
    }

    @Test
    fun justUnderAKilometre_isNotShownAs1000Metres() {
        // 996 m rounds to 1000 m, which reads better as "1.0 km".
        assertEquals(ShortDistance.Kilometres(1.0), shortDistance(996.0))
    }
}
