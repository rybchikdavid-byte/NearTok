package com.neartok.app.data.plugin

import app.cash.quickjs.QuickJs
import com.neartok.app.core.plugin.NearTokPlugin
import com.neartok.app.core.plugin.PluginHost
import dalvik.system.DexClassLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

internal data class HookOutput(
    val result: String?,
    val logs: List<String>,
    val storage: Map<String, String>,
)

internal interface PluginRuntime {
    suspend fun call(hook: String, payloadJson: String): HookOutput
    fun close()
}

@Serializable
private data class JsEnvelope(
    val result: JsonElement? = null,
    val logs: List<String> = emptyList(),
    val storage: Map<String, String> = emptyMap(),
)

/**
 * JavaScript-плагин на QuickJS.
 *
 * ABI намеренно строковый: JS получает payload как JSON-строку и возвращает
 * JSON-строку. Это исключает гонки и не требует Java-мостов.
 *
 * Пример плагина:
 *   near.registerHook("feed_item", function (json) {
 *       var item = JSON.parse(json);
 *       item.description = item.description + " #NearTok";
 *       return JSON.stringify(item);
 *   });
 */
internal class JsPluginRuntime(
    scriptFile: File,
    initialStorage: Map<String, String>,
    private val json: Json,
) : PluginRuntime {

    private val mutex = Mutex()
    private var quickJs: QuickJs? = null
    private val storage = initialStorage.toMutableMap()

    init {
        val runtime = QuickJs.create()
        runtime.evaluate(PRELUDE)
        runtime.evaluate("__near_storage = ${json.encodeToString(storage.toMap())};")
        runtime.evaluate(scriptFile.readText())
        quickJs = runtime
    }

    override suspend fun call(hook: String, payloadJson: String): HookOutput =
        withContext(Dispatchers.Default) {
            mutex.withLock {
                val runtime = quickJs ?: return@withLock HookOutput(null, listOf("QuickJS не запущен"), storage.toMap())
                val hookLiteral = json.encodeToString(hook)
                val payloadLiteral = json.encodeToString(payloadJson)
                val raw = runCatching {
                    runtime.evaluate("__near_call($hookLiteral, $payloadLiteral)") as? String
                }.getOrElse { error ->
                    return@withLock HookOutput(
                        null,
                        listOf("JS error: ${error.message}"),
                        storage.toMap(),
                    )
                } ?: return@withLock HookOutput(null, listOf("Пустой ответ QuickJS"), storage.toMap())

                val envelope = runCatching {
                    json.decodeFromString(JsEnvelope.serializer(), raw)
                }.getOrNull() ?: return@withLock HookOutput(
                    null,
                    listOf("Некорректный конверт JS: ${raw.take(200)}"),
                    storage.toMap(),
                )

                if (envelope.storage.isNotEmpty()) {
                    storage.clear()
                    storage.putAll(envelope.storage)
                }
                HookOutput(envelope.result.toResultString(), envelope.logs, storage.toMap())
            }
        }

    override fun close() {
        runCatching { quickJs?.close() }
        quickJs = null
    }

    private fun JsonElement?.toResultString(): String? = when (this) {
        null, JsonNull -> null
        is JsonPrimitive -> content
        else -> toString()
    }

    private companion object {
        val PRELUDE = """
            var __near_logs = [];
            var __near_storage = {};
            var __near_hooks = {};
            var near = {
              log: function (m) { __near_logs.push(String(m)); },
              storage: {
                get: function (k, d) {
                  if (Object.prototype.hasOwnProperty.call(__near_storage, k)) return __near_storage[k];
                  return (d === undefined) ? null : d;
                },
                set: function (k, v) { __near_storage[String(k)] = String(v); },
                remove: function (k) { delete __near_storage[String(k)]; }
              },
              registerHook: function (name, fn) { __near_hooks[String(name)] = fn; },
              on: function (name, fn) { __near_hooks[String(name)] = fn; }
            };
            function __near_call(name, payloadJson) {
              __near_logs = [];
              var fn = __near_hooks[name];
              var out = null;
              if (typeof fn === 'function') {
                try { out = fn(payloadJson); }
                catch (e) { __near_logs.push('JS error: ' + e); }
              }
              return JSON.stringify({
                result: (out === undefined ? null : out),
                logs: __near_logs,
                storage: __near_storage
              });
            }
        """.trimIndent()
    }
}

/**
 * DEX-плагин: отдельный DexClassLoader на плагин и изолированный host.
 * Интерфейс NearTokPlugin остаётся в classloader приложения, поэтому
 * плагин видит только его и стандартную библиотеку.
 */
internal class DexPluginRuntime(
    dexFile: File,
    optimizedDir: File,
    mainClass: String,
    private val host: MapPluginHost,
    private val json: Json,
) : PluginRuntime {

    private val mutex = Mutex()
    private val logs = mutableListOf<String>()
    private val loader = DexClassLoader(
        dexFile.absolutePath,
        optimizedDir.absolutePath,
        null,
        NearTokPlugin::class.java.classLoader,
    )
    private val plugin: NearTokPlugin = loader.loadClass(mainClass)
        .getDeclaredConstructor()
        .newInstance() as NearTokPlugin

    init {
        plugin.onLoad(host)
    }

    override suspend fun call(hook: String, payloadJson: String): HookOutput =
        withContext(Dispatchers.Default) {
            mutex.withLock {
                synchronized(logs) { logs.clear() }
                val result = runCatching { plugin.onHook(hook, payloadJson) }
                val collected = synchronized(logs) { logs.toList() }
                if (result.isFailure) {
                    HookOutput(
                        null,
                        collected + "DEX error: ${result.exceptionOrNull()?.message}",
                        host.snapshot(),
                    )
                } else {
                    HookOutput(result.getOrNull(), collected, host.snapshot())
                }
            }
        }

    override fun close() {
        runCatching { plugin.onUnload() }
    }
}

internal class MapPluginHost(
    override val pluginId: String,
    private val version: String,
    private val storage: MutableMap<String, String>,
    private val logger: (String) -> Unit,
) : PluginHost {
    override fun log(message: String) = logger(message)
    override fun appVersion(): String = version
    override fun storageGet(key: String): String? = storage[key]
    override fun storagePut(key: String, value: String) {
        storage[key] = value
    }

    override fun storageRemove(key: String) {
        storage.remove(key)
    }

    fun snapshot(): Map<String, String> = storage.toMap()
}
