package com.neartok.app.core.network

import com.neartok.app.core.model.PluginHook
import com.neartok.app.core.util.sha256
import com.neartok.app.data.plugin.BipPluginEngine
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

data class SignatureRequest(
    val url: String,
    val method: String,
    val body: ByteArray? = null,
)

/**
 * Чистый интерфейс подписи запросов.
 *
 * Реальные алгоритмы X-Gorgon / X-Argus / X-Ladon закрыты и меняются с версиями
 * TikTok. NearTok не встраивает их: подпись может предоставить .bip-плагин
 * с разрешением "signature" (хук sign_request), а без плагина используется
 * детерминированный fallback, достаточный для демо-ленты и тестов.
 */
interface SignatureProvider {
    fun sign(request: SignatureRequest): Map<String, String>
}

@Singleton
class PluginSignatureProvider @Inject constructor(
    private val engine: BipPluginEngine,
    private val json: Json,
) : SignatureProvider {

    override fun sign(request: SignatureRequest): Map<String, String> {
        val payload = buildJsonObject {
            put("url", request.url)
            put("method", request.method)
        }
        val result = runBlocking {
            withTimeoutOrNull(2_000) {
                engine.dispatch(PluginHook.SIGN_REQUEST, payload.toString())
            }
        } ?: return emptyMap()

        val obj: JsonObject = runCatching {
            json.parseToJsonElement(result).jsonObject
        }.getOrNull() ?: return emptyMap()

        return obj.mapNotNull { (key, value) ->
            value.jsonPrimitive.contentOrNull?.takeIf { it.isNotBlank() }?.let { key to it }
        }.toMap()
    }
}

@Singleton
class FallbackSignatureProvider @Inject constructor() : SignatureProvider {
    override fun sign(request: SignatureRequest): Map<String, String> {
        val timestamp = System.currentTimeMillis() / 1000L
        val digest = "$timestamp|${request.method}|${request.url}".sha256()
        return mapOf(
            "X-Khronos" to timestamp.toString(),
            "X-Gorgon" to "0404b0d3000000000000${digest.take(24)}",
            "X-Argus" to digest,
            "X-Ladon" to digest.take(16),
            "X-Bogus" to digest.take(24),
        )
    }
}

@Singleton
class CompositeSignatureProvider @Inject constructor(
    private val plugins: PluginSignatureProvider,
    private val fallback: FallbackSignatureProvider,
) : SignatureProvider {
    override fun sign(request: SignatureRequest): Map<String, String> {
        val fromPlugins = runCatching { plugins.sign(request) }.getOrDefault(emptyMap())
        return fromPlugins.ifEmpty { fallback.sign(request) }
    }
}

@Singleton
class SignatureInterceptor @Inject constructor(
    private val provider: SignatureProvider,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!shouldSign(request.url.host, request.url.encodedPath)) {
            return chain.proceed(request)
        }
        val headers = provider.sign(SignatureRequest(request.url.toString(), request.method))
        if (headers.isEmpty()) return chain.proceed(request)
        val builder = request.newBuilder()
        headers.forEach { (name, value) -> builder.header(name, value) }
        return chain.proceed(builder.build())
    }

    private fun shouldSign(host: String, path: String): Boolean {
        if (!host.contains("tiktok")) return false
        if (path.contains("/play/") || path.contains("/video/tos")) return false
        return path.contains("/aweme/") ||
            path.contains("/api/") ||
            path.contains("/passport/") ||
            path.contains("/im/")
    }
}
