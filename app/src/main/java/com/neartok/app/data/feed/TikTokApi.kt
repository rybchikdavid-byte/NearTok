package com.neartok.app.data.feed

import com.neartok.app.core.model.Author
import com.neartok.app.core.model.Comment
import com.neartok.app.core.model.MusicInfo
import com.neartok.app.core.model.RegionConfig
import com.neartok.app.core.model.VideoPost
import com.neartok.app.core.model.VideoStats
import com.neartok.app.core.model.VideoVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Тонкий клиент мобильного API TikTok.
 *
 * Все запросы идут через общий OkHttpClient, поэтому куки, регион, ghost mode
 * и подпись добавляются интерцепторами. Если подпись не принята сервером,
 * репозиторий ленты откатывается на демо-набор — интерфейс остаётся рабочим.
 */
@Singleton
class TikTokApi @Inject constructor(
    private val client: OkHttpClient,
    private val json: Json,
) {

    suspend fun feed(region: RegionConfig): Result<List<VideoPost>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = API_FEED.toHttpUrl().newBuilder()
                .addQueryParameter("count", "10")
                .addQueryParameter("volume", (System.currentTimeMillis() / 1000).toString())
                .addQueryParameter("region", region.region)
                .addQueryParameter("app_region", region.region)
                .addQueryParameter("carrier_region", region.carrierRegion)
                .addQueryParameter("sys_region", region.sysRegion)
                .addQueryParameter("mcc_mnc", region.mcc + region.mnc)
                .addQueryParameter("aid", "1233")
                .addQueryParameter("app_name", "tiktok")
                .addQueryParameter("device_platform", "android")
                .addQueryParameter("version_code", "300904")
                .addQueryParameter("os_version", "13")
                .addQueryParameter("channel", "googleplay")
                .build()

            val body = execute(Request.Builder().url(url).get().build())
            val root = json.parseToJsonElement(body).jsonObject
            val status = root["status_code"]?.jsonPrimitive?.intOrNull ?: 0
            if (status != 0) error("TikTok status_code=$status")
            val list = root["aweme_list"]?.jsonArray ?: error("В ответе нет aweme_list")
            list.mapNotNull { element -> (element as? JsonObject)?.let(::mapAweme) }
        }
    }

    suspend fun comments(videoId: String): Result<List<Comment>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = API_COMMENTS.toHttpUrl().newBuilder()
                .addQueryParameter("aweme_id", videoId)
                .addQueryParameter("count", "30")
                .addQueryParameter("cursor", "0")
                .addQueryParameter("aid", "1233")
                .addQueryParameter("app_name", "tiktok")
                .addQueryParameter("device_platform", "android")
                .build()

            val body = execute(Request.Builder().url(url).get().build())
            val root = json.parseToJsonElement(body).jsonObject
            val list = root["comments"]?.jsonArray ?: return@runCatching emptyList()
            list.mapNotNull { element -> (element as? JsonObject)?.let(::mapComment) }
        }
    }

    /** Детали ролика — нужны загрузчику, если нет прямого URL. */
    suspend fun detail(videoId: String): Result<VideoPost> = withContext(Dispatchers.IO) {
        runCatching {
            val url = API_DETAIL.toHttpUrl().newBuilder()
                .addQueryParameter("aweme_id", videoId)
                .addQueryParameter("aid", "1233")
                .addQueryParameter("app_name", "tiktok")
                .addQueryParameter("device_platform", "android")
                .build()

            val body = execute(Request.Builder().url(url).get().build())
            val root = json.parseToJsonElement(body).jsonObject
            val aweme = root["aweme_detail"]?.jsonObject ?: error("Нет aweme_detail")
            mapAweme(aweme) ?: error("Пустой aweme_detail")
        }
    }

    private fun execute(request: Request): String {
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            return response.body?.string() ?: error("Пустой ответ")
        }
    }

    // ------------------------------------------------------------------
    // Маппинг
    // ------------------------------------------------------------------

    private fun mapAweme(aweme: JsonObject): VideoPost? {
        val id = aweme.string("aweme_id").ifBlank { aweme.string("awemeId") }
        if (id.isBlank()) return null

        val author = aweme.obj("author") ?: JsonObject(emptyMap())
        val video = aweme.obj("video") ?: JsonObject(emptyMap())
        val stats = aweme.obj("statistics") ?: JsonObject(emptyMap())
        val music = aweme.obj("music") ?: JsonObject(emptyMap())

        val variants = video.array("bit_rate")?.mapNotNull { element ->
            val br = element as? JsonObject ?: return@mapNotNull null
            val play = br.obj("play_addr")
            VideoVariant(
                url = play?.urlList().orEmpty(),
                bitrate = br.int("bit_rate"),
                quality = br.string("gear_name"),
                size = br.long("data_size"),
                width = br.int("width"),
                height = br.int("height"),
            ).takeIf { it.url.isNotBlank() }
        }.orEmpty()

        val playUrl = video.urlFrom("play_addr").ifBlank { video.urlFrom("playAddr") }
        val cover = video.urlFrom("cover").ifBlank { video.urlFrom("origin_cover") }
        val subtitle = video.obj("cla_info")
            ?.array("caption_infos")
            ?.firstOrNull()
            ?.let { it as? JsonObject }
            ?.string("url")
            .orEmpty()

        val hashtags = aweme.array("text_extra")
            ?.mapNotNull { element ->
                (element as? JsonObject)?.string("hashtag_name")?.takeIf { it.isNotBlank() }
            }
            .orEmpty()

        val verified = author.bool("verified") || author.string("custom_verify").isNotBlank()

        return VideoPost(
            id = id,
            description = aweme.string("desc"),
            author = Author(
                id = author.string("uid").ifBlank { author.string("id") },
                username = author.string("unique_id").ifBlank { author.string("uniqueId") },
                nickname = author.string("nickname"),
                avatarUrl = author.urlFrom("avatar_thumb").ifBlank { author.urlFrom("avatar_larger") },
                verified = verified,
                region = author.string("region"),
                followerCount = author.long("follower_count"),
            ),
            stats = VideoStats(
                views = stats.long("play_count"),
                likes = stats.long("digg_count"),
                comments = stats.long("comment_count"),
                shares = stats.long("share_count"),
                downloads = stats.long("download_count"),
            ),
            music = MusicInfo(
                id = music.string("id_str").ifBlank { music.string("id") },
                title = music.string("title"),
                author = music.string("author"),
                url = music.urlFrom("play_url"),
                coverUrl = music.urlFrom("cover_large").ifBlank { music.urlFrom("cover_medium") },
            ),
            coverUrl = cover,
            playUrl = playUrl,
            variants = variants,
            durationMs = video.long("duration"),
            createdAt = aweme.long("create_time"),
            region = aweme.string("region").ifBlank { author.string("region") },
            isLive = aweme.bool("is_live") || aweme.int("aweme_type") == 101 || aweme.obj("cell_room") != null,
            isAd = aweme.bool("is_ad") || aweme.int("aweme_type") == 34,
            isSlideshow = aweme.obj("image_post_info") != null || aweme.int("aweme_type") == 68,
            hashtags = hashtags,
            subtitlesUrl = subtitle,
        )
    }

    private fun mapComment(comment: JsonObject): Comment? {
        val id = comment.string("cid").ifBlank { comment.string("id") }
        if (id.isBlank()) return null
        val user = comment.obj("user") ?: JsonObject(emptyMap())
        return Comment(
            id = id,
            username = user.string("unique_id").ifBlank { user.string("uniqueId") },
            nickname = user.string("nickname"),
            avatarUrl = user.urlFrom("avatar_thumb"),
            text = comment.string("text"),
            likes = comment.long("digg_count"),
            createdAt = comment.long("create_time"),
            replyCount = comment.int("reply_comment_total"),
        )
    }

    private companion object {
        const val API_FEED = "https://api16-normal-c-useast1a.tiktokv.com/aweme/v1/feed/"
        const val API_COMMENTS = "https://api16-normal-c-useast1a.tiktokv.com/aweme/v1/comment/list/"
        const val API_DETAIL = "https://api16-normal-c-useast1a.tiktokv.com/aweme/v1/aweme/detail/"
    }
}

// ---------------------------------------------------------------------------
// JSON-хелперы
// ---------------------------------------------------------------------------

private fun JsonObject.string(key: String): String =
    this[key]?.jsonPrimitive?.contentOrNull.orEmpty()

private fun JsonObject.long(key: String): Long =
    this[key]?.jsonPrimitive?.longOrNull ?: 0L

private fun JsonObject.int(key: String): Int =
    this[key]?.jsonPrimitive?.intOrNull ?: 0

private fun JsonObject.bool(key: String): Boolean =
    this[key]?.jsonPrimitive?.booleanOrNull == true

private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

private fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

private fun JsonObject.urlList(): String =
    array("url_list")?.firstOrNull()?.jsonPrimitive?.contentOrNull.orEmpty()

private fun JsonObject.urlFrom(key: String): String = obj(key)?.urlList().orEmpty()
