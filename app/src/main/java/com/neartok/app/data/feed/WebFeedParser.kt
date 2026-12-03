package com.neartok.app.data.feed

import com.neartok.app.core.model.Author
import com.neartok.app.core.model.MusicInfo
import com.neartok.app.core.model.VideoPost
import com.neartok.app.core.model.VideoStats
import com.neartok.app.core.model.VideoVariant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Разбирает ответы веб-ленты TikTok (`/api/recommend/item_list/` и соседние),
 * которые перехватывает WebView. Формат отличается от мобильного API,
 * поэтому поля читаются мягко, без строгой сериализации.
 */
class WebFeedParser(
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true },
) {

    fun parse(raw: String): List<VideoPost> {
        if (raw.isBlank() || raw.length > 8 * 1024 * 1024) return emptyList()
        val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            ?: return emptyList()

        val list = when (val value = root["itemList"] ?: root["item_list"] ?: root["data"]) {
            is JsonArray -> value
            is JsonObject -> (value["itemList"] ?: value["item_list"]) as? JsonArray
            else -> null
        } ?: return emptyList()

        return list.mapNotNull { element -> (element as? JsonObject)?.let(::mapItem) }
    }

    private fun mapItem(item: JsonObject): VideoPost? {
        val video = item.child("video")
        val author = item.child("author")
        val stats = item.child("stats")
        val music = item.child("music")

        val id = item.text("id").ifBlank { video?.text("id").orEmpty() }
        if (id.isBlank()) return null

        val width = video?.number("width")?.toInt() ?: 0
        val height = video?.number("height")?.toInt() ?: 0
        val playUrl = video?.text("playAddr", "downloadAddr", "playAddrH264").orEmpty()
        val cover = video?.text("cover", "originCover", "dynamicCover").orEmpty()
        val durationSeconds = video?.number("duration") ?: 0L

        val variants = buildList {
            val info = video?.get("bitrateInfo") as? JsonArray
            info?.forEach { element ->
                val entry = element as? JsonObject ?: return@forEach
                val url = entry.child("PlayAddr")?.get("UrlList")?.let { list ->
                    (list as? JsonArray)?.firstOrNull()?.jsonPrimitive?.contentOrNull
                } ?: entry.text("playAddr")
                if (url.isNullOrBlank()) return@forEach
                add(
                    VideoVariant(
                        url = url,
                        bitrate = entry.number("Bitrate").toInt(),
                        quality = entry.text("Quality", "GearName", "quality"),
                        width = width,
                        height = height,
                    ),
                )
            }
            if (isEmpty() && playUrl.isNotBlank()) {
                add(VideoVariant(url = playUrl, quality = "web", width = width, height = height))
            }
        }

        val hashtags = (item["textExtra"] as? JsonArray)
            ?.mapNotNull { (it as? JsonObject)?.text("hashtagName")?.takeIf(String::isNotBlank) }
            .orEmpty()
            .ifEmpty { HASHTAG.findAll(item.text("desc")).map { it.groupValues[1] }.toList() }

        return VideoPost(
            id = id,
            description = item.text("desc"),
            author = Author(
                id = author?.text("id").orEmpty(),
                username = author?.text("uniqueId", "unique_id").orEmpty(),
                nickname = author?.text("nickname").orEmpty(),
                avatarUrl = author?.text("avatarLarger", "avatarMedium", "avatarThumb").orEmpty(),
                verified = author?.boolean("verified") ?: false,
                region = author?.text("region").orEmpty(),
                followerCount = author?.number("followerCount") ?: 0L,
            ),
            stats = VideoStats(
                views = stats?.number("playCount") ?: 0L,
                likes = stats?.number("diggCount") ?: 0L,
                comments = stats?.number("commentCount") ?: 0L,
                shares = stats?.number("shareCount") ?: 0L,
            ),
            music = MusicInfo(
                id = music?.text("id").orEmpty(),
                title = music?.text("title").orEmpty(),
                author = music?.text("authorName").orEmpty(),
                url = music?.text("playUrl").orEmpty(),
                coverUrl = music?.text("coverLarge", "coverMedium").orEmpty(),
            ),
            coverUrl = cover,
            playUrl = playUrl,
            variants = variants,
            durationMs = durationSeconds * 1000L,
            createdAt = (item.number("createTime") * 1000L).takeIf { it > 0L } ?: 0L,
            isLive = item.child("author")?.boolean("isLive") == true,
            isAd = item.boolean("isAd") ?: false,
            isSlideshow = item["imagePost"] is JsonObject,
            hashtags = hashtags,
        )
    }

    private fun JsonObject.child(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.text(vararg keys: String): String {
        for (key in keys) {
            val value = this[key] as? JsonPrimitive ?: continue
            val text = value.contentOrNull ?: continue
            if (text.isNotBlank() && text != "null") return text
        }
        return ""
    }

    private fun JsonObject.number(vararg keys: String): Long {
        for (key in keys) {
            val value = this[key] as? JsonPrimitive ?: continue
            value.longOrNull?.let { return it }
            value.contentOrNull?.toLongOrNull()?.let { return it }
        }
        return 0L
    }

    private fun JsonObject.boolean(vararg keys: String): Boolean? {
        for (key in keys) {
            val value = this[key] as? JsonPrimitive ?: continue
            value.booleanOrNull?.let { return it }
            value.contentOrNull?.toBooleanStrictOrNull()?.let { return it }
        }
        return null
    }

    private companion object {
        val HASHTAG = Regex("#([\\p{L}\\p{N}_]+)")
    }
}
