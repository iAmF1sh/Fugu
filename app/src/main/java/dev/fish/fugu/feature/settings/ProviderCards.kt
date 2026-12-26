package dev.fish.fugu.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Add
import com.composables.icons.materialsymbols.rounded.Api
import com.composables.icons.materialsymbols.rounded.Close
import com.composables.icons.materialsymbols.rounded.Code
import com.composables.icons.materialsymbols.rounded.Content_copy
import com.composables.icons.materialsymbols.rounded.Network_check
import com.composables.icons.materialsymbols.rounded.Open_in_new
import com.composables.icons.materialsymbols.rounded.Sync
import dev.fish.fugu.R
import dev.fish.fugu.ui.components.spinWhile
import dev.fish.fugu.data.settings.ApiFormat
import dev.fish.fugu.data.settings.HeaderEntry
import dev.fish.fugu.data.settings.ProviderKey
import dev.fish.fugu.data.settings.ProviderProfile
import dev.fish.fugu.ui.components.FormField
import dev.fish.fugu.ui.components.OptionDropdown
import dev.fish.fugu.ui.text.UiText
import dev.fish.fugu.ui.text.asString

@Composable
internal fun FormatCard(
    formats: List<ApiFormat>,
    selected: ApiFormat,
    hint: String?,
    onSelect: (ApiFormat) -> Unit,
    shape: Shape,
    subscription: Boolean = false,
    onSubscription: (() -> Unit)? = null,
    openCode: Boolean = false,
    onOpenCode: (() -> Unit)? = null,
) {
    val current = when {
        subscription -> FormatChoice.ChatGptSubscription
        openCode -> FormatChoice.OpenCode
        else -> FormatChoice.Format(selected)
    }
    SettingCard(
        icon = MaterialSymbols.Rounded.Api,
        title = stringResource(R.string.provider_format),
        summary = hint,
        shape = shape,
        indentBelow = false,
        below = {
            OptionDropdown(
                label = stringResource(R.string.provider_format),
                options = apiFormatOptions(formats, withSpecials = onSubscription != null || onOpenCode != null),
                selected = current,
                onSelect = { choice ->
                    when (choice) {
                        FormatChoice.ChatGptSubscription -> onSubscription?.invoke()
                        FormatChoice.OpenCode -> onOpenCode?.invoke()
                        is FormatChoice.Format -> onSelect(choice.format)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        },
    )
}

@Composable
internal fun EndpointCard(
    name: String,
    onName: (String) -> Unit,
    baseUrl: String,
    onBaseUrl: (String) -> Unit,
    baseUrlError: UiText?,
    defaultBaseUrl: String,
    keys: List<ProviderKey>,
    onPrimaryKey: (String) -> Unit,
    onExtraKey: (ProviderKey, String) -> Unit,
    onRemoveKey: (ProviderKey) -> Unit,
    onAddKey: (() -> Unit)?,
    canAddKey: Boolean,
    shape: Shape,
    showEndpoint: Boolean = true,
) {
    FieldsCard(shape) {
        FormField(
            value = name,
            onValueChange = onName,
            label = stringResource(R.string.provider_name),
            modifier = Modifier.fillMaxWidth(),
        )
        if (!showEndpoint) return@FieldsCard
        FormField(
            value = baseUrl,
            onValueChange = onBaseUrl,
            label = stringResource(R.string.provider_base_url),
            placeholder = defaultBaseUrl,
            isError = baseUrlError != null,
            supportingText = baseUrlError?.asString(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        SecretField(value = keys.firstOrNull()?.value.orEmpty(), onValueChange = onPrimaryKey, label = stringResource(R.string.provider_api_key))
        keys.drop(1).forEach { key ->
            KeyField(
                value = key.value,
                onValueChange = { onExtraKey(key, it) },
                label = stringResource(R.string.provider_api_key_extra),
                onRemove = { onRemoveKey(key) },
            )
        }
        if (onAddKey != null && keys.size < ProviderProfile.MAX_KEYS) {
            AddKeyHint(enabled = canAddKey, onClick = onAddKey)
        }
    }
}

/** A quiet "+" with a line of grey text, matching how the app spells out hints elsewhere. */
@Composable
private fun AddKeyHint(enabled: Boolean, onClick: () -> Unit) {
    val tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DISABLED_ALPHA)
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(vertical = HINT_PADDING),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HINT_GAP),
    ) {
        Icon(MaterialSymbols.Rounded.Add, contentDescription = null, tint = tint, modifier = Modifier.size(HINT_ICON_SIZE))
        Text(
            text = stringResource(R.string.provider_api_key_add),
            style = MaterialTheme.typography.bodySmall,
            color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DISABLED_ALPHA),
        )
    }
}

@Composable
private fun KeyField(value: String, onValueChange: (String) -> Unit, label: String, onRemove: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KEY_GAP)) {
        SecretField(value, onValueChange, label, Modifier.weight(1f))
        IconButton(onClick = onRemove) {
            Icon(
                MaterialSymbols.Rounded.Close,
                contentDescription = stringResource(R.string.provider_api_key_remove),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private const val DISABLED_ALPHA = 0.38f

@Composable
internal fun CopyFromChatCard(providers: List<ProviderProfile>, onCopy: (ProviderProfile) -> Unit, shape: Shape) {
    SettingCard(
        icon = MaterialSymbols.Rounded.Content_copy,
        title = stringResource(R.string.voice_provider_copy_from_chat),
        summary = stringResource(R.string.voice_provider_copy_summary),
        shape = shape,
        indentBelow = false,
        below = {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                providers.forEach { source -> SuggestionChip(onClick = { onCopy(source) }, label = { Text(source.name) }) }
            }
        },
    )
}

internal fun CardGroupScope.headersCard(headers: List<HeaderEntry>, expanded: Boolean, onToggle: () -> Unit, onChange: (List<HeaderEntry>) -> Unit) {
    foldCard(
        icon = MaterialSymbols.Rounded.Code,
        title = R.string.provider_section_headers,
        expanded = expanded,
        onToggle = onToggle,
        summary = { if (headers.isEmpty()) stringResource(R.string.provider_headers_none) else pluralStringResource(R.plurals.provider_headers_count, headers.size, headers.size) },
    ) { HeaderEditor(headers, onChange) }
}

@Composable
internal fun TestCard(
    title: String,
    summary: String,
    summaryColor: Color?,
    running: Boolean,
    enabled: Boolean,
    onTest: () -> Unit,
    shape: Shape,
) {
    SettingCard(
        icon = MaterialSymbols.Rounded.Network_check,
        title = title,
        summary = summary,
        summaryColor = summaryColor,
        shape = shape,
        onClick = onTest.takeIf { enabled && !running },
        trailing = {
            Icon(MaterialSymbols.Rounded.Sync, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.spinWhile(running))
        },
    )
}

@Composable
internal fun LinkCard(icon: ImageVector, title: String, summary: String, onClick: () -> Unit, shape: Shape) {
    SettingCard(
        icon = icon,
        title = title,
        summary = summary,
        shape = shape,
        onClick = onClick,
        trailing = { Icon(MaterialSymbols.Rounded.Open_in_new, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
    )
}

private val HINT_ICON_SIZE = 18.dp
private val HINT_GAP = 8.dp
private val HINT_PADDING = 4.dp
private val KEY_GAP = 4.dp
