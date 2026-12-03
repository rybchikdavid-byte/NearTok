package com.neartok.app.data.feed

import com.neartok.app.core.model.Comment
import com.neartok.app.core.model.FeedFilter
import com.neartok.app.core.model.PluginHook
import com.neartok.app.core.model.RegionConfig
import com.neartok.app.core.model.VideoPost
import com.neartok.app.data.plugin.BipPluginEngine
import com.neartok.app.data.session.SessionManager
import com.neartok.app.domain.FeedRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DefaultFeedRepository @Inject constructor(
    private val json: Json,
    private val api: TikTokApi,
    private val sessionManager: SessionManager,
    private val pluginEngine: BipPluginEngine,
) : FeedRepository {

    override suspend fun loadFeed(filter: FeedFilter, region: RegionConfig): List<VideoPost> =
        withContext(Dispatchers.IO) {
            if (sessionManager.activeSession.value == null) return@withContext emptyList()
            val remote = runCatching { api.feed(region).getOrThrow() }.getOrNull().orEmpty()
            remote
                .map { applyFeedHook(it) }
                .filter(filter::matches)
        }

    override suspend fun loadComments(videoId: String): List<Comment> =
        withContext(Dispatchers.IO) {
            if (sessionManager.activeSession.value == null) return@withContext emptyList()
            val remote = runCatching { api.comments(videoId).getOrThrow() }.getOrNull().orEmpty()
            remote.map { applyCommentHook(it) }
        }

    private suspend fun applyFeedHook(video: VideoPost): VideoPost {
        val payload = json.encodeToString(VideoPost.serializer(), video)
        val modified = pluginEngine.dispatch(PluginHook.FEED_ITEM, payload) ?: return video
        return runCatching {
            json.decodeFromString(VideoPost.serializer(), modified)
        }.getOrDefault(video)
    }

    private suspend fun applyCommentHook(comment: Comment): Comment {
        val payload = json.encodeToString(Comment.serializer(), comment)
        val modified = pluginEngine.dispatch(PluginHook.COMMENT_ITEM, payload) ?: return comment
        return runCatching {
            json.decodeFromString(Comment.serializer(), modified)
        }.getOrDefault(comment)
    }
}
