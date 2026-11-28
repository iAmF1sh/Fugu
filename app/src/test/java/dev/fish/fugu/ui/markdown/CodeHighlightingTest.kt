package dev.fish.fugu.ui.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CodeHighlightingTest {
    @Before
    fun clearCache() = CodeHighlighting.clearCache()

    private val kotlinSample = """
        fun main() {
            /* a block comment */
            println("hello")
        }
    """.trimIndent()

    private val buggyCompute: (String, String?, Boolean) -> List<HighlightToken> = { code, _, _ ->
        listOf(
            HighlightToken(start = -3, end = 4),
            HighlightToken(start = 5, end = 5),
            HighlightToken(start = 6, end = 2),
            HighlightToken(start = 0, end = code.length + 1),
            HighlightToken(start = 0, end = 4, color = 0xFF0000),
        )
    }

    @Test
    fun `a broken block comment does not throw and keeps the text verbatim`() {
        val code = """
            text before
            ```
            closing */ marker first, then /* opening
            ```
        """.trimIndent()

        val tokens = CodeHighlighting.tokens(code, "kotlin", darkTheme = false) { _, _, _ -> emptyList() }
        val text = highlightedText(code, tokens)

        assertEquals(code, text.text)
    }

    @Test
    fun `ranges that would be rejected are dropped before they reach the text builder`() {
        val tokens = CodeHighlighting.tokens(kotlinSample, "kotlin", darkTheme = false, compute = buggyCompute)

        assertEquals(listOf(HighlightToken(start = 0, end = 4, color = 0xFF0000)), tokens)
    }

    @Test
    fun `an invalid range can never break rendering`() {
        val text = highlightedText(kotlinSample, buggyCompute(kotlinSample, "kotlin", false))

        assertEquals(kotlinSample, text.text)
    }

    @Test
    fun `a failing highlighter degrades to plain text`() {
        val tokens = CodeHighlighting.safeTokens(kotlinSample, "kotlin", darkTheme = true) { _, _, _ ->
            throw IllegalArgumentException("Reversed range is not supported")
        }

        assertTrue(tokens.isEmpty())
        assertEquals(kotlinSample, highlightedText(kotlinSample, tokens).text)
    }

    @Test
    fun `highlighting the same block twice is answered from the cache`() {
        var calls = 0
        val compute: (String, String?, Boolean) -> List<HighlightToken> = { _, _, _ ->
            calls++
            listOf(HighlightToken(start = 0, end = 3, bold = true))
        }

        val first = CodeHighlighting.tokens(kotlinSample, "kotlin", darkTheme = true, compute = compute)
        val second = CodeHighlighting.tokens(kotlinSample, "kotlin", darkTheme = true, compute = compute)

        assertTrue("expected the cached instance", first === second)
        assertEquals("cache miss", 1, calls)
    }

    @Test
    fun `the theme and the language are part of the cache key`() {
        val light = CodeHighlighting.tokens(kotlinSample, "kotlin", darkTheme = false) { _, _, _ ->
            listOf(HighlightToken(start = 0, end = 1, bold = true))
        }
        val dark = CodeHighlighting.tokens(kotlinSample, "kotlin", darkTheme = true) { _, _, _ ->
            listOf(HighlightToken(start = 0, end = 2, bold = true))
        }

        assertEquals(1, light.single().end)
        assertEquals(2, dark.single().end)
    }
}