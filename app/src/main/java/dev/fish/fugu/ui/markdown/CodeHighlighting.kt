package dev.fish.fugu.ui.markdown

import dev.snipme.highlights.Highlights
import dev.snipme.highlights.model.BoldHighlight
import dev.snipme.highlights.model.ColorHighlight
import dev.snipme.highlights.model.SyntaxLanguage
import dev.snipme.highlights.model.SyntaxThemes

/** One coloured or emphasised range of a highlighted code block. */
internal data class HighlightToken(
    val start: Int,
    val end: Int,
    val color: Int? = null,
    val bold: Boolean = false,
)

/**
 * Computes syntax highlighting for markdown code blocks.
 *
 * The highlighter is fed with [CodeHighlightInput.sanitize]d text, so a broken comment marker
 * cannot produce a reversed range, and every range is validated before it reaches
 * `AnnotatedString.Builder.addStyle`. Results are cached by text, language and theme so that
 * scrolling and recomposition do not re-run the highlighter for the same block.
 */
internal object CodeHighlighting {
    fun tokens(code: String, language: String?, darkTheme: Boolean): List<HighlightToken> =
        tokens(code, language, darkTheme) { text, lang, dark -> compute(text, lang, dark) }

    internal fun tokens(
        code: String,
        language: String?,
        darkTheme: Boolean,
        compute: (String, String?, Boolean) -> List<HighlightToken>,
    ): List<HighlightToken> {
        val key = "$darkTheme\u0000${language ?: ""}\u0000$code"
        synchronized(cache) { cache[key] }?.let { return it }

        val tokens = validRanges(code, compute(code, language, darkTheme))
        synchronized(cache) { cache[key] = tokens }
        return tokens
    }

    /** Same as [tokens], but never throws: highlighting is decoration, not content. */
    fun safeTokens(code: String, language: String?, darkTheme: Boolean): List<HighlightToken> =
        safeTokens(code, language, darkTheme) { text, lang, dark -> compute(text, lang, dark) }

    internal fun safeTokens(
        code: String,
        language: String?,
        darkTheme: Boolean,
        compute: (String, String?, Boolean) -> List<HighlightToken>,
    ): List<HighlightToken> =
        try {
            tokens(code, language, darkTheme, compute)
        } catch (throwable: Throwable) {
            emptyList()
        }

    /**
     * Drops every range that `AnnotatedString.Builder.addStyle` would reject. A wrong range must
     * never reach the text builder: `addStyle` throws on it, and it does so inside a coroutine.
     */
    internal fun validRanges(code: String, tokens: List<HighlightToken>): List<HighlightToken> =
        tokens.filter { token ->
            token.start >= 0 && token.end > token.start && token.end <= code.length
        }

    private fun compute(code: String, language: String?, darkTheme: Boolean): List<HighlightToken> {
        val syntaxLanguage = language?.let { SyntaxLanguage.getByName(it) }
        val text = CodeHighlightInput.sanitize(code)
        val builder = Highlights.Builder().theme(SyntaxThemes.default(darkMode = darkTheme))
        val highlights = builder
            .code(text)
            .let { if (syntaxLanguage != null) it.language(syntaxLanguage) else it }
            .build()
            .getHighlights()

        return highlights.mapNotNull { highlight ->
            when (highlight) {
                is ColorHighlight -> HighlightToken(highlight.location.start, highlight.location.end, color = highlight.rgb)
                is BoldHighlight -> HighlightToken(highlight.location.start, highlight.location.end, bold = true)
            }
        }
    }

    private val cache = object : LinkedHashMap<String, List<HighlightToken>>(CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<HighlightToken>>): Boolean =
            size > CACHE_ENTRIES
    }

    /** Test hook: the cache is process wide, so tests must not see each other's entries. */
    internal fun clearCache() = synchronized(cache) { cache.clear() }

    private const val CACHE_ENTRIES = 64
}