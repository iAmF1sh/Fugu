package dev.fish.fugu.feature.settings

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Download
import dev.fish.fugu.App
import dev.fish.fugu.R
import dev.fish.fugu.data.backup.ExportOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalDate

internal class Exporter(
    val busy: Boolean,
    val start: (String, ExportOptions) -> Unit,
    val run: (suspend () -> Unit, String?) -> Unit,
)

@Composable
internal fun rememberExporter(): Exporter {
    val context = LocalContext.current
    val backup = (context.applicationContext as App).container.backup
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<ExportOptions?>(null) }
    var busy by remember { mutableStateOf(false) }

    val run: (suspend () -> Unit, String?) -> Unit = { work, done ->
        scope.launch {
            busy = true
            try {
                work()
                done?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, context.getString(R.string.backup_failed, e.message.orEmpty()), Toast.LENGTH_LONG).show()
            } finally {
                busy = false
            }
        }
    }

    val saved = context.getString(R.string.backup_saved)
    val onPicked = { uri: Uri? ->
        val options = pending
        pending = null
        if (uri != null && options != null) {
            run(
                {
                    val stream = context.contentResolver.openOutputStream(uri) ?: throw IOException("Could not write the file")
                    stream.use { backup.export(options, it) }
                },
                saved,
            )
        }
    }
    val jsonExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json"), onPicked)
    val zipExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip"), onPicked)

    val start: (String, ExportOptions) -> Unit = { name, options ->
        if (!busy) {
            pending = options
            val file = "md3-$name-${LocalDate.now()}"
            if (options.archive) zipExporter.launch("$file.zip") else jsonExporter.launch("$file.json")
        }
    }
    return Exporter(busy, start, run)
}

@Composable
internal fun ExportButton(name: String, options: ExportOptions) {
    val exporter = rememberExporter()
    IconButton(onClick = { exporter.start(name, options) }, enabled = !exporter.busy, shapes = IconButtonDefaults.shapes()) {
        Icon(MaterialSymbols.Rounded.Download, contentDescription = stringResource(R.string.backup_export))
    }
}
