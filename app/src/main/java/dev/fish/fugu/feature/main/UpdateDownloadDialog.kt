package dev.fish.fugu.feature.main

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.fish.fugu.R
import dev.fish.fugu.data.updates.UpdateDownload
import dev.fish.fugu.data.updates.UpdateDownloader

@Composable
fun UpdateDownloadDialog(downloader: UpdateDownloader) {
    val state by downloader.state.collectAsStateWithLifecycle()
    val download = state
    if (download is UpdateDownload.Idle) return
    val readyFile = (download as? UpdateDownload.Ready)?.file
    LaunchedEffect(readyFile) { readyFile?.let(downloader::install) }
    val closable = download !is UpdateDownload.Running
    AlertDialog(
        onDismissRequest = { if (closable) downloader.close() },
        properties = DialogProperties(dismissOnBackPress = closable, dismissOnClickOutside = closable),
        title = { Text(stringResource(R.string.update_prompt_title)) },
        text = {
            Column {
                when (download) {
                    is UpdateDownload.Running -> {
                        Text(stringResource(R.string.update_downloading, download.version))
                        val modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
                        val percent = download.percent
                        if (percent != null) LinearProgressIndicator(progress = { percent / PERCENT_MAX }, modifier = modifier) else LinearProgressIndicator(modifier)
                    }
                    is UpdateDownload.Failed -> Text(stringResource(R.string.update_failed))
                    is UpdateDownload.Ready -> Text(stringResource(R.string.update_ready, download.version))
                    UpdateDownload.Idle -> Unit
                }
            }
        },
        confirmButton = {
            when (download) {
                is UpdateDownload.Failed -> TextButton(onClick = downloader::retry) { Text(stringResource(R.string.update_retry)) }
                is UpdateDownload.Ready -> TextButton(onClick = { downloader.install(download.file) }) { Text(stringResource(R.string.update_install_now)) }
                else -> Unit
            }
        },
        dismissButton = {
            if (closable) TextButton(onClick = downloader::close) { Text(stringResource(R.string.update_close)) }
        },
    )
}

private const val PERCENT_MAX = 100f
