package dev.fish.fugu.assistant

sealed interface ScreenCapture {
    class Image(val jpeg: ByteArray) : ScreenCapture

    data class Failed(val reason: String) : ScreenCapture
}
