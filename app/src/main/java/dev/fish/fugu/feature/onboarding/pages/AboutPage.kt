package dev.fish.fugu.feature.onboarding.pages

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.fish.fugu.R
import dev.fish.fugu.feature.onboarding.PageScaffold
import dev.fish.fugu.feature.onboarding.reveal
import dev.fish.fugu.feature.onboarding.sims.AskScene

@Composable
fun AboutPage() {
    PageScaffold(
        title = stringResource(R.string.onboarding_about_title),
        body = stringResource(R.string.onboarding_about_body),
    ) {
        AskScene(Modifier.reveal(2))
    }
}
