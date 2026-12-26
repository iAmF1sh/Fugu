package dev.fish.fugu.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Key
import com.composables.icons.materialsymbols.rounded.Verified_user
import dev.fish.fugu.R
import dev.fish.fugu.data.settings.OpenCodeAuth

/**
 * An OpenCode Console account signed in through a device code, the same way a ChatGPT subscription
 * works. There is no anonymous mode: OpenCode only serves free models to its own app.
 */
@Composable
internal fun OpenCodeSignInCard(
    auth: OpenCodeAuth?,
    state: SignInState,
    onSignIn: () -> Unit,
    onCancel: () -> Unit,
    onSignOut: () -> Unit,
    shape: Shape,
) {
    val uriHandler = LocalUriHandler.current
    val account = listOfNotNull(auth?.email?.takeIf { it.isNotBlank() }, auth?.orgName?.takeIf { it.isNotBlank() }).joinToString(" · ")
    when {
        auth?.isSignedIn == true -> SettingCard(
            icon = MaterialSymbols.Rounded.Verified_user,
            title = account.ifBlank { stringResource(R.string.opencode_signed_in) },
            summary = account.takeIf { it.isNotBlank() }?.let { stringResource(R.string.opencode_signed_in) },
            shape = shape,
            trailing = { TextButton(onClick = onSignOut) { Text(stringResource(R.string.opencode_sign_out)) } },
        )
        state is SignInState.Waiting -> SettingCard(
            icon = MaterialSymbols.Rounded.Key,
            title = state.code.userCode,
            summary = stringResource(R.string.opencode_code_hint),
            shape = shape,
            trailing = { TextButton(onClick = onCancel) { Text(stringResource(R.string.opencode_cancel)) } },
            below = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { uriHandler.openUri(state.code.verificationUrl) }) {
                        Text(stringResource(R.string.opencode_open_page))
                    }
                    Text(
                        state.code.verificationUrl,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
        state is SignInState.Requesting -> SettingCard(
            icon = MaterialSymbols.Rounded.Key,
            title = stringResource(R.string.opencode_sign_in_title),
            shape = shape,
            trailing = { LoadingIndicator() },
        )
        else -> SettingCard(
            icon = MaterialSymbols.Rounded.Key,
            title = stringResource(R.string.opencode_sign_in_title),
            summary = (state as? SignInState.Failed)?.let { stringResource(R.string.opencode_sign_in_failed) }
                ?: stringResource(R.string.opencode_sign_in_summary),
            summaryColor = if (state is SignInState.Failed) MaterialTheme.colorScheme.error else null,
            shape = shape,
            onClick = onSignIn,
        )
    }
}
