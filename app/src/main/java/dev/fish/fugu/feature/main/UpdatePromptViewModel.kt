package dev.fish.fugu.feature.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.fish.fugu.data.settings.SettingsRepository
import dev.fish.fugu.data.updates.UpdateChecker
import dev.fish.fugu.data.updates.UpdateDownload
import dev.fish.fugu.data.updates.UpdateDownloader
import dev.fish.fugu.data.updates.UpdatePromptPolicy
import dev.fish.fugu.data.updates.UpdateStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class UpdatePromptViewModel(
    private val updates: UpdateChecker,
    private val settings: SettingsRepository,
    private val downloader: UpdateDownloader,
) : ViewModel() {
    private val _offer = MutableStateFlow<UpdateStatus.Available?>(null)
    val offer: StateFlow<UpdateStatus.Available?> = _offer.asStateFlow()

    init {
        viewModelScope.launch {
            if (downloader.state.value !is UpdateDownload.Idle) return@launch
            val interfaceSettings = settings.current().ui
            val now = System.currentTimeMillis()
            if (!UpdatePromptPolicy.shouldCheck(now, interfaceSettings.lastUpdateCheckAt)) return@launch
            val status = updates.check()
            if (status is UpdateStatus.Unreachable) return@launch
            settings.updateInterface { it.copy(lastUpdateCheckAt = now) }
            _offer.value = UpdatePromptPolicy.offerFor(status, interfaceSettings.dismissedUpdateVersion)
        }
    }

    fun install(offer: UpdateStatus.Available) {
        _offer.value = null
        downloader.start(offer)
    }

    fun dismiss() {
        val version = _offer.value?.version ?: return
        _offer.value = null
        viewModelScope.launch { settings.updateInterface { it.copy(dismissedUpdateVersion = version) } }
    }
}
