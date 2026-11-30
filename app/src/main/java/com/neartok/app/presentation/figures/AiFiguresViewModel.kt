package com.neartok.app.presentation.figures

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neartok.app.data.prefs.CustomizationStore
import com.neartok.app.domain.AiFigureRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class FiguresUiState(
    val busy: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val exportedFile: File? = null,
)

@HiltViewModel
class AiFiguresViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: AiFigureRepository,
    private val customizationStore: CustomizationStore,
) : ViewModel() {

    val figures = repository.figures
    val config = customizationStore.config

    private val _state = MutableStateFlow(FiguresUiState())
    val state: StateFlow<FiguresUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch { repository.refresh() }
    }

    fun import(uri: Uri) {
        _state.value = FiguresUiState(busy = true)
        viewModelScope.launch {
            repository.importPackage(uri)
                .onSuccess { figure ->
                    _state.value = FiguresUiState(message = "Импортирована фигура «${figure.name}»")
                }
                .onFailure { error ->
                    _state.value = FiguresUiState(error = error.message ?: "Ошибка импорта")
                }
        }
    }

    fun export(id: String) {
        _state.value = FiguresUiState(busy = true)
        viewModelScope.launch {
            repository.exportPackage(id)
                .onSuccess { file -> _state.value = FiguresUiState(exportedFile = file) }
                .onFailure { error ->
                    _state.value = FiguresUiState(error = error.message ?: "Ошибка экспорта")
                }
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            repository.delete(id)
            _state.value = FiguresUiState(message = "Фигура удалена")
        }
    }

    fun sendToServer(figureId: String, videoUri: Uri, audioUri: Uri?) {
        _state.value = FiguresUiState(busy = true)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "ai_upload").apply { mkdirs() }
                val video = File(dir, "video_${System.currentTimeMillis()}.mp4")
                val audio = audioUri?.let { File(dir, "audio_${System.currentTimeMillis()}.m4a") }
                try {
                    copyUri(videoUri, video)
                    if (audioUri != null && audio != null) copyUri(audioUri, audio)
                    repository.sendToServer(figureId, video, audio)
                } finally {
                    video.delete()
                    audio?.delete()
                }
            }
            result
                .onSuccess { response ->
                    _state.value = FiguresUiState(
                        message = "Сервер ответил: ${response.take(160).ifBlank { "OK" }}",
                    )
                }
                .onFailure { error ->
                    _state.value = FiguresUiState(error = error.message ?: "Ошибка отправки")
                }
        }
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null, error = null)
    }

    fun clearExport() {
        _state.value = _state.value.copy(exportedFile = null)
    }

    fun fileFor(figureId: String, relative: String): File? = repository.fileFor(figureId, relative)

    private fun copyUri(uri: Uri, target: File) {
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: error("Не удалось открыть выбранный файл")
    }
}
