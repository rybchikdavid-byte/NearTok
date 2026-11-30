package com.neartok.app.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PluginMenuEntry(
    val id: String,
    val title: String,
    val icon: String = "",
    val hook: String = "",
)

@Serializable
data class BipManifest(
    val id: String,
    val name: String,
    val version: String,
    val author: String = "",
    val description: String = "",
    val permissions: List<String> = emptyList(),
    @SerialName("entry_point") val entryPoint: String,
    @SerialName("min_app_version") val minAppVersion: String = "1.0.0",
    val hooks: List<String> = emptyList(),
    /** js | dex */
    val type: String = "js",
    @SerialName("main_class") val mainClass: String? = null,
    val menu: List<PluginMenuEntry> = emptyList(),
    val settings: List<PluginMenuEntry> = emptyList(),
) {
    val isDex: Boolean get() = type.equals("dex", ignoreCase = true)
}

enum class PluginHook(val key: String) {
    NETWORK_REQUEST("network_request"),
    NETWORK_RESPONSE("network_response"),
    FEED_ITEM("feed_item"),
    VIDEO_MENU("video_menu"),
    SETTINGS_ENTRY("settings_entry"),
    COLOR_SCHEME("color_scheme"),
    COMMENT_ITEM("comment_item"),
    DOWNLOAD_URL("download_url"),
    SIGN_REQUEST("sign_request"),
    STARTUP("startup"),
    MESSAGE_RECEIVED("message_received"),
    MESSAGE_DELETED("message_deleted");

    companion object {
        fun fromKey(key: String): PluginHook? = entries.firstOrNull { it.key == key }
    }
}

@Serializable
data class PluginPaletteSpec(
    val name: String = "Plugin palette",
    val primary: Long? = null,
    val onPrimary: Long? = null,
    val secondary: Long? = null,
    val tertiary: Long? = null,
    val background: Long? = null,
    val surface: Long? = null,
    val surfaceVariant: Long? = null,
    val error: Long? = null,
)

data class InstalledPlugin(
    val manifest: BipManifest,
    val enabled: Boolean,
    val dirPath: String,
    val iconPath: String? = null,
    val palette: PluginPaletteSpec? = null,
    val installedAt: Long = 0L,
    val lastError: String? = null,
) {
    val id: String get() = manifest.id
}

data class PluginLogEntry(
    val pluginId: String,
    val level: String,
    val message: String,
    val time: Long = System.currentTimeMillis(),
)

object PluginPermissions {
    const val NETWORK = "network"
    const val FEED = "feed"
    const val UI = "ui"
    const val STORAGE = "storage"
    const val SIGNATURE = "signature"
    const val MESSAGES = "messages"

    val ALL = setOf(NETWORK, FEED, UI, STORAGE, SIGNATURE, MESSAGES)
}
