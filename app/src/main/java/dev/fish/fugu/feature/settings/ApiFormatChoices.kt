package dev.fish.fugu.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.fish.fugu.R
import dev.fish.fugu.data.settings.ApiFormat
import dev.fish.fugu.ui.components.DropdownOption

/** One row of the format picker: a plain wire format or one of the special sign-in modes. */
internal sealed interface FormatChoice {
    data class Format(val format: ApiFormat) : FormatChoice

    data object ChatGptSubscription : FormatChoice

    data object OpenCode : FormatChoice
}

@Composable
internal fun apiFormatOptions(formats: List<ApiFormat>, withSpecials: Boolean): List<DropdownOption<FormatChoice>> {
    val options = formats.map { DropdownOption<FormatChoice>(FormatChoice.Format(it), stringResource(it.label)) }
    if (!withSpecials) return options
    val specials = listOf(
        DropdownOption<FormatChoice>(FormatChoice.ChatGptSubscription, stringResource(R.string.api_format_chatgpt_subscription)),
        DropdownOption<FormatChoice>(FormatChoice.OpenCode, stringResource(R.string.api_format_opencode)),
    )
    val insertAt = options.indexOfFirst { it.value == FormatChoice.Format(ApiFormat.OPENAI_RESPONSES) } + 1
    return options.take(insertAt) + specials + options.drop(insertAt)
}

private val ApiFormat.label: Int
    get() = when (this) {
        ApiFormat.OPENAI -> R.string.api_format_openai
        ApiFormat.OPENAI_RESPONSES -> R.string.api_format_openai_responses
        ApiFormat.ANTHROPIC -> R.string.api_format_anthropic
        ApiFormat.GEMINI -> R.string.api_format_gemini
        ApiFormat.ELEVENLABS -> R.string.api_format_elevenlabs
        ApiFormat.DEEPSEEK -> R.string.api_format_deepseek
    }
