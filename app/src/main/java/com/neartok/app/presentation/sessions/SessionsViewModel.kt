package com.neartok.app.presentation.sessions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neartok.app.data.session.SessionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SessionsUiState(
    val busy: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val exportedToken: String? = null,
)

@HiltViewModel
class SessionsViewModel @Inject constructor(
    private val sessionManager: SessionManager,
) : ViewModel() {

    val sessions = sessionManager.sessions
    val activeSession = sessionManager.activeSession

    private val _state = MutableStateFlow(SessionsUiState())
    val state: StateFlow<SessionsUiState> = _state.asStateFlow()

    fun switchTo(id: String) {
        viewModelScope.launch {
            sessionManager.switchTo(id)
            _state.value = _state.value.copy(message = "Активный аккаунт переключён")
        }
    }

    fun remove(id: String) {
        viewModelScope.launch {
            sessionManager.remove(id)
            _state.value = _state.value.copy(message = "Сессия удалена")
        }
    }

    fun export(id: String, passphrase: String) {
        _state.value = _state.value.copy(busy = true, error = null)
        viewModelScope.launch {
            sessionManager.exportSession(id, passphrase)
                .onSuccess { token ->
                    _state.value = SessionsUiState(exportedToken = token)
                }
                .onFailure { error ->
                    _state.value = SessionsUiState(error = error.message ?: "Ошибка экспорта")
                }
        }
    }

    fun import(token: String, passphrase: String) {
        _state.value = SessionsUiState(busy = true)
        viewModelScope.launch {
            sessionManager.importSession(token, passphrase)
                .onSuccess { session ->
                    _state.value = SessionsUiState(message = "Импортирован ${session.label}")
                }
                .onFailure { error ->
                    _state.value = SessionsUiState(error = error.message ?: "Ошибка импорта")
                }
        }
    }

    /**
     * Ручной импорт кук из заголовка `Cookie:` — запасной путь, если WebView
     * не смог поймать sessionid. Формат: `key=value; key2=value2`.
     */
    fun importCookies(header: String) {
        val cookies = SessionManager.cookiesFromHeader(header)
        if (cookies["sessionid"].isNullOrBlank() && cookies["sessionid_ss"].isNullOrBlank()) {
            _state.value = SessionsUiState(
                error = "В куках нет sessionid. Скопируйте заголовок Cookie целиком из браузера.",
            )
            return
        }
        _state.value = SessionsUiState(busy = true)
        viewModelScope.launch {
            sessionManager.addFromCookies(cookies)
                .onSuccess { session ->
                    _state.value = SessionsUiState(message = "Добавлен ${session.label}")
                }
                .onFailure { error ->
                    _state.value = SessionsUiState(error = error.message ?: "Не удалось добавить куки")
                }
        }
    }

    fun clearExportedToken() {
        _state.value = _state.value.copy(exportedToken = null)
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null, error = null)
    }
}

data class LoginUiState(
    val loading: Boolean = true,
    val saving: Boolean = false,
    val done: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val sessionManager: SessionManager,
) : ViewModel() {

    private val _state = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    fun onPageLoading(loading: Boolean) {
        _state.value = _state.value.copy(loading = loading)
    }

    fun onCookies(cookies: Map<String, String>) {
        val current = _state.value
        if (current.saving || current.done) return
        if (cookies["sessionid"].isNullOrBlank() && cookies["sessionid_ss"].isNullOrBlank()) return
        _state.value = current.copy(saving = true, error = null)
        viewModelScope.launch {
            sessionManager.addFromCookies(cookies)
                .onSuccess { _state.value = LoginUiState(loading = false, done = true) }
                .onFailure { error ->
                    _state.value = LoginUiState(
                        loading = false,
                        error = error.message ?: "Не удалось сохранить сессию",
                    )
                }
        }
    }

    fun retry() {
        _state.value = LoginUiState()
    }
}
