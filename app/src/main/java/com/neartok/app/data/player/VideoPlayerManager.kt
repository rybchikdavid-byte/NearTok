package com.neartok.app.data.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.neartok.app.core.network.NEARTOK_USER_AGENT
import com.neartok.app.data.prefs.CustomizationStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Пул ExoPlayer с дисковым кэшем Media3 SimpleCache.
 *
 * Держим текущий ролик и несколько следующих (preload), остальные освобождаем.
 * Все методы вызываются с главного потока (Compose).
 */
@Singleton
@androidx.annotation.OptIn(UnstableApi::class)
class VideoPlayerManager @Inject constructor(
    @ApplicationContext private val context: Context,
    okHttpClient: OkHttpClient,
    private val customizationStore: CustomizationStore,
) {
    private val databaseProvider = StandaloneDatabaseProvider(context)
    private val cacheDir = File(context.cacheDir, "neartok_media_cache")

    private val simpleCache: SimpleCache by lazy {
        val sizeMb = customizationStore.config.value.cacheSizeMb.coerceIn(128, 2048)
        SimpleCache(
            cacheDir,
            LeastRecentlyUsedCacheEvictor(sizeMb * 1024L * 1024L),
            databaseProvider,
        )
    }

    private val upstreamFactory: OkHttpDataSource.Factory by lazy {
        OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent(NEARTOK_USER_AGENT)
            .setDefaultRequestProperties(
                mapOf(
                    "Referer" to "https://www.tiktok.com/",
                    "Accept-Language" to "ru-RU,ru;q=0.9,en;q=0.8",
                ),
            )
    }

    private val cacheFactory: CacheDataSource.Factory by lazy {
        CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    private val mediaSourceFactory: DefaultMediaSourceFactory by lazy {
        DefaultMediaSourceFactory(cacheFactory)
    }

    private val players = LinkedHashMap<String, ExoPlayer>()
    private val playerUrls = mutableMapOf<String, String>()

    private val _activeVideoId = MutableStateFlow<String?>(null)
    val activeVideoId: StateFlow<String?> = _activeVideoId.asStateFlow()

    private val _speed = MutableStateFlow(1f)
    val speed: StateFlow<Float> = _speed.asStateFlow()

    @Synchronized
    fun playerFor(videoId: String, url: String): ExoPlayer {
        val existing = players[videoId]
        if (existing != null && playerUrls[videoId] == url) return existing
        if (existing != null) {
            existing.release()
            players.remove(videoId)
        }

        val player = ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_ONE
                setPlaybackSpeed(_speed.value)
                setMediaItem(MediaItem.fromUri(url))
                prepare()
            }
        players[videoId] = player
        playerUrls[videoId] = url
        trimPlayers()
        return player
    }

    /** Готовит текущий и следующие ролики, не запуская их. */
    @Synchronized
    fun preload(items: List<Pair<String, String>>, keep: Int) {
        items.take((keep + 1).coerceIn(1, 5)).forEach { (id, url) ->
            if (url.isNotBlank()) {
                playerFor(id, url).playWhenReady = false
            }
        }
        trimPlayers()
    }

    @Synchronized
    fun play(videoId: String) {
        _activeVideoId.value = videoId
        players.forEach { (id, player) ->
            if (id == videoId) {
                player.playWhenReady = true
                player.play()
            } else {
                player.pause()
            }
        }
    }

    @Synchronized
    fun pauseAll() {
        players.values.forEach { it.pause() }
    }

    @Synchronized
    fun resumeActive() {
        val id = _activeVideoId.value ?: return
        players[id]?.play()
    }

    @Synchronized
    fun setSpeed(speed: Float) {
        val value = speed.coerceIn(0.5f, 2.5f)
        _speed.value = value
        players.values.forEach { it.setPlaybackSpeed(value) }
    }

    @Synchronized
    fun seekBy(deltaMs: Long) {
        val player = activePlayer() ?: return
        val duration = player.duration
        val max = if (duration > 0L) duration else Long.MAX_VALUE
        player.seekTo((player.currentPosition + deltaMs).coerceIn(0L, max))
    }

    @Synchronized
    fun seekTo(positionMs: Long) {
        val player = activePlayer() ?: return
        val duration = player.duration
        val max = if (duration > 0L) duration else Long.MAX_VALUE
        player.seekTo(positionMs.coerceIn(0L, max))
    }

    @Synchronized
    fun activePlayer(): ExoPlayer? = _activeVideoId.value?.let { players[it] }

    @Synchronized
    fun currentPositionMs(): Long = activePlayer()?.currentPosition ?: 0L

    @Synchronized
    fun durationMs(): Long = activePlayer()?.duration?.takeIf { it > 0L } ?: 0L

    @Synchronized
    fun isPlaying(): Boolean = activePlayer()?.isPlaying == true

    @Synchronized
    fun release() {
        players.values.forEach { runCatching { it.release() } }
        players.clear()
        playerUrls.clear()
        _activeVideoId.value = null
        runCatching { simpleCache.release() }
        runCatching { databaseProvider.close() }
    }

    @Synchronized
    private fun trimPlayers(max: Int = 4) {
        if (players.size <= max) return
        val iterator = players.entries.iterator()
        while (players.size > max && iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key != _activeVideoId.value) {
                runCatching { entry.value.release() }
                playerUrls.remove(entry.key)
                iterator.remove()
            }
        }
    }
}
