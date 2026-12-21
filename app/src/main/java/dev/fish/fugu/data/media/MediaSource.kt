package dev.fish.fugu.data.media

import dev.fish.fugu.data.files.RemoteImages
import java.io.File

data class MediaSource(val location: String) {
    val file: File? = RemoteImages.localFile(location)

    val isPlayable: Boolean = file != null || location.startsWith("http://") || location.startsWith("https://")
}
