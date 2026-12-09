package com.embel.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The words built from names and counts, the same as on the website and the iPhone app. */
class WordingTest {
    @Test
    fun aCountTakesTheWordThatFitsIt() {
        assertEquals("1 credit", Wording.counted(1, "credit", "credits"))
        assertEquals("0 credits", Wording.counted(0, "credit", "credits"))
        assertEquals("2 credits", Wording.counted(2, "credit", "credits"))
        assertEquals("12,840 credits", Wording.counted(12_840, "credit", "credits"))
    }

    @Test
    fun aShortNameIsQuotedWholeAndALongOneByItsBeginning() {
        assertEquals("Old Harbor Coffee", Wording.shortened("Old Harbor Coffee"))
        assertEquals("Old Harbor Coffee", Wording.shortened("  Old Harbor Coffee \n"))
        val exact = "a".repeat(60)
        assertEquals(exact, Wording.shortened(exact))
        val long = "Aleksandra Wiśniewska-Kowalczyk & Daughters Specialty Coffee Roasters and Bakery of Old Harbor"
        val cut = Wording.shortened(long)
        assertTrue(cut.length <= 60)
        assertTrue(cut.endsWith("…"))
        assertTrue(long.startsWith(cut.dropLast(1)))
        // The cut never leaves a space before the ellipsis.
        assertEquals("abcd…", Wording.shortened("abcd efgh", max = 6))
    }

    @Test
    fun aLongNameIsCutBetweenCharactersNeverInsideOne() {
        // Each face is two code units; a plain `take(59)` would cut the thirtieth in half.
        val faces = "😀".repeat(70)
        assertEquals("😀".repeat(59) + "…", Wording.shortened(faces))
    }
}
