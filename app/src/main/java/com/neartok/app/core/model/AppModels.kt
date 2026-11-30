package com.neartok.app.core.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class TikTokSession(
    val id: String,
    val userId: String = "",
    val username: String = "",
    val nickname: String = "",
    val avatarUrl: String = "",
    val region: String = "",
    val cookies: Map<String, String> = emptyMap(),
    val createdAt: Long = System.currentTimeMillis(),
    val lastUsedAt: Long = 0L,
) {
    val label: String
        get() = nickname.ifBlank { username.ifBlank { "Аккаунт ${id.take(6)}" } }

    val handle: String
        get() = if (username.isBlank()) "@${id.take(8)}" else "@$username"

    fun cookieHeader(): String =
        cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }

    fun hasLoginCookie(): Boolean =
        cookies["sessionid"]?.isNotBlank() == true || cookies["sessionid_ss"]?.isNotBlank() == true
}

enum class DownloadKind {
    VIDEO, AUDIO, COVER, SUBTITLES
}

@Serializable
data class DownloadRequest(
    val id: String = UUID.randomUUID().toString(),
    val videoId: String,
    val title: String = "",
    val author: String = "",
    val kind: DownloadKind,
    val directUrl: String = "",
    val coverUrl: String = "",
    val subtitlesUrl: String = "",
    val quality: String = "",
) {
    val fileNameBase: String
        get() {
            val safeAuthor = author.ifBlank { "neartok" }.replace(Regex("[^A-Za-z0-9_.-]"), "_").take(32)
            val safeId = videoId.replace(Regex("[^A-Za-z0-9_.-]"), "_").take(40)
            return "${safeAuthor}_$safeId"
        }
}

@Serializable
data class DownloadRecord(
    val id: String,
    val videoId: String,
    val title: String = "",
    val kind: DownloadKind,
    val uri: String = "",
    val fileName: String = "",
    val sizeBytes: Long = 0L,
    val completedAt: Long = System.currentTimeMillis(),
    val status: String = "done",
)

@Serializable
data class AiFigure(
    val id: String,
    val name: String,
    val description: String = "",
    val tags: List<String> = emptyList(),
    val previewFile: String = "",
    val modelFile: String = "",
    val voiceFile: String = "",
    val configFile: String = "",
    val referenceFiles: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val importedFrom: String = "",
)

@Serializable
data class ArchivedMessage(
    val id: String,
    val conversationId: String,
    val senderId: String = "",
    val senderName: String = "",
    val text: String = "",
    val receivedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
    val recalled: Boolean = false,
    val rawJson: String = "",
)
