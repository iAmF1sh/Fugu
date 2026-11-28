package dev.fish.fugu.ui.markdown

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.compose.LocalMarkdownColors
import com.mikepenz.markdown.compose.LocalMarkdownDimens
import com.mikepenz.markdown.compose.LocalMarkdownPadding
import com.mikepenz.markdown.compose.components.MarkdownComponentModel
import com.mikepenz.markdown.compose.elements.MarkdownCodeBackground
import com.mikepenz.markdown.compose.elements.MarkdownCodeBlock
import com.mikepenz.markdown.compose.elements.MarkdownCodeFence
import com.mikepenz.markdown.compose.elements.material.MarkdownBasicText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Drop-in replacements for `com.mikepenz.markdown.compose.elements.highlightedCodeBlock` and
 * `highlightedCodeFence`.
 *
 * The renderer runs `dev.snipme:highlights` inside a coroutine on `Dispatchers.Default`, so a
 * highlighter failure is not catchable from the component and kills the process (see
 * [CodeHighlightInput]). These components compute the highlighting themselves: the work happens
 * off the main thread, every failure falls back to unhighlighted text, and the result is cached.
 */
@Composable
internal fun SafeHighlightedCodeBlock(model: MarkdownComponentModel) {
    MarkdownCodeBlock(model.content, model.node, model.typography.code) { code, language, style ->
        SafeHighlightedCode(code, language, style)
    }
}

@Composable
internal fun SafeHighlightedCodeFence(model: MarkdownComponentModel) {
    MarkdownCodeFence(model.content, model.node, model.typography.code) { code, language, style ->
        SafeHighlightedCode(code, language, style)
    }
}

@Composable
private fun SafeHighlightedCode(code: String, language: String?, style: TextStyle) {
    val darkTheme = isSystemInDarkTheme()
    val inspection = LocalInspectionMode.current
    val tokens by produceState(emptyList<HighlightToken>(), code, language, darkTheme) {
        value = if (inspection) {
            CodeHighlighting.safeTokens(code, language, darkTheme)
        } else {
            withContext(Dispatchers.Default) { CodeHighlighting.safeTokens(code, language, darkTheme) }
        }
    }
    val text = remember(code, tokens) { highlightedText(code, tokens) }

    val colors = LocalMarkdownColors.current
    val dimens = LocalMarkdownDimens.current
    val padding = LocalMarkdownPadding.current
    MarkdownCodeBackground(
        color = colors.codeBackground,
        shape = RoundedCornerShape(dimens.codeBackgroundCornerSize),
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        language = language,
        code = code,
    ) {
        MarkdownBasicText(
            text = text,
            style = style,
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(padding.codeBlock),
        )
    }
}

/** Always shows [code] verbatim; highlight ranges are only decoration and are never trusted. */
internal fun highlightedText(code: String, tokens: List<HighlightToken>): AnnotatedString =
    try {
        buildAnnotatedString {
            append(code)
            tokens.forEach { token ->
                val start = token.start.coerceIn(0, code.length)
                val end = token.end.coerceIn(start, code.length)
                if (end > start) addStyle(token.spanStyle(), start, end)
            }
        }
    } catch (throwable: Throwable) {
        AnnotatedString(code)
    }

private fun HighlightToken.spanStyle(): SpanStyle = when {
    bold -> SpanStyle(fontWeight = FontWeight.Bold)
    color != null -> SpanStyle(color = Color(color).copy(alpha = 1f))
    else -> SpanStyle()
}