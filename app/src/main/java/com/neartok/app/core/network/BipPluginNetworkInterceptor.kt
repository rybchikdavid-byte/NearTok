package com.neartok.app.core.network

import com.neartok.app.core.model.PluginHook
import com.neartok.app.data.plugin.BipPluginEngine
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Передаёт запросы и ответы активным .bip-плагинам.
 *
 * Формат запроса:  {"method":"GET","url":"...","headers":{...}}
 * Формат ответа:   {"url":"...","headers":{...},"cancel":false}
 * Формат ответа сервера: {"url":"...","code":200,"body":"..."}
 * Плагин может вернуть изменённый JSON или null, чтобы ничего не менять.
 *
 * Тела видео и другие бинарные ответы не буферизуются.
 */
@Singleton
class BipPluginNetworkInterceptor @Inject constructor(
    private val engine: BipPluginEngine,
    private val json: Json,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        var request = original

        val requestPayload = buildJsonObject {
            put("method", original.method)
            put("url", original.url.toString())
            putJsonObject("headers") {
                original.headers.forEach { (name, value) -> put(name, value) }
            }
        }
        val modifiedRequest = dispatch(PluginHook.NETWORK_REQUEST, requestPayload.toString())
        if (modifiedRequest != null) {
            val obj = runCatching { json.parseToJsonElement(modifiedRequest).jsonObject }.getOrNull()
            if (obj != null) {
                if (obj["cancel"]?.jsonPrimitive?.booleanOrNull == true) {
                    return suppressed(original)
                }
                val builder = original.newBuilder()
                obj["url"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
                    ?.toHttpUrlOrNull()
                    ?.let { builder.url(it) }
                obj["headers"]?.jsonObject?.forEach { (name, value) ->
                    value.jsonPrimitive.contentOrNull?.let { builder.header(name, it) }
                }
                request = builder.build()
            }
        }

        val response = chain.proceed(request)
        val body = response.body ?: return response
        val contentType = body.contentType()
        val length = body.contentLength()
        val isText = contentType?.let { it.type == "application" || it.type == "text" } == true
        if (!isText || length < 0L || length > MAX_BODY) return response

        val text = runCatching { response.peekBody(MAX_BODY.toLong() + 1L).string() }.getOrNull() ?: return response
        if (text.length > MAX_BODY) return response

        val responsePayload = buildJsonObject {
            put("url", response.request.url.toString())
            put("code", response.code)
            put("body", text)
        }
        val modified = dispatch(PluginHook.NETWORK_RESPONSE, responsePayload.toString()) ?: return response
        val obj = runCatching { json.parseToJsonElement(modified).jsonObject }.getOrNull() ?: return response
        val newBody = obj["body"]?.jsonPrimitive?.contentOrNull ?: return response
        if (newBody == text) return response

        return response.newBuilder()
            .body(newBody.toResponseBody(contentType))
            .build()
    }

    private fun dispatch(hook: PluginHook, payload: String): String? = runBlocking {
        withTimeoutOrNull(HOOK_TIMEOUT_MS) {
            engine.dispatch(hook, payload)
        }
    }

    private fun suppressed(request: Request): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(204)
        .message("Suppressed by .bip plugin")
        .body("".toResponseBody(null))
        .build()

    private companion object {
        const val MAX_BODY = 512 * 1024
        const val HOOK_TIMEOUT_MS = 2_500L
    }
}
