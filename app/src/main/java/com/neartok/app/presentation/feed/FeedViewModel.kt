package com.neartok.app.presentation.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neartok.app.core.model.Comment
import com.neartok.app.core.model.DownloadKind
import com.neartok.app.core.model.DownloadRequest
import com.neartok.app.core.model.PluginHook
import com.neartok.app.core.model.PluginMenuEntry
import com.neartok.app.core.model.VideoPost
import com.neartok.app.data.plugin.BipPluginEngine
import com.neartok.app.data.player.VideoPlayerManager
import com.neartok.app.data.prefs.CustomizationStore
import com.neartok.app.data.session.SessionManager
import com.neartok.app.domain.DownloadRepository
import com.neartok.app.domain.FeedRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject

data class FeedUiState(
    val items: List<VideoPost> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    val currentIndex: Int = 0,
    val likedIds: Set<String> = emptySet(),
    val comments: List<Comment> = emptyList(),
    val commentsLoading: Boolean = false,
    val commentsFor: String? = null,
    val pluginMenu: List<PluginMenuEntry> = emptyList(),
    val message: String? = null,
)

@HiltViewModel
class FeedViewModel @Inject constructor(
    private val feedRepository: FeedRepository,
    private val downloadRepository: DownloadRepository,
    private val customizationStore: CustomizationStore,
    private val sessionManager: SessionManager,
    private val playerManager: VideoPlayerManager,
    private val pluginEngine: BipPluginEngine,
    private val json: Json,
) : ViewModel() {

    private val _state = MutableStateFlow(FeedUiState())
    val state: StateFlow<FeedUiState> = _state.asStateFlow()

    val config = customizationStore.config
    val activeSession = sessionManager.activeSession

    init {
        viewModelScope.launch {
            pluginEngine.plugins.collect {
                _state.value.items.getOrNull(_state.value.currentIndex)?.let(::loadVideoMenu)
            }
        }
        viewModelScope.launch {
            customizationStore.config
                .map { it.toFeedFilter() to it.toRegionConfig() }
                .distinctUntilChanged()
                .collect { (filter, region) -> load(filter, region) }
        }
    }

    fun refresh() {
        val current = customizationStore.config.value
        viewModelScope.launch { load(current.toFeedFilter(), current.toRegionConfig()) }
    }

    private suspend fun load(
        filter: com.neartok.app.core.model.FeedFilter,
        region: com.neartok.app.core.model.RegionConfig,
    ) {
        _state.value = _state.value.copy(loading = true, error = null)
        val result = runCatching { feedRepository.loadFeed(filter, region) }
        result.onSuccess { items ->
            val liked = _state.value.likedIds
            // Нативная лента может быть пустой (нет подписи) — не стираем то,
            // что уже принесла настоящая веб-лента.
            val next = items.ifEmpty { _state.value.items }
            _state.value = _state.value.copy(
                items = next.map { if (it.id in liked) it.likedCopy(true) else it },
                loading = false,
                currentIndex = _state.value.currentIndex.coerceIn(0, (next.size - 1).coerceAtLeast(0)),
                pluginMenu = emptyList(),
                error = when {
                    next.isNotEmpty() -> null
                    sessionManager.activeSession.value == null ->
                        "Войдите в TikTok, чтобы смотреть настоящую ленту"
                    else -> null
                },
            )
        }.onFailure { error ->
            _state.value = _state.value.copy(
                loading = false,
                error = error.message ?: "Не удалось загрузить ленту",
            )
        }
    }

    /**
     * Лента, которую отдал WebView TikTok. Новые пачки добавляются к уже
     * показанным, плагины получают тот же хук feed_item, что и раньше.
     */
    fun onWebFeed(items: List<VideoPost>) {
        if (items.isEmpty()) return
        val filter = customizationStore.config.value.toFeedFilter()
        viewModelScope.launch {
            val known = _state.value.items.mapTo(mutableSetOf()) { it.id }
            val fresh = items.filter { it.id !in known }.filter(filter::matches)
            if (fresh.isEmpty()) return@launch

            val hooked = fresh.map { video ->
                val payload = json.encodeToString(VideoPost.serializer(), video)
                val modified = runCatching {
                    pluginEngine.dispatch(PluginHook.FEED_ITEM, payload)
                }.getOrNull()
                if (modified.isNullOrBlank()) video else runCatching {
                    json.decodeFromString(VideoPost.serializer(), modified)
                }.getOrDefault(video)
            }

            val liked = _state.value.likedIds
            val merged = _state.value.items + hooked.map {
                if (it.id in liked) it.likedCopy(true) else it
            }
            _state.value = _state.value.copy(
                items = merged,
                loading = false,
                error = null,
                currentIndex = _state.value.currentIndex.coerceIn(0, (merged.size - 1).coerceAtLeast(0)),
            )
            if (merged.isNotEmpty()) {
                playerManager.preload(
                    merged.drop(_state.value.currentIndex).map { it.id to it.streamUrl },
                    customizationStore.config.value.preloadCount,
                )
            }
        }
    }

    /** Состояние скрытого WebView с настоящей лентой TikTok. */
    fun onWebState(state: WebFeedState, message: String?) {
        when (state) {
            WebFeedState.LOADING -> {
                if (_state.value.items.isEmpty()) {
                    _state.value = _state.value.copy(loading = true, error = null)
                }
            }
            WebFeedState.READY -> {
                _state.value = _state.value.copy(loading = false, error = null)
            }
            WebFeedState.ERROR -> {
                if (_state.value.items.isEmpty()) {
                    _state.value = _state.value.copy(
                        loading = false,
                        error = message ?: "TikTok не отдал ленту. Откройте веб-ленту или войдите заново",
                    )
                }
            }
            WebFeedState.IDLE -> Unit
        }
    }

    fun onPageChanged(index: Int) {
        if (index == _state.value.currentIndex) return
        _state.value = _state.value.copy(currentIndex = index, pluginMenu = emptyList())
        _state.value.items.getOrNull(index)?.let { playerManager.play(it.id) }
    }

    /** VIDEO_MENU: пункты, которые плагины добавляют к текущему ролику. */
    fun loadVideoMenu(video: VideoPost) {
        viewModelScope.launch {
            val entries = runCatching { pluginEngine.videoMenu(video) }.getOrDefault(emptyList())
            val currentId = _state.value.items.getOrNull(_state.value.currentIndex)?.id
            if (currentId == video.id) {
                _state.value = _state.value.copy(pluginMenu = entries)
            }
        }
    }

    fun runPluginAction(entry: PluginMenuEntry, video: VideoPost) {
        viewModelScope.launch {
            val message = runCatching { pluginEngine.runMenuAction(entry, video) }.getOrNull()
            _state.value = _state.value.copy(message = message ?: entry.title)
        }
    }

    fun toggleLike(videoId: String) {
        val current = _state.value.items.firstOrNull { it.id == videoId } ?: return
        val nowLiked = !current.liked
        val liked = if (nowLiked) _state.value.likedIds + videoId else _state.value.likedIds - videoId
        _state.value = _state.value.copy(
            likedIds = liked,
            items = _state.value.items.map { if (it.id == videoId) it.likedCopy(nowLiked) else it },
        )
    }

    fun loadComments(videoId: String) {
        if (_state.value.commentsFor == videoId && _state.value.comments.isNotEmpty()) return
        _state.value = _state.value.copy(commentsFor = videoId, commentsLoading = true)
        viewModelScope.launch {
            val comments = runCatching { feedRepository.loadComments(videoId) }.getOrDefault(emptyList())
            _state.value = _state.value.copy(comments = comments, commentsLoading = false)
        }
    }

    fun toggleCommentLike(commentId: String) {
        _state.value = _state.value.copy(
            comments = _state.value.comments.map { comment ->
                if (comment.id != commentId) comment
                else comment.copy(
                    liked = !comment.liked,
                    likes = (comment.likes + if (comment.liked) -1 else 1).coerceAtLeast(0),
                )
            },
        )
    }

    fun download(kind: DownloadKind) {
        val video = _state.value.items.getOrNull(_state.value.currentIndex) ?: return
        val request = DownloadRequest(
            videoId = video.id,
            title = video.description.take(80),
            author = video.author.username,
            kind = kind,
            directUrl = when (kind) {
                DownloadKind.VIDEO -> video.streamUrl
                DownloadKind.AUDIO -> video.music.url.ifBlank { video.streamUrl }
                DownloadKind.COVER -> video.coverUrl
                DownloadKind.SUBTITLES -> video.subtitlesUrl
            },
            coverUrl = video.coverUrl,
            subtitlesUrl = video.subtitlesUrl,
            quality = video.bestVariant?.quality.orEmpty(),
        )
        viewModelScope.launch {
            runCatching { downloadRepository.enqueue(request) }
                .onSuccess { workId ->
                    _state.value = _state.value.copy(message = "Загрузка добавлена: $workId")
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(message = error.message ?: "Ошибка загрузки")
                }
        }
    }

    fun setSpeed(speed: Float) {
        playerManager.setSpeed(speed)
        viewModelScope.launch {
            customizationStore.update { it.copy(playbackSpeed = speed) }
        }
    }

    fun toggleGhostMode() {
        viewModelScope.launch {
            customizationStore.update { it.copy(ghostMode = !it.ghostMode) }
        }
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null)
    }
}
