package com.neartok.app.core.plugin

/**
 * Публичный API для .dex-плагинов NearTok.
 *
 * Плагин компилируется против этого интерфейса и загружается отдельным
 * DexClassLoader. Хост даёт только лог, версию приложения и изолированное
 * key-value хранилище — без доступа к файлам и сессиям.
 */
interface PluginHost {
    val pluginId: String
    fun log(message: String)
    fun appVersion(): String
    fun storageGet(key: String): String?
    fun storagePut(key: String, value: String)
    fun storageRemove(key: String)
}

interface NearTokPlugin {
    fun onLoad(host: PluginHost)
    /** Вернуть изменённый JSON или null. */
    fun onHook(hook: String, payloadJson: String): String?
    fun onUnload()
}
