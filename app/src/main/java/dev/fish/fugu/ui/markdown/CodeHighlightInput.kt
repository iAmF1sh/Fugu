package dev.fish.fugu.ui.markdown

/**
 * Prepares the text handed to the syntax highlighter.
 *
 * `dev.snipme:highlights` pairs the n-th opening block-comment marker with the n-th closing one
 * by position, without checking that the closing marker comes after the opening one. Code that
 * contains a closing marker before its matching opening marker therefore yields a reversed phrase
 * range and `AnnotatedString.Builder.addStyle` rejects it with
 * `IllegalArgumentException: Reversed range is not supported`. That exception is thrown in a
 * coroutine on `Dispatchers.Default`, so it takes the whole process down.
 *
 * The sanitiser neutralises only the markers that the highlighter would pair the wrong way round.
 * The result has exactly the same length as the input, so every highlight offset still points at
 * the same character of the original text, and the rendered text itself stays untouched.
 */
internal object CodeHighlightInput {
    fun sanitize(code: String): String {
        if (!code.contains(OPEN) || !code.contains(CLOSE)) return code

        var chars: CharArray? = null
        while (true) {
            val text = chars?.concatToString() ?: code
            val brokenClose = firstBrokenClose(text) ?: return text
            if (chars == null) chars = code.toCharArray()
            // A space cannot start or end a comment marker, so blanking the marker removes it
            // from the highlighter's view without shifting any index.
            chars[brokenClose] = ' '
            chars[brokenClose + 1] = ' '
        }
    }

    /** Index of the first closing marker that the highlighter would turn into a reversed range. */
    private fun firstBrokenClose(code: String): Int? {
        val opens = indicesOf(code, OPEN)
        val closes = indicesOf(code, CLOSE)
        for (i in 0 until minOf(opens.size, closes.size)) {
            if (closes[i] < opens[i]) return closes[i]
        }
        return null
    }

    private fun indicesOf(code: String, marker: String): List<Int> {
        val indices = ArrayList<Int>()
        var index = code.indexOf(marker)
        while (index >= 0) {
            indices.add(index)
            index = code.indexOf(marker, index + marker.length)
        }
        return indices
    }

    private const val OPEN = "/*"
    private const val CLOSE = "*/"
}