package com.neartok.app.presentation.feed

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.neartok.app.MainActivity
import com.neartok.app.core.model.DownloadKind
import com.neartok.app.core.model.VideoPost
import com.neartok.app.core.util.formatCount
import com.neartok.app.data.player.VideoPlayerManager
import com.neartok.app.presentation.customization.CustomizationConfig
import com.neartok.app.presentation.customization.DoubleTapAction
import com.neartok.app.presentation.customization.LongPressAction
import com.neartok.app.presentation.customization.SwipeGestureMode
import com.neartok.app.presentation.theme.LocalCustomization
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun FeedScreen(
    viewModel: FeedViewModel,
    playerManager: VideoPlayerManager,
    onOpenSettings: () -> Unit,
    onOpenFigures: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenWebFeed: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val session by viewModel.activeSession.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current

    // Лента — полноэкранная, как в TikTok: прячем статус-бар и навигацию,
    // свайп от края временно показывает их снова.
    DisposableEffect(Unit) {
        val window = context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }

    val pagerState = rememberPagerState(pageCount = { state.items.size })
    var commentsVisible by remember { mutableStateOf(false) }
    var statsVisible by remember { mutableStateOf(false) }
    var speedVisible by remember { mutableStateOf(false) }
    var downloadVisible by remember { mutableStateOf(false) }
    var videoMenuVisible by remember { mutableStateOf(false) }
    var chromeVisible by remember { mutableStateOf(true) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> playerManager.pauseAll()
                Lifecycle.Event.ON_RESUME -> playerManager.resumeActive()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(Unit) {
        onDispose { playerManager.pauseAll() }
    }

    LaunchedEffect(state.items.size) {
        if (pagerState.currentPage > state.items.lastIndex) {
            pagerState.scrollToPage(state.items.lastIndex.coerceAtLeast(0))
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        chromeVisible = true
    }

    val currentVideoId = state.items.getOrNull(pagerState.currentPage)?.id

    LaunchedEffect(pagerState.currentPage, currentVideoId) {
        viewModel.onPageChanged(pagerState.currentPage)
        state.items.getOrNull(pagerState.currentPage)?.let(viewModel::loadVideoMenu)
        val next = state.items.drop(pagerState.currentPage)
            .map { it.id to it.streamUrl }
        playerManager.preload(next, config.preloadCount)
    }

    LaunchedEffect(config.playbackSpeed) {
        playerManager.setSpeed(config.playbackSpeed)
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // Настоящая веб-лента TikTok работает за кадром: она сама решает WAF
        // и подписи, а её ответы превращаются в обычные VideoPost.
        WebFeedHost(
            sessionId = session?.id,
            enabled = true,
            onItems = viewModel::onWebFeed,
            onState = viewModel::onWebState,
            modifier = Modifier.fillMaxSize(),
        )
        if (state.items.isEmpty()) {
            if (state.loading) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else {
                FeedEmptyState(
                    message = state.error ?: "Лента пуста",
                    onRetry = viewModel::refresh,
                    onLogin = onOpenAccounts,
                    onWebFeed = onOpenWebFeed,
                )
            }
        } else {
            VerticalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = config.preloadCount.coerceIn(1, 3),
                key = { index -> state.items[index].id },
            ) { page ->
                val video = state.items[page]
                VideoPage(
                    video = video,
                    active = page == pagerState.currentPage,
                    config = config,
                    playerManager = playerManager,
                    onTap = {
                        if (config.cleanMode) chromeVisible = !chromeVisible
                    },
                    onDoubleTap = {
                        when (config.doubleTapAction) {
                            DoubleTapAction.LIKE -> viewModel.toggleLike(video.id)
                            DoubleTapAction.PLAY_PAUSE -> {
                                if (playerManager.isPlaying()) playerManager.pauseAll()
                                else playerManager.play(video.id)
                            }
                            DoubleTapAction.NONE -> Unit
                        }
                    },
                    onLongPressStart = {
                        when (config.longPressAction) {
                            LongPressAction.SPEED_2X -> playerManager.setSpeed(2f)
                            LongPressAction.PAUSE -> playerManager.pauseAll()
                            LongPressAction.NONE -> Unit
                        }
                    },
                    onLongPressEnd = {
                        playerManager.setSpeed(config.playbackSpeed)
                        if (config.longPressAction == LongPressAction.PAUSE) playerManager.play(video.id)
                    },
                    onSeek = { deltaMs -> playerManager.seekBy(deltaMs) },
                )
            }

            val video = state.items.getOrNull(pagerState.currentPage)
            val overlayAlpha = if (chromeVisible) config.overlayAlpha else 0f
            val cleanHidden = config.cleanMode && !chromeVisible

            if (video != null) {
                // нижний градиент под текстом
                if (!config.cleanMode || chromeVisible) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(340.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f)),
                                ),
                            ),
                    )
                }

                AnimatedVisibility(
                    visible = !cleanHidden,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.BottomStart),
                ) {
                    VideoInfoOverlay(
                        video = video,
                        alpha = overlayAlpha,
                        config = config,
                        onOpenAccounts = onOpenAccounts,
                        onSeekTo = playerManager::seekTo,
                    )
                }

                AnimatedVisibility(
                    visible = !cleanHidden,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(bottom = 96.dp),
                ) {
                    ActionRail(
                        video = video,
                        config = config,
                        alpha = overlayAlpha,
                        onLike = { viewModel.toggleLike(video.id) },
                        onComments = {
                            viewModel.loadComments(video.id)
                            commentsVisible = true
                        },
                        onShare = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(
                                    Intent.EXTRA_TEXT,
                                    "https://www.tiktok.com/@${video.author.username.ifBlank { "user" }}/video/${video.id}",
                                )
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(intent, "Поделиться роликом"))
                            }
                        },
                        onDownload = { downloadVisible = true },
                        onAiFigure = onOpenFigures,
                        onStats = { statsVisible = true },
                        showPluginMenu = state.pluginMenu.isNotEmpty(),
                        onPluginMenu = { videoMenuVisible = true },
                    )
                }

                if (!cleanHidden) {
                    FeedTopBar(
                        username = session?.username.orEmpty(),
                        ghostMode = config.ghostMode,
                        speed = config.playbackSpeed,
                        onGhost = viewModel::toggleGhostMode,
                        onSpeed = { speedVisible = true },
                        onPip = { enterPip(context) },
                        onRefresh = viewModel::refresh,
                        onSettings = onOpenSettings,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }

                VideoProgress(
                    playerManager = playerManager,
                    videoId = video.id,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 4.dp),
                )
            }
        }

        if (commentsVisible) {
            CommentsSheet(
                comments = state.comments,
                loading = state.commentsLoading,
                onDismiss = { commentsVisible = false },
                onLike = viewModel::toggleCommentLike,
            )
        }
        if (statsVisible) {
            state.items.getOrNull(pagerState.currentPage)?.let { video ->
                StatsSheet(video = video, onDismiss = { statsVisible = false })
            }
        }
        if (speedVisible) {
            SpeedSheet(
                current = config.playbackSpeed,
                onSelect = {
                    viewModel.setSpeed(it)
                    speedVisible = false
                },
                onDismiss = { speedVisible = false },
            )
        }
        if (downloadVisible) {
            state.items.getOrNull(pagerState.currentPage)?.let { video ->
                DownloadSheet(
                    video = video,
                    onDismiss = { downloadVisible = false },
                    onDownload = { kind: DownloadKind ->
                        viewModel.download(kind)
                        downloadVisible = false
                    },
                )
            }
        }
        if (videoMenuVisible) {
            state.items.getOrNull(pagerState.currentPage)?.let { video ->
                PluginMenuSheet(
                    entries = state.pluginMenu,
                    onSelect = { entry ->
                        viewModel.runPluginAction(entry, video)
                        videoMenuVisible = false
                    },
                    onDismiss = { videoMenuVisible = false },
                )
            }
        }

        state.message?.let { message ->
            LaunchedEffect(message) {
                delay(2200)
                viewModel.consumeMessage()
            }
            Surface(
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
            ) {
                Text(
                    text = message,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VideoPage(
    video: VideoPost,
    active: Boolean,
    config: CustomizationConfig,
    playerManager: VideoPlayerManager,
    onTap: () -> Unit,
    onDoubleTap: () -> Unit,
    onLongPressStart: () -> Unit,
    onLongPressEnd: () -> Unit,
    onSeek: (Long) -> Unit,
) {
    val context = LocalContext.current
    val exoPlayer = remember(video.id, video.streamUrl) {
        if (video.streamUrl.isBlank()) null
        else playerManager.playerFor(video.id, video.streamUrl)
    }
    var heartScale by remember { mutableFloatStateOf(0f) }
    val animatedScale by animateFloatAsState(
        targetValue = heartScale,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
        label = "heart",
    )

    LaunchedEffect(active, video.id, exoPlayer) {
        if (exoPlayer != null) {
            if (active) playerManager.play(video.id) else exoPlayer.pause()
        }
    }

    Box(Modifier.fillMaxSize()) {
        AsyncImage(
            model = video.coverUrl,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        )
        if (exoPlayer != null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        this.player = exoPlayer
                    }
                },
                update = { view -> view.player = exoPlayer },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // одинарный тап / двойной тап / долгое нажатие
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(video.id, config.doubleTapAction, config.longPressAction) {
                    var longPressFired = false
                    detectTapGestures(
                        onTap = {
                            if (!longPressFired) onTap()
                            longPressFired = false
                        },
                        onDoubleTap = {
                            heartScale = 1.15f
                            onDoubleTap()
                        },
                        onPress = {
                            longPressFired = false
                            val releasedEarly = withTimeoutOrNull(350L) { tryAwaitRelease() }
                            if (releasedEarly == null) {
                                longPressFired = true
                                onLongPressStart()
                                tryAwaitRelease()
                                onLongPressEnd()
                            }
                        },
                    )
                },
        )

        // перемотка / яркость и громкость
        if (config.swipeMode != SwipeGestureMode.NONE) {
            var dragTotal by remember { mutableFloatStateOf(0f) }
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(config.swipeMode, video.id) {
                        detectHorizontalDragGestures(
                            onDragStart = { dragTotal = 0f },
                            onDragEnd = {
                                val seconds = (dragTotal / size.width) * 30f
                                if (abs(seconds) > 0.6f) onSeek((seconds * 1000).toLong())
                                dragTotal = 0f
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                when (config.swipeMode) {
                                    SwipeGestureMode.SEEK -> dragTotal += dragAmount
                                    SwipeGestureMode.BRIGHTNESS_VOLUME -> {
                                        val activity = context.findActivity() ?: return@detectHorizontalDragGestures
                                        val delta = dragAmount / size.width
                                        if (change.position.y > size.height / 2f) {
                                            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                                            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                            val next = (audio.getStreamVolume(AudioManager.STREAM_MUSIC) + delta * max * 2)
                                                .toInt()
                                                .coerceIn(0, max)
                                            audio.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                                        } else {
                                            val attrs = activity.window.attributes
                                            val current = if (attrs.screenBrightness < 0f) 0.5f else attrs.screenBrightness
                                            attrs.screenBrightness = (current + delta).coerceIn(0.02f, 1f)
                                            activity.window.attributes = attrs
                                        }
                                    }
                                    SwipeGestureMode.NONE -> Unit
                                }
                            },
                        )
                    },
            )
        }

        if (animatedScale > 0.01f) {
            Icon(
                imageVector = Icons.Filled.Favorite,
                contentDescription = null,
                tint = Color(0xFFFF4D6D),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(120.dp)
                    .graphicsLayer {
                        scaleX = animatedScale
                        scaleY = animatedScale
                        alpha = (1.15f - animatedScale).coerceIn(0f, 1f)
                    },
            )
        }
    }

    LaunchedEffect(heartScale) {
        if (heartScale > 0f) {
            delay(420)
            heartScale = 0f
        }
    }
}

@Composable
private fun VideoProgress(
    playerManager: VideoPlayerManager,
    videoId: String,
    modifier: Modifier = Modifier,
) {
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }

    LaunchedEffect(videoId) {
        while (isActive) {
            position = playerManager.currentPositionMs()
            duration = playerManager.durationMs()
            delay(250)
        }
    }

    val fraction = if (duration > 0L) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    LinearProgressIndicator(
        progress = { fraction },
        modifier = modifier
            .fillMaxWidth()
            .height(2.dp),
        color = Color.White.copy(alpha = 0.85f),
        trackColor = Color.White.copy(alpha = 0.18f),
        drawStopIndicator = {},
    )
}

@Composable
private fun FeedTopBar(
    username: String,
    ghostMode: Boolean,
    speed: Float,
    onGhost: () -> Unit,
    onSpeed: () -> Unit,
    onPip: () -> Unit,
    onRefresh: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.30f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Near",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Black,
            color = Color.White,
        )
        Text(
            text = "Tok",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(10.dp))
        if (username.isNotBlank()) {
            Text(
                text = "@$username",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.7f),
            )
        }
        Spacer(Modifier.weight(1f))
        TopBarIcon(
            icon = Icons.Outlined.VisibilityOff,
            contentDescription = "Ghost Mode",
            active = ghostMode,
            onClick = onGhost,
        )
        Surface(
            onClick = onSpeed,
            shape = CircleShape,
            color = Color.White.copy(alpha = 0.12f),
        ) {
            Text(
                text = "${trimSpeed(speed)}x",
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
            )
        }
        Spacer(Modifier.width(4.dp))
        TopBarIcon(Icons.Outlined.PictureInPictureAlt, "PiP", false, onPip)
        TopBarIcon(Icons.Outlined.Autorenew, "Обновить", false, onRefresh)
        TopBarIcon(
            icon = Icons.Outlined.Settings,
            contentDescription = "Настройки",
            active = false,
            onClick = onSettings,
        )
    }
}

@Composable
private fun TopBarIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = Modifier.size(36.dp)) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun FeedEmptyState(
    message: String,
    onRetry: () -> Unit,
    onLogin: () -> Unit,
    onWebFeed: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "NearTok",
            style = MaterialTheme.typography.displayMedium,
            color = Color.White,
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.7f),
            modifier = Modifier.padding(top = 8.dp),
        )
        Surface(
            onClick = onLogin,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 20.dp),
        ) {
            Text(
                text = "Войти в TikTok",
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.labelLarge,
            )
        }
        Surface(
            onClick = onWebFeed,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.8f),
            modifier = Modifier.padding(top = 10.dp),
        ) {
            Text(
                text = "Открыть веб-ленту",
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelLarge,
            )
        }
        Surface(
            onClick = onRetry,
            shape = CircleShape,
            color = Color.Transparent,
            modifier = Modifier.padding(top = 4.dp),
        ) {
            Text(
                text = "Повторить",
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
                color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

private fun trimSpeed(value: Float): String =
    if (value == value.toInt().toFloat()) value.toInt().toString() else String.format("%.1f", value)

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

internal fun enterPip(context: Context) {
    (context.findActivity() as? MainActivity)?.enterPipMode()
}
