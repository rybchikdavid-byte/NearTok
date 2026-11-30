package com.neartok.app.data.messages

import android.content.Context
import com.neartok.app.core.di.ApplicationScope
import com.neartok.app.core.model.ArchivedMessage
import com.neartok.app.core.model.PluginHook
import com.neartok.app.data.plugin.BipPluginEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Архив личных сообщений.
 *
 * Перехватывает ответы /im/-эндпоинтов до того, как TikTok пришлёт событие
 * удаления, и хранит копию на устройстве. Если сообщение позже приходит
 * с флагом recalled/deleted — помечается, но не стирается.
 */
@Singleton
class MessageArchive @Inject constructor(
    @ApplicationContext context: Context,
    private val json: Json,
    @ApplicationScope private val scope: CoroutineScope,
    private val pluginEngine: BipPluginEngine,
) {
    private val file = File(context.filesDir, "message_archive.json")
    private val serializer = ListSerializer(ArchivedMessage.serializer())
    private val lock = Any()

    private val _messages = MutableStateFlow(load())
    val messages: StateFlow<List<ArchivedMessage>> = _messages.asStateFlow()

    /** Разбирает JSON-ответ /im/ и складывает сообщения в архив. */
    fun ingest(path: String, body: String) {
        if (body.isBlank() || body.length > MAX_BODY) return
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return
        val arrays = mutableListOf<JsonArray>()
        listOf("messages", "message_list", "data", "conversation_messages").forEach { key ->
            when (val value = root[key]) {
                is JsonArray -> arrays += value
                is JsonObject -> listOf("messages", "message_list").forEach { nested ->
                    (value[nested] as? JsonArray)?.let { arrays += it }
                }
                else -> Unit
            }
        }
        if (arrays.isEmpty()) return

        val deletedEvent = path.contains("recall") || path.contains("delete")
        arrays.flatten().forEach { element ->
            val obj = element as? JsonObject ?: return@forEach
            val id = obj.string("msg_id", "server_message_id", "id", "message_id") ?: return@forEach
            val recalled = deletedEvent ||
                obj.bool("recalled") || obj.bool("is_recalled") || obj.bool("deleted")
            if (recalled) {
                markDeleted(id)
                return@forEach
            }
            val text = obj.string("content", "text", "message") ?: return@forEach
            val conversationId = obj.string("conversation_id", "cid", "conv_id").orEmpty()
            val message = ArchivedMessage(
                id = id,
                conversationId = conversationId,
                senderId = obj.string("sender", "from_user_id", "uid", "sender_id").orEmpty(),
                senderName = obj.string("sender_nickname", "nickname", "sender_name").orEmpty(),
                text = text,
                receivedAt = normalizeTime(obj.long("create_time", "created_at", "timestamp")),
                rawJson = obj.toString().take(MAX_RAW),
            )
            archive(message)
        }
    }

    fun archive(message: ArchivedMessage) = synchronized(lock) {
        if (_messages.value.any { it.id == message.id }) return
        val updated = (_messages.value + message).sortedByDescending { it.receivedAt }.take(MAX_MESSAGES)
        _messages.value = updated
        persist(updated)
        notifyPlugins(PluginHook.MESSAGE_RECEIVED, message)
    }

    fun markDeleted(id: String) = synchronized(lock) {
        val existing = _messages.value.firstOrNull { it.id == id && !it.recalled } ?: return
        val now = System.currentTimeMillis()
        val deleted = existing.copy(recalled = true, deletedAt = now)
        val updated = _messages.value.map { if (it.id == id) deleted else it }
        _messages.value = updated
        persist(updated)
        notifyPlugins(PluginHook.MESSAGE_DELETED, deleted)
    }

    fun delete(id: String) = synchronized(lock) {
        val updated = _messages.value.filterNot { it.id == id }
        _messages.value = updated
        persist(updated)
    }

    fun clear() = synchronized(lock) {
        _messages.value = emptyList()
        persist(emptyList())
    }

    private fun load(): List<ArchivedMessage> {
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString(serializer, file.readText())
        }.getOrDefault(emptyList())
    }

    private fun persist(messages: List<ArchivedMessage>) {
        runCatching { file.writeText(json.encodeToString(serializer, messages)) }
    }

    private fun JsonObject.string(vararg keys: String): String? {
        keys.forEach { key ->
            val value = this[key]?.jsonPrimitive?.contentOrNull
            if (!value.isNullOrBlank() && value != "null") return value
        }
        return null
    }

    private fun JsonObject.long(vararg keys: String): Long {
        keys.forEach { key ->
            val value = this[key]?.jsonPrimitive?.longOrNull
            if (value != null) return value
        }
        return 0L
    }

    private fun JsonObject.bool(key: String): Boolean =
        this[key]?.jsonPrimitive?.booleanOrNull == true

    private fun normalizeTime(value: Long): Long =
        if (value in 1..9_999_999_999L) value * 1000L else value.takeIf { it > 0 } ?: System.currentTimeMillis()

    private fun notifyPlugins(hook: PluginHook, message: ArchivedMessage) {
        scope.launch {
            runCatching {
                pluginEngine.dispatch(
                    hook,
                    json.encodeToString(ArchivedMessage.serializer(), message),
                )
            }
        }
    }

    private companion object {
        const val MAX_MESSAGES = 2_000
        const val MAX_BODY = 2 * 1024 * 1024
        const val MAX_RAW = 4_000
    }
}
