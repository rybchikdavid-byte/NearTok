package com.neartok.app.data.plugin

import android.content.Context
import android.net.Uri
import com.neartok.app.core.di.AppVersion
import com.neartok.app.core.di.ApplicationScope
import com.neartok.app.core.model.BipManifest
import com.neartok.app.core.model.InstalledPlugin
import com.neartok.app.core.model.PluginHook
import com.neartok.app.core.model.PluginLogEntry
import com.neartok.app.core.model.PluginMenuEntry
import com.neartok.app.core.model.PluginPaletteSpec
import com.neartok.app.core.model.PluginPermissions
import com.neartok.app.core.model.VideoPost
import com.neartok.app.core.util.compareVersions
import com.neartok.app.core.util.isSafeZipEntry
import com.neartok.app.core.util.parseArgbColor
import com.neartok.app.core.util.safeResolve
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton

/**
 * NearTok Plugin Engine (.bip).
 *
 * .bip — обычный ZIP:
 *   manifest.json
 *   main.js | classes.dex
 *   assets/theme.json, assets/icon.png, ...
 *
 * Установка проверяет manifest, запрещает path traversal, ограничивает
 * распакованный размер и запускает каждый плагин в своём runtime
 * (QuickJS или отдельный DexClassLoader).
 */
@Singleton
class BipPluginEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json,
    private val appVersion: AppVersion,
    @ApplicationScope scope: CoroutineScope,
) {
    private val root = File(context.filesDir, "plugins").apply { mkdirs() }
    private val statePrefs = context.getSharedPreferences("neartok_plugins_state", Context.MODE_PRIVATE)

    private val _plugins = MutableStateFlow<List<InstalledPlugin>>(emptyList())
    val plugins: StateFlow<List<InstalledPlugin>> = _plugins.asStateFlow()

    private val _logs = MutableStateFlow<List<PluginLogEntry>>(emptyList())
    val logs: StateFlow<List<PluginLogEntry>> = _logs.asStateFlow()

    private val _palettes = MutableStateFlow<Map<String, PluginPaletteSpec>>(emptyMap())
    val palettes: StateFlow<Map<String, PluginPaletteSpec>> = _palettes.asStateFlow()

    private val runtimes = ConcurrentHashMap<String, PluginRuntime>()
    private val installMutex = Mutex()

    init {
        scope.launch {
            scan()
            dispatch(PluginHook.STARTUP, "{}")
        }
    }

    // ------------------------------------------------------------------
    // Сканирование и установка
    // ------------------------------------------------------------------

    suspend fun scan() = withContext(Dispatchers.IO) {
        val found = mutableListOf<InstalledPlugin>()
        val paletteMap = mutableMapOf<String, PluginPaletteSpec>()

        root.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.forEach { dir ->
                val manifestFile = File(dir, "manifest.json")
                if (!manifestFile.isFile) return@forEach
                val manifest = runCatching {
                    json.decodeFromString(BipManifest.serializer(), manifestFile.readText())
                }.getOrNull() ?: return@forEach

                val palette = readPalette(File(dir, "assets/theme.json"))
                if (palette != null) paletteMap[manifest.id] = palette
                val icon = findIcon(dir)

                found += InstalledPlugin(
                    manifest = manifest,
                    enabled = statePrefs.getBoolean(enabledKey(manifest.id), true),
                    dirPath = dir.absolutePath,
                    iconPath = icon?.absolutePath,
                    palette = palette,
                    installedAt = dir.lastModified(),
                )
            }

        _plugins.value = found.sortedBy { it.manifest.name.lowercase() }
        _palettes.value = paletteMap
        applyColorSchemeHooks(found)
    }

    suspend fun install(uri: Uri): Result<InstalledPlugin> = withContext(Dispatchers.IO) {
        runCatching {
            val cacheDir = File(context.cacheDir, "bip_import").apply { mkdirs() }
            val temp = File(cacheDir, "import_${System.currentTimeMillis()}.bip")
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                } ?: error("Не удалось открыть .bip")

                installFile(temp).getOrThrow()
            } finally {
                temp.delete()
            }
        }
    }

    suspend fun installFile(file: File): Result<InstalledPlugin> = withContext(Dispatchers.IO) {
        installMutex.withLock {
            runCatching {
                if (!file.isFile || file.length() == 0L) error("Файл .bip пуст")
                if (file.length() > MAX_PACKAGE_BYTES) error("Пакет больше 64 МБ")

                val staging = File(root, ".staging_${System.currentTimeMillis()}")
                try {
                    val manifest = ZipFile(file).use { zip ->
                        val parsed = readManifest(zip)
                        validateManifest(parsed)
                        extract(zip, parsed, staging)
                        parsed
                    }

                    val target = File(root, manifest.id)
                    closeRuntime(manifest.id)
                    if (target.exists() && !target.deleteRecursively()) {
                        error("Не удалось заменить старую версию плагина")
                    }
                    if (!staging.renameTo(target)) {
                        staging.copyRecursively(target, overwrite = true)
                        staging.deleteRecursively()
                    }

                    statePrefs.edit().putBoolean(enabledKey(manifest.id), true).apply()
                    scan()

                    _plugins.value.firstOrNull { it.manifest.id == manifest.id }
                        ?: error("Плагин установлен, но не найден при сканировании")
                } finally {
                    if (staging.exists()) staging.deleteRecursively()
                }
            }
        }
    }

    suspend fun setEnabled(id: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        statePrefs.edit().putBoolean(enabledKey(id), enabled).apply()
        if (!enabled) closeRuntime(id)
        _plugins.value = _plugins.value.map {
            if (it.id == id) it.copy(enabled = enabled) else it
        }
    }

    suspend fun uninstall(id: String) = withContext(Dispatchers.IO) {
        closeRuntime(id)
        File(root, id).deleteRecursively()
        statePrefs.edit().remove(enabledKey(id)).apply()
        _logs.value = _logs.value.filterNot { it.pluginId == id }
        scan()
    }

    // ------------------------------------------------------------------
    // Хуки
    // ------------------------------------------------------------------

    /**
     * Прогоняет payload через все включённые плагины, подписанные на хук.
     * Возвращает изменённый JSON или null, если никто ничего не изменил.
     */
    suspend fun dispatch(hook: PluginHook, payloadJson: String): String? {
        val snapshot = _plugins.value.filter { it.enabled }
        var current = payloadJson
        var changed = false

        for (plugin in snapshot) {
            if (!isAllowed(plugin, hook)) continue
            if (plugin.manifest.hooks.isNotEmpty() && hook.key !in plugin.manifest.hooks) continue

            val result = callPlugin(plugin, hook, current) ?: continue
            current = result
            changed = true
        }
        return if (changed) current else null
    }

    /**
     * VIDEO_MENU: пункты из manifest.menu плюс всё, что плагины вернут в
     * формате {"items":[{"id","title","icon"}]} или массивом.
     */
    suspend fun videoMenu(video: VideoPost): List<PluginMenuEntry> {
        val payload = json.encodeToString(VideoPost.serializer(), video)
        val entries = mutableListOf<PluginMenuEntry>()

        for (plugin in _plugins.value.filter { it.enabled }) {
            if (!isAllowed(plugin, PluginHook.VIDEO_MENU)) continue
            val subscribed = plugin.manifest.hooks.isEmpty() ||
                PluginHook.VIDEO_MENU.key in plugin.manifest.hooks
            if (!subscribed) continue

            plugin.manifest.menu.forEach { entry ->
                entries += entry.copy(
                    id = "${plugin.id}:${entry.id}",
                    title = entry.title.ifBlank { entry.id },
                    hook = entry.hook.ifBlank { PluginHook.VIDEO_MENU.key },
                )
            }

            val result = callPlugin(plugin, PluginHook.VIDEO_MENU, payload) ?: continue
            entries += parseMenuEntries(plugin.id, result)
        }
        return entries.distinctBy { it.id }
    }

    /** Выполняет пункт меню видео; возвращает сообщение плагина, если оно есть. */
    suspend fun runMenuAction(entry: PluginMenuEntry, video: VideoPost): String? {
        val owner = entry.id.substringBefore(':')
        val plugin = _plugins.value.firstOrNull { it.id == owner && it.enabled } ?: return null
        val action = entry.id.substringAfter(':', entry.id)
        val hook = PluginHook.fromKey(entry.hook) ?: PluginHook.VIDEO_MENU
        if (!isAllowed(plugin, hook)) return null

        val payload = buildJsonObject {
            put("action", action)
            put("video", json.encodeToJsonElement(VideoPost.serializer(), video))
        }.toString()

        val result = callPlugin(plugin, hook, payload) ?: return null
        return messageFrom(result)
    }

    /** SETTINGS_ENTRY: пользователь нажал пункт настроек плагина. */
    suspend fun runSettingsEntry(pluginId: String, entryId: String): String? {
        val plugin = _plugins.value.firstOrNull { it.id == pluginId && it.enabled } ?: return null
        if (!isAllowed(plugin, PluginHook.SETTINGS_ENTRY)) return null
        val payload = buildJsonObject { put("action", entryId) }.toString()
        val result = callPlugin(plugin, PluginHook.SETTINGS_ENTRY, payload) ?: return null
        return messageFrom(result) ?: "Готово"
    }

    /** DOWNLOAD_URL: плагин может подменить прямую ссылку перед загрузкой. */
    suspend fun overrideDownloadUrl(videoId: String, kind: String, url: String): String {
        if (url.isBlank()) return url
        val payload = buildJsonObject {
            put("videoId", videoId)
            put("kind", kind)
            put("url", url)
        }.toString()
        val result = dispatch(PluginHook.DOWNLOAD_URL, payload) ?: return url
        return runCatching {
            json.parseToJsonElement(result).jsonObject["url"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()?.takeIf { it.startsWith("http") } ?: url
    }

    fun logsFor(pluginId: String): List<PluginLogEntry> =
        _logs.value.filter { it.pluginId == pluginId }

    fun clearLogs(pluginId: String? = null) {
        _logs.value = if (pluginId == null) emptyList()
        else _logs.value.filterNot { it.pluginId == pluginId }
    }

    fun paletteFor(pluginId: String): PluginPaletteSpec? = _palettes.value[pluginId]

    fun log(pluginId: String, level: String, message: String) {
        val entry = PluginLogEntry(
            pluginId = pluginId,
            level = level,
            message = message.take(MAX_LOG_MESSAGE),
        )
        _logs.value = (_logs.value + entry).takeLast(MAX_LOG_ENTRIES)
        runCatching {
            val file = File(File(root, pluginId), "plugin.log")
            if (file.length() > MAX_LOG_FILE_BYTES) file.writeText("")
            file.appendText("[${entry.time}] ${entry.level}: ${entry.message}\n")
        }
    }

    // ------------------------------------------------------------------
    // Внутреннее
    // ------------------------------------------------------------------

    private suspend fun callPlugin(
        plugin: InstalledPlugin,
        hook: PluginHook,
        payloadJson: String,
    ): String? {
        val runtime = runtimeFor(plugin) ?: return null
        val output = withTimeoutOrNull(HOOK_TIMEOUT_MS) {
            runCatching { runtime.call(hook.key, payloadJson) }.getOrElse { error ->
                log(plugin.id, "error", "Хук ${hook.key}: ${error.message}")
                null
            }
        } ?: return null

        output.logs.forEach { message -> log(plugin.id, "info", message) }
        if (output.storage.isNotEmpty()) saveStorage(plugin.id, output.storage)
        return output.result?.takeIf { it.isNotBlank() && it != "null" }
    }

    private fun parseMenuEntries(pluginId: String, raw: String): List<PluginMenuEntry> {
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: return emptyList()
        val array = when (root) {
            is JsonArray -> root
            is JsonObject -> (root["items"] ?: root["menu"]) as? JsonArray
            else -> null
        } ?: return emptyList()

        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            PluginMenuEntry(
                id = "$pluginId:$id",
                title = obj["title"]?.jsonPrimitive?.contentOrNull?.take(80) ?: id,
                icon = obj["icon"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                hook = obj["hook"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            )
        }
    }

    private fun messageFrom(raw: String): String? = runCatching {
        val obj = json.parseToJsonElement(raw).jsonObject
        obj["message"]?.jsonPrimitive?.contentOrNull
            ?: obj["toast"]?.jsonPrimitive?.contentOrNull
    }.getOrNull()?.takeIf { it.isNotBlank() }

    /**
     * COLOR_SCHEME: каждый включённый плагин может переопределить палитру,
     * которую отдал assets/theme.json, вернув JSON PluginPaletteSpec.
     */
    private suspend fun applyColorSchemeHooks(plugins: List<InstalledPlugin>) {
        var palettes = _palettes.value
        var updated = _plugins.value

        for (plugin in plugins) {
            if (!plugin.enabled) continue
            if (plugin.manifest.hooks.isEmpty() ||
                PluginHook.COLOR_SCHEME.key !in plugin.manifest.hooks
            ) continue

            val base = palettes[plugin.id] ?: PluginPaletteSpec()
            val payload = json.encodeToString(PluginPaletteSpec.serializer(), base)
            val result = callPlugin(plugin, PluginHook.COLOR_SCHEME, payload) ?: continue
            val spec = runCatching {
                json.decodeFromString(PluginPaletteSpec.serializer(), result)
            }.getOrNull() ?: continue

            palettes = palettes + (plugin.id to spec)
            updated = updated.map { if (it.id == plugin.id) it.copy(palette = spec) else it }
        }

        _palettes.value = palettes
        _plugins.value = updated
    }

    private fun readManifest(zip: ZipFile): BipManifest {
        val entry = zip.getEntry("manifest.json") ?: error("В .bip нет manifest.json")
        if (entry.size > MAX_MANIFEST_BYTES) error("manifest.json больше 256 КБ")
        val text = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
        return runCatching {
            json.decodeFromString(BipManifest.serializer(), text)
        }.getOrElse { error("manifest.json: ${it.message}") }
    }

    private fun validateManifest(manifest: BipManifest) {
        if (!ID_REGEX.matches(manifest.id)) {
            error("id должен состоять из a-z, 0-9, точки, дефиса или _ (3–64 символа)")
        }
        if (manifest.name.isBlank()) error("Пустое имя плагина")
        if (!VERSION_REGEX.matches(manifest.version)) error("Некорректная версия: ${manifest.version}")
        if (compareVersions(appVersion.name, manifest.minAppVersion) < 0) {
            error("Нужен NearTok ${manifest.minAppVersion} или новее")
        }
        if (!isSafeZipEntry(manifest.entryPoint)) error("Некорректный entry_point")
        val unknownPermissions = manifest.permissions.filterNot { it in PluginPermissions.ALL }
        if (unknownPermissions.isNotEmpty()) {
            error("Неизвестные разрешения: ${unknownPermissions.joinToString()}")
        }
        val type = manifest.type.lowercase()
        if (type != "js" && type != "dex") error("type должен быть js или dex")
        if (type == "dex") {
            if (manifest.mainClass.isNullOrBlank()) error("Для dex-плагина нужен main_class")
            if (!manifest.entryPoint.endsWith(".dex")) error("entry_point dex-плагина должен быть .dex")
        }
        val unknownHooks = manifest.hooks.filter { PluginHook.fromKey(it) == null }
        if (unknownHooks.isNotEmpty()) error("Неизвестные хуки: ${unknownHooks.joinToString()}")
    }

    private fun extract(zip: ZipFile, manifest: BipManifest, staging: File) {
        val entries = zip.entries().asSequence().toList()
        if (entries.size > MAX_ENTRIES) error("Слишком много файлов в пакете")

        var total = 0L
        entries.forEach { entry ->
            if (!isSafeZipEntry(entry.name)) error("Небезопасный путь: ${entry.name}")
            if (!entry.isDirectory) total += entry.size.coerceAtLeast(0L)
        }
        if (total > MAX_UNPACKED_BYTES) error("Распакованный размер больше 128 МБ")

        val entryPoint = entries.firstOrNull { !it.isDirectory && it.name == manifest.entryPoint }
            ?: error("В пакете нет entry_point: ${manifest.entryPoint}")
        if (entryPoint.size > MAX_ENTRY_BYTES) error("Код плагина больше 16 МБ")

        staging.mkdirs()
        entries.forEach { entry ->
            val target = safeResolve(staging, entry.name)
            if (entry.isDirectory) {
                target.mkdirs()
                return@forEach
            }
            target.parentFile?.mkdirs()
            zip.getInputStream(entry).use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        }
    }

    private fun runtimeFor(plugin: InstalledPlugin): PluginRuntime? {
        runtimes[plugin.id]?.let { return it }
        return synchronized(runtimes) {
            runtimes[plugin.id] ?: runCatching {
                val dir = File(plugin.dirPath)
                val storage = loadStorage(dir)
                val runtime: PluginRuntime = if (plugin.manifest.isDex) {
                    val dex = File(dir, plugin.manifest.entryPoint)
                    val optimized = File(context.codeCacheDir, "bip_${plugin.id}").apply { mkdirs() }
                    val host = MapPluginHost(
                        pluginId = plugin.id,
                        version = appVersion.name,
                        storage = storage.toMutableMap(),
                        logger = { message -> log(plugin.id, "info", message) },
                    )
                    DexPluginRuntime(
                        dexFile = dex,
                        optimizedDir = optimized,
                        mainClass = plugin.manifest.mainClass!!,
                        host = host,
                        json = json,
                    )
                } else {
                    JsPluginRuntime(File(dir, plugin.manifest.entryPoint), storage, json)
                }
                runtimes[plugin.id] = runtime
                runtime
            }.getOrElse { error ->
                log(plugin.id, "error", "Запуск не удался: ${error.message}")
                null
            }
        }
    }

    private fun closeRuntime(id: String) {
        runtimes.remove(id)?.let { runtime -> runCatching { runtime.close() } }
    }

    private fun isAllowed(plugin: InstalledPlugin, hook: PluginHook): Boolean = when (hook) {
        PluginHook.NETWORK_REQUEST, PluginHook.NETWORK_RESPONSE ->
            PluginPermissions.NETWORK in plugin.manifest.permissions

        PluginHook.SIGN_REQUEST ->
            PluginPermissions.SIGNATURE in plugin.manifest.permissions

        PluginHook.FEED_ITEM, PluginHook.COMMENT_ITEM, PluginHook.DOWNLOAD_URL ->
            PluginPermissions.FEED in plugin.manifest.permissions

        PluginHook.VIDEO_MENU, PluginHook.SETTINGS_ENTRY, PluginHook.COLOR_SCHEME ->
            PluginPermissions.UI in plugin.manifest.permissions

        PluginHook.MESSAGE_RECEIVED, PluginHook.MESSAGE_DELETED ->
            PluginPermissions.MESSAGES in plugin.manifest.permissions

        else -> true
    }

    private fun loadStorage(dir: File): Map<String, String> {
        val file = File(dir, "storage.json")
        if (!file.isFile) return emptyMap()
        return runCatching {
            json.decodeFromString(STRING_MAP_SERIALIZER, file.readText())
        }.getOrDefault(emptyMap())
    }

    private fun saveStorage(id: String, storage: Map<String, String>) {
        runCatching {
            val dir = File(root, id).apply { mkdirs() }
            File(dir, "storage.json").writeText(json.encodeToString(STRING_MAP_SERIALIZER, storage))
        }
    }

    private fun readPalette(file: File): PluginPaletteSpec? {
        if (!file.isFile || file.length() > MAX_THEME_BYTES) return null
        return runCatching {
            val obj = json.parseToJsonElement(file.readText()).jsonObject
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: "Plugin palette"
            val colors = obj["colors"]?.jsonObject ?: obj

            fun color(key: String): Long? =
                parseArgbColor(colors[key]?.jsonPrimitive?.contentOrNull)

            PluginPaletteSpec(
                name = name,
                primary = color("primary"),
                onPrimary = color("onPrimary") ?: color("on_primary"),
                secondary = color("secondary"),
                tertiary = color("tertiary"),
                background = color("background"),
                surface = color("surface"),
                surfaceVariant = color("surfaceVariant") ?: color("surface_variant"),
                error = color("error"),
            ).takeIf {
                it.primary != null || it.secondary != null || it.tertiary != null ||
                    it.background != null || it.surface != null
            }
        }.getOrNull()
    }

    private fun findIcon(dir: File): File? = listOf(
        "assets/icon.png",
        "assets/icon.jpg",
        "assets/icon.webp",
        "icon.png",
        "icon.jpg",
    ).map { File(dir, it) }.firstOrNull { it.isFile }

    private fun enabledKey(id: String) = "enabled_$id"

    private companion object {
        const val MAX_PACKAGE_BYTES = 64L * 1024 * 1024
        const val MAX_UNPACKED_BYTES = 128L * 1024 * 1024
        const val MAX_ENTRY_BYTES = 16L * 1024 * 1024
        const val MAX_MANIFEST_BYTES = 256L * 1024
        const val MAX_THEME_BYTES = 64L * 1024
        const val MAX_ENTRIES = 2_000
        const val MAX_LOG_ENTRIES = 500
        const val MAX_LOG_MESSAGE = 2_000
        const val MAX_LOG_FILE_BYTES = 256L * 1024
        const val HOOK_TIMEOUT_MS = 3_000L

        val ID_REGEX = Regex("^[a-z0-9][a-z0-9._-]{2,63}$")
        val VERSION_REGEX = Regex("^\\d+(\\.\\d+){0,3}([-+][A-Za-z0-9._-]+)?$")
        val STRING_MAP_SERIALIZER = MapSerializer(String.serializer(), String.serializer())
    }
}
