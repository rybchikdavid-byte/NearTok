package com.neartok.app.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neartok.app.core.di.AppVersion
import com.neartok.app.data.messages.MessageArchive
import com.neartok.app.data.plugin.BipPluginEngine
import com.neartok.app.data.prefs.CustomizationStore
import com.neartok.app.data.session.SessionManager
import com.neartok.app.domain.DownloadRepository
import com.neartok.app.presentation.customization.CustomizationConfig
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val customizationStore: CustomizationStore,
    private val downloadRepository: DownloadRepository,
    private val messageArchive: MessageArchive,
    private val sessionManager: SessionManager,
    pluginEngine: BipPluginEngine,
    appVersion: AppVersion,
) : ViewModel() {

    val config = customizationStore.config
    val downloads = downloadRepository.downloads
    val downloadProgress = downloadRepository.progress
    val archivedMessages = messageArchive.messages
    val sessions = sessionManager.sessions
    val plugins = pluginEngine.plugins
    val palettes = pluginEngine.palettes
    val version: String = appVersion.name

    fun update(block: (CustomizationConfig) -> CustomizationConfig) {
        viewModelScope.launch { customizationStore.update(block) }
    }

    fun reset() {
        viewModelScope.launch { customizationStore.reset() }
    }

    fun clearDownloads() {
        viewModelScope.launch { downloadRepository.clearHistory() }
    }

    fun clearArchive() {
        messageArchive.clear()
    }

    fun deleteArchived(id: String) {
        messageArchive.delete(id)
    }
}
