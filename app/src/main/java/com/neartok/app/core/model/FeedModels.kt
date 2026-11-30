package com.neartok.app.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Author(
    val id: String = "",
    val username: String = "",
    val nickname: String = "",
    val avatarUrl: String = "",
    val verified: Boolean = false,
    val region: String = "",
    val followerCount: Long = 0L,
) {
    val displayName: String
        get() = nickname.ifBlank { username.ifBlank { "tiktok" } }
}

@Serializable
data class VideoStats(
    val views: Long = 0L,
    val likes: Long = 0L,
    val comments: Long = 0L,
    val shares: Long = 0L,
    val downloads: Long = 0L,
)

@Serializable
data class VideoVariant(
    val url: String = "",
    val bitrate: Int = 0,
    val quality: String = "",
    val size: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
)

@Serializable
data class MusicInfo(
    val id: String = "",
    val title: String = "",
    val author: String = "",
    val url: String = "",
    val coverUrl: String = "",
)

@Serializable
data class VideoPost(
    val id: String,
    val description: String = "",
    val author: Author = Author(),
    val stats: VideoStats = VideoStats(),
    val music: MusicInfo = MusicInfo(),
    val coverUrl: String = "",
    val playUrl: String = "",
    val variants: List<VideoVariant> = emptyList(),
    val durationMs: Long = 0L,
    val createdAt: Long = 0L,
    val region: String = "",
    val isLive: Boolean = false,
    val isAd: Boolean = false,
    val isSlideshow: Boolean = false,
    val hashtags: List<String> = emptyList(),
    val subtitlesUrl: String = "",
    val liked: Boolean = false,
) {
    val bestVariant: VideoVariant?
        get() = variants.maxByOrNull { it.bitrate }

    val streamUrl: String
        get() = bestVariant?.url?.takeIf { it.isNotBlank() } ?: playUrl

    val bitrateKbps: Int
        get() = (bestVariant?.bitrate ?: 0) / 1000

    fun likedCopy(liked: Boolean): VideoPost {
        val delta = when {
            liked && !this.liked -> 1L
            !liked && this.liked -> -1L
            else -> 0L
        }
        return copy(liked = liked, stats = stats.copy(likes = (stats.likes + delta).coerceAtLeast(0L)))
    }
}

@Serializable
data class Comment(
    val id: String,
    val username: String = "",
    val nickname: String = "",
    val avatarUrl: String = "",
    val text: String = "",
    val likes: Long = 0L,
    val createdAt: Long = 0L,
    val replyCount: Int = 0,
    val liked: Boolean = false,
)

data class FeedFilter(
    val blockedKeywords: List<String> = emptyList(),
    val minLikes: Long = 0L,
    val hideLive: Boolean = true,
    val hideAds: Boolean = true,
    val hideSlideshows: Boolean = false,
) {
    fun matches(video: VideoPost): Boolean {
        if (hideLive && video.isLive) return false
        if (hideAds && video.isAd) return false
        if (hideSlideshows && video.isSlideshow) return false
        if (video.stats.likes < minLikes) return false
        if (blockedKeywords.isNotEmpty()) {
            val haystack = buildString {
                append(video.description)
                append(' ')
                append(video.author.username)
                append(' ')
                append(video.author.nickname)
                append(' ')
                append(video.hashtags.joinToString(" "))
            }.lowercase()
            if (blockedKeywords.any { it.isNotBlank() && haystack.contains(it.trim().lowercase()) }) {
                return false
            }
        }
        return true
    }
}

data class RegionConfig(
    val enabled: Boolean = false,
    val region: String = "US",
    val mcc: String = "310",
    val mnc: String = "260",
    val carrierRegion: String = "US",
    val sysRegion: String = "US",
) {
    val mccMnc: String get() = mcc + mnc
}
