package com.neartok.app.presentation.plugins

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neartok.app.core.model.PluginMenuEntry
import com.neartok.app.data.plugin.BipPluginEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PluginsUiState(
    val installing: Boolean = false,
    val message: String? = null,
    val error: String? = null,
)

@HiltViewModel
class PluginsViewModel @Inject constructor(
    private val engine: BipPluginEngine,
) : ViewModel() {

    val plugins = engine.plugins
    val logs = engine.logs

    private val _state = MutableStateFlow(PluginsUiState())
    val state: StateFlow<PluginsUiState> = _state.asStateFlow()

    fun install(uri: Uri) {
        _state.value = _state.value.copy(installing = true, error = null, message = null)
        viewModelScope.launch {
            engine.install(uri)
                .onSuccess { plugin ->
                    _state.value = PluginsUiState(
                        message = "Установлен: ${plugin.manifest.name} ${plugin.manifest.version}",
                    )
                }
                .onFailure { error ->
                    _state.value = PluginsUiState(
                        error = error.message ?: "Не удалось установить плагин",
                    )
                }
        }
    }

    fun setEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch { engine.setEnabled(id, enabled) }
    }

    fun uninstall(id: String) {
        viewModelScope.launch {
            engine.uninstall(id)
            _state.value = PluginsUiState(message = "Плагин удалён")
        }
    }

    fun clearLogs(id: String) = engine.clearLogs(id)

    /** SETTINGS_ENTRY: пункт настроек, объявленный плагином в manifest.settings. */
    fun runSettings(pluginId: String, entry: PluginMenuEntry) {
        viewModelScope.launch {
            val message = runCatching { engine.runSettingsEntry(pluginId, entry.id) }.getOrNull()
            _state.value = _state.value.copy(
                message = message ?: "Настройка «${entry.title}» применена",
                error = null,
            )
        }
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null, error = null)
    }
}
