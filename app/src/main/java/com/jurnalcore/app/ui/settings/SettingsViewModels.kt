package com.jurnalcore.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jurnalcore.ai.AiSettingsStore
import com.jurnalcore.ai.VoiceAction
import com.jurnalcore.ai.VoiceCommandController
import com.jurnalcore.ai.VoiceEvent
import com.jurnalcore.domain.ai.AiOrchestrator
import com.jurnalcore.domain.model.AiMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val settings: AiSettingsStore,
    private val ai: AiOrchestrator
) : ViewModel() {

    val mode: StateFlow<AiMode> = ai.mode

    private val _apiKey = MutableStateFlow(settings.apiKey)
    val apiKey: StateFlow<String> = _apiKey.asStateFlow()

    private val _model = MutableStateFlow(settings.model)
    val model: StateFlow<String> = _model.asStateFlow()

    private val _saved = MutableStateFlow(false)
    val saved: StateFlow<Boolean> = _saved.asStateFlow()

    fun setMode(mode: AiMode) = ai.setMode(mode)

    fun setApiKey(value: String) {
        _apiKey.value = value
        _saved.value = false
    }

    fun setModel(value: String) {
        _model.value = value
        _saved.value = false
    }

    fun save() {
        settings.apiKey = _apiKey.value
        settings.model = _model.value
        _saved.value = true
    }
}

data class VoiceUiState(val listening: Boolean = false, val text: String = "")

class VoiceViewModel(private val controller: VoiceCommandController) : ViewModel() {

    private val _state = MutableStateFlow(VoiceUiState())
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    private val _actions = MutableSharedFlow<VoiceAction>(extraBufferCapacity = 8)
    val actions: SharedFlow<VoiceAction> = _actions.asSharedFlow()

    private var job: Job? = null

    fun start() {
        if (!controller.isAvailable()) {
            report("Speech recognition is not available on this device")
            return
        }
        job?.cancel()
        job = viewModelScope.launch {
            controller.listen().collect { event ->
                when (event) {
                    VoiceEvent.Listening -> _state.value = VoiceUiState(listening = true, text = "")
                    is VoiceEvent.Partial -> _state.value = VoiceUiState(listening = true, text = event.text)
                    is VoiceEvent.Result -> {
                        _state.value = VoiceUiState(listening = false, text = "\"${event.transcript}\"")
                        _actions.emit(event.action)
                    }
                    is VoiceEvent.Error -> _state.value = VoiceUiState(listening = false, text = event.message)
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        _state.value = VoiceUiState()
    }

    fun report(message: String) {
        _state.value = VoiceUiState(listening = false, text = message)
    }
}
