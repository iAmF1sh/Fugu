package dev.fish.fugu.ui.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeHighlightInputTest {
    private fun opens(code: String) = indicesOf(code, "/*")
    private fun closes(code: String) = indicesOf(code, "*/")

    private fun indicesOf(code: String, marker: String): List<Int> {
        val indices = ArrayList<Int>()
        var index = code.indexOf(marker)
        while (index >= 0) {
            indices.add(index)
            index = code.indexOf(marker, index + marker.length)
        }
        return indices
    }

    /** The highlighter builds a range from every n-th opening to the n-th closing marker. */
    private fun assertNoReversedPairs(code: String) {
        val opens = opens(code)
        val closes = closes(code)
        for (i in 0 until minOf(opens.size, closes.size)) {
            assertTrue("closing marker $i at ${closes[i]} comes before opening marker at ${opens[i]} in <$code>", closes[i] > opens[i])
        }
    }

    @Test
    fun `text without comment markers is returned as is`() {
        val code = "val x = 1\nprintln(x)"

        assertUntouched(code)
    }

    @Test
    fun `a properly closed block comment is left untouched`() {
        assertUntouched("/* leading comment */\nval x = 1\n/* trailing */")
    }

    @Test
    fun `nested markers keep their text because they never reverse a range`() {
        assertUntouched("/* outer /* inner */ still outer */")
    }

    @Test
    fun `a closing marker before the opening one is neutralised`() {
        val code = "a */ b /* c"

        val sanitized = CodeHighlightInput.sanitize(code)

        assertEquals(code.length, sanitized.length)
        assertNoReversedPairs(sanitized)
        assertEquals("a    b /* c", sanitized)
    }

    @Test
    fun `an unmatched closing marker is left alone because it is never paired`() {
        assertUntouched("value = 1 */ value + 1")
    }

    @Test
    fun `an unmatched opening marker is left alone because it never reverses a range`() {
        assertUntouched("value = 1 /* value + 1")
    }

    @Test
    fun `degenerate marker combinations never produce a reversed pair`() {
        val cases = listOf(
            "*/ /*",
            "*/*",
            "/*/",
            "/* /* */",
            "*/ */ /*",
            "/* a */ */ b /* c */",
            "/**/",
            "/*/ */",
            "x */ y */ z /* w */",
        )

        cases.forEach { code ->
            val sanitized = CodeHighlightInput.sanitize(code)

            assertEquals("length changed for <$code>", code.length, sanitized.length)
            assertNoReversedPairs(sanitized)
        }
    }

    private fun assertUntouched(code: String) {
        assertEquals("sanitiser rewrote a valid block", code, CodeHighlightInput.sanitize(code))
    }
}