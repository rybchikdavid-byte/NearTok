package com.neartok.app.presentation.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neartok.app.core.model.Comment
import com.neartok.app.core.model.DownloadKind
import com.neartok.app.core.model.DownloadRequest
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
            _state.value = _state.value.copy(
                items = items.map { if (it.id in liked) it.likedCopy(true) else it },
                loading = false,
                currentIndex = _state.value.currentIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)),
                pluginMenu = emptyList(),
                error = if (items.isEmpty()) "Лента пуста: проверьте фильтры" else null,
            )
        }.onFailure { error ->
            _state.value = _state.value.copy(
                loading = false,
                error = error.message ?: "Не удалось загрузить ленту",
            )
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
