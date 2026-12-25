package dev.fish.fugu.data.updates

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import dev.fish.fugu.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

sealed interface UpdateDownload {
    data object Idle : UpdateDownload
    data class Running(val version: String, val percent: Int?) : UpdateDownload
    data class Failed(val version: String) : UpdateDownload
    data class Ready(val version: String, val file: File) : UpdateDownload
}

class UpdateDownloader(private val context: Context, private val scope: CoroutineScope, private val installedVersion: String) {
    private val manager = context.getSystemService(DownloadManager::class.java)
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _state = MutableStateFlow<UpdateDownload>(UpdateDownload.Idle)
    val state: StateFlow<UpdateDownload> = _state.asStateFlow()
    private var tracking: Job? = null

    init {
        resume()
    }

    fun start(offer: UpdateStatus.Available) {
        offer.apkUrl?.let { enqueue(offer.version, it) }
    }

    fun retry() {
        val version = prefs.getString(KEY_VERSION, null) ?: return
        val url = prefs.getString(KEY_URL, null) ?: return
        enqueue(version, url)
    }

    fun close() {
        tracking?.cancel()
        forget()
        _state.value = UpdateDownload.Idle
    }

    fun install(file: File) {
        val intent = if (context.packageManager.canRequestPackageInstalls()) {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, APK_MIME).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else {
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())
        }
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun enqueue(version: String, url: String) {
        tracking?.cancel()
        forget()
        fileFor(version).delete()
        val request = DownloadManager.Request(url.toUri())
            .setTitle(context.getString(R.string.app_name))
            .setDescription(version)
            .setMimeType(APK_MIME)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, DIRECTORY, fileName(version))
        val id = manager.enqueue(request)
        prefs.edit().putLong(KEY_ID, id).putString(KEY_VERSION, version).putString(KEY_URL, url).apply()
        track(id, version)
    }

    private fun resume() {
        val id = prefs.getLong(KEY_ID, NO_ID)
        val version = prefs.getString(KEY_VERSION, null)
        val stored = version?.let(AppVersion::parse)
        val installed = AppVersion.parse(installedVersion)
        if (id == NO_ID || version == null || stored == null || (installed != null && stored <= installed)) {
            forget()
            return
        }
        _state.value = UpdateDownload.Running(version, null)
        track(id, version)
    }

    private fun track(id: Long, version: String) {
        tracking?.cancel()
        tracking = scope.launch {
            while (true) {
                val next = query(id, version)
                _state.value = next
                if (next !is UpdateDownload.Running) break
                delay(POLL_MS)
            }
        }
    }

    private fun query(id: Long, version: String): UpdateDownload {
        manager.query(DownloadManager.Query().setFilterById(id))?.use { cursor ->
            if (!cursor.moveToFirst()) return UpdateDownload.Failed(version)
            return when (cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                DownloadManager.STATUS_SUCCESSFUL -> UpdateDownload.Ready(version, fileFor(version))
                DownloadManager.STATUS_FAILED -> UpdateDownload.Failed(version)
                else -> {
                    val total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                    val done = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                    UpdateDownload.Running(version, if (total > 0) (done * PERCENT / total).toInt() else null)
                }
            }
        }
        return UpdateDownload.Failed(version)
    }

    private fun forget() {
        prefs.getLong(KEY_ID, NO_ID).takeIf { it != NO_ID }?.let { manager.remove(it) }
        prefs.edit().clear().apply()
    }

    private fun fileName(version: String) = "fugu-$version.apk"

    private fun fileFor(version: String) = File(context.getExternalFilesDir(DIRECTORY), fileName(version))

    private companion object {
        const val PREFS = "update_download"
        const val KEY_ID = "id"
        const val KEY_VERSION = "version"
        const val KEY_URL = "url"
        const val NO_ID = -1L
        const val DIRECTORY = "updates"
        const val APK_MIME = "application/vnd.android.package-archive"
        const val POLL_MS = 500L
        const val PERCENT = 100
    }
}
