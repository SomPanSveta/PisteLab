package app.pistelab.android.domain.season

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SeasonCardSupportTest {

    @Test
    fun `formatResortsLine returns null for empty or blank names`() {
        assertNull(SeasonCardSupport.formatResortsLine(emptyList()))
        assertNull(SeasonCardSupport.formatResortsLine(listOf("", "   ")))
    }

    @Test
    fun `formatResortsLine joins up to three distinct names and counts the rest`() {
        assertEquals(
            "Jasná",
            SeasonCardSupport.formatResortsLine(listOf("Jasná"))
        )
        assertEquals(
            "Jasná • Tatranská Lomnica • Chopok",
            SeasonCardSupport.formatResortsLine(
                listOf("Jasná", " Tatranská Lomnica ", "Chopok")
            )
        )
        assertEquals(
            "Jasná • Chopok • Krvavec • +2",
            SeasonCardSupport.formatResortsLine(
                listOf("Jasná", "Chopok", "chopok", "Krvavec", "Platak", "Rogla")
            )
        )
    }

    @Test
    fun `limitBars keeps most recent months in chronological order`() {
        val months = (1..12).toList()
        assertEquals(listOf(5, 6, 7, 8, 9, 10, 11, 12), SeasonCardSupport.limitBars(months))
        assertEquals(listOf(1, 2, 3), SeasonCardSupport.limitBars(listOf(1, 2, 3)))
        assertEquals(listOf(3), SeasonCardSupport.limitBars(listOf(1, 2, 3), maxBars = 0))
    }

    @Test
    fun `barFractions normalises to max and keeps small positive values visible`() {
        assertEquals(emptyList<Float>(), SeasonCardSupport.barFractions(emptyList()))
        assertEquals(listOf(0f, 0f), SeasonCardSupport.barFractions(listOf(0f, -5f)))

        val fractions = SeasonCardSupport.barFractions(listOf(100f, 50f, 0f, 1f, Float.NaN))
        assertEquals(1f, fractions[0], 0.0001f)
        assertEquals(0.5f, fractions[1], 0.0001f)
        assertEquals(0f, fractions[2], 0.0001f)
        assertEquals(0.06f, fractions[3], 0.0001f)
        assertEquals(0f, fractions[4], 0.0001f)
    }
}
