package com.neartok.app.presentation.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neartok.app.data.player.VideoPlayerManager
import com.neartok.app.data.plugin.BipPluginEngine
import com.neartok.app.data.prefs.CustomizationStore
import com.neartok.app.data.session.SessionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RootViewModel @Inject constructor(
    customizationStore: CustomizationStore,
    pluginEngine: BipPluginEngine,
    sessionManager: SessionManager,
    val playerManager: VideoPlayerManager,
) : ViewModel() {

    val config = customizationStore.config
    val palettes = pluginEngine.palettes
    val sessions = sessionManager.sessions
    val activeSession = sessionManager.activeSession

    init {
        viewModelScope.launch { pluginEngine.scan() }
    }
}
