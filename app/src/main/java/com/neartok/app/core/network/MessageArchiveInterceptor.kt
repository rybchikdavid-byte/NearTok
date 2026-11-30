package com.neartok.app.core.network

import com.neartok.app.data.messages.MessageArchive
import com.neartok.app.data.prefs.CustomizationStore
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Сохраняет входящие сообщения из /im/ до того, как TikTok обработает удаление.
 * Работает только при включённом «Сохранять удалённые сообщения» в настройках.
 */
@Singleton
class MessageArchiveInterceptor @Inject constructor(
    private val archive: MessageArchive,
    private val store: CustomizationStore,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)

        if (!store.config.value.saveDeletedMessages) return response
        val path = request.url.encodedPath
        if (!path.contains("/im/")) return response

        val contentType = response.body?.contentType()?.toString().orEmpty()
        if (!contentType.contains("json", ignoreCase = true)) return response

        val body = runCatching { response.peekBody(MAX_BODY).string() }.getOrNull() ?: return response
        runCatching { archive.ingest(path, body) }
        return response
    }

    private companion object {
        const val MAX_BODY = 1_048_576L
    }
}
