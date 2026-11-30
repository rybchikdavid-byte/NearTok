package com.neartok.app.core.network

import com.neartok.app.core.di.BareClient
import com.neartok.app.data.prefs.CustomizationStore
import com.neartok.app.data.session.SessionManager
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.HttpUrl
import javax.inject.Inject
import javax.inject.Singleton

const val NEARTOK_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/122.0.0.0 Mobile Safari/537.36"

/** Подставляет куки активной сессии и мобильный User-Agent. */
@Singleton
class SessionInterceptor @Inject constructor(
    private val sessionManager: SessionManager,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request().newBuilder()
        val session = sessionManager.activeSession.value
        if (session != null) {
            request.header("Cookie", session.cookieHeader())
        }
        request.header("User-Agent", NEARTOK_USER_AGENT)
        request.header("Referer", "https://www.tiktok.com/")
        request.header("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8")
        return chain.proceed(request.build())
    }
}

/** Подмена региона без VPN: query-параметры и заголовки TikTok. */
@Singleton
class RegionSpoofInterceptor @Inject constructor(
    private val store: CustomizationStore,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val config = store.config.value
        if (!config.regionSpoofEnabled) return chain.proceed(chain.request())

        val original = chain.request()
        val url: HttpUrl = original.url.newBuilder()
            .setQueryParameter("region", config.region)
            .setQueryParameter("app_region", config.region)
            .setQueryParameter("op_region", config.region)
            .setQueryParameter("carrier_region", config.carrierRegion)
            .setQueryParameter("sys_region", config.sysRegion)
            .setQueryParameter("mcc_mnc", config.mcc + config.mnc)
            .build()

        val request = original.newBuilder()
            .url(url)
            .header("X-Tt-Region", config.region)
            .header("X-SS-Region", config.region)
            .header("X-NearTok-Region", config.region)
            .build()
        return chain.proceed(request)
    }
}

/**
 * Ghost Mode: не отправляет запросы, фиксирующие просмотры и прочтения.
 * Такие запросы гасятся локально ответом 204.
 */
@Singleton
class GhostModeInterceptor @Inject constructor(
    private val store: CustomizationStore,
) : Interceptor {

    private val blockedPaths = listOf(
        "/aweme/v1/aweme/stats",
        "/aweme/v1/aweme/views",
        "/aweme/v1/aweme/post/view",
        "/aweme/v1/aweme/impression",
        "/im/message/read",
        "/im/stranger/message/read",
        "/im/message/markread",
        "/im/message/mark_read",
        "/aweme/v1/notice",
    )

    override fun intercept(chain: Interceptor.Chain): Response {
        val config = store.config.value
        val request = chain.request()
        if (!config.ghostMode) return chain.proceed(request)

        val path = request.url.encodedPath
        if (blockedPaths.any { path.contains(it) }) {
            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(204)
                .message("Ghost mode: request suppressed")
                .body("".toResponseBody(null))
                .build()
        }
        return chain.proceed(
            request.newBuilder()
                .header("X-NearTok-Ghost", "1")
                .build(),
        )
    }
}
