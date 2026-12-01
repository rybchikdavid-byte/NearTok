@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.neartok.app.presentation.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.neartok.app.core.model.Comment
import com.neartok.app.core.model.DownloadKind
import com.neartok.app.core.model.PluginMenuEntry
import com.neartok.app.core.model.VideoPost
import com.neartok.app.core.util.formatBytes
import com.neartok.app.core.util.formatCount
import com.neartok.app.core.util.formatDate
import com.neartok.app.core.util.formatDuration
import com.neartok.app.core.util.timeAgo
import com.neartok.app.presentation.components.Avatar
import com.neartok.app.presentation.components.GlassSurface
import com.neartok.app.presentation.customization.CustomizationConfig
import java.text.NumberFormat
import java.util.Locale

// ---------------------------------------------------------------------------
// Нижний оверлей: автор, описание, музыка, статистика
// ---------------------------------------------------------------------------

@Composable
fun VideoInfoOverlay(
    video: VideoPost,
    alpha: Float,
    config: CustomizationConfig,
    onOpenAccounts: () -> Unit,
    onSeekTo: (Long) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var followed by remember(video.author.id) { mutableStateOf(false) }
    val annotated = remember(video.description) { buildTimestampedText(video.description) }

    Column(
        modifier = Modifier
            .graphicsLayer { this.alpha = alpha }
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 84.dp, bottom = 104.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box {
                Avatar(
                    url = video.author.avatarUrl,
                    size = 42.dp,
                    modifier = Modifier.clickable(onClick = onOpenAccounts),
                )
                if (config.showFollow) {
                    Surface(
                        onClick = { followed = !followed },
                        shape = CircleShape,
                        color = if (followed) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(top = 30.dp)
                            .size(18.dp),
                    ) {
                        Icon(
                            imageVector = if (followed) Icons.Filled.Check else Icons.Filled.Add,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.padding(2.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = video.author.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    if (video.author.verified) {
                        Icon(
                            imageVector = Icons.Filled.Verified,
                            contentDescription = "Проверенный автор",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier
                                .padding(start = 4.dp)
                                .size(16.dp),
                        )
                    }
                }
                Text(
                    text = buildString {
                        append('@')
                        append(video.author.username.ifBlank { "neartok" })
                        if (video.author.followerCount > 0) {
                            append(" • ")
                            append(video.author.followerCount.formatCount())
                            append(" подписчиков")
                        }
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.72f),
                )
            }
            IconButton(
                onClick = { clipboard.setText(AnnotatedString(video.description)) },
                modifier = Modifier.size(30.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = "Копировать описание",
                    tint = Color.White.copy(alpha = 0.65f),
                    modifier = Modifier.size(15.dp),
                )
            }
        }

        if (video.description.isNotBlank()) {
            ClickableText(
                text = annotated,
                style = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
                maxLines = 4,
                modifier = Modifier
                    .padding(top = 10.dp),
                onClick = { offset ->
                    annotated.getStringAnnotations("ts", offset, offset)
                        .firstOrNull()
                        ?.item
                        ?.let { parseTimestampMs(it) }
                        ?.let(onSeekTo)
                },
            )
        }

        if (config.showMusic && (video.music.title.isNotBlank() || video.music.author.isNotBlank())) {
            Row(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.34f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.MusicNote,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = listOf(video.music.title, video.music.author)
                        .filter { it.isNotBlank() }
                        .joinToString(" • "),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (config.showStats) {
            Row(
                modifier = Modifier.padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatPill("${video.stats.views.formatCount()} просмотров")
                StatPill("${video.bitrateKbps} кбит/с")
                if (video.region.isNotBlank()) StatPill(video.region)
                StatPill(video.createdAt.timeAgo())
            }
        }
    }
}

@Composable
private fun StatPill(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelSmall,
        color = Color.White.copy(alpha = 0.88f),
    )
}

// ---------------------------------------------------------------------------
// Правая колонка действий
// ---------------------------------------------------------------------------

@Composable
fun ActionRail(
    video: VideoPost,
    config: CustomizationConfig,
    alpha: Float,
    onLike: () -> Unit,
    onComments: () -> Unit,
    onShare: () -> Unit,
    onDownload: () -> Unit,
    onAiFigure: () -> Unit,
    onStats: () -> Unit,
    showPluginMenu: Boolean,
    onPluginMenu: () -> Unit,
) {
    val size = config.actionButtonSizeDp.dp
    Column(
        modifier = Modifier
            .graphicsLayer { this.alpha = alpha }
            .padding(end = config.actionRailPaddingDp.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(config.actionButtonSpacingDp.dp),
    ) {
        if (config.showLike) {
            ActionButton(
                icon = if (video.liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                label = video.stats.likes.formatCount(),
                tint = if (video.liked) Color(0xFFFF4D6D) else Color.White,
                size = size,
                iconSize = config.actionIconSizeDp.dp,
                onClick = onLike,
            )
        }
        if (config.showComments) {
            ActionButton(
                icon = Icons.Outlined.ChatBubbleOutline,
                label = video.stats.comments.formatCount(),
                size = size,
                iconSize = config.actionIconSizeDp.dp,
                onClick = onComments,
            )
        }
        if (config.showShare) {
            ActionButton(
                icon = Icons.Outlined.Share,
                label = video.stats.shares.formatCount(),
                size = size,
                iconSize = config.actionIconSizeDp.dp,
                onClick = onShare,
            )
        }
        if (config.showDownload) {
            ActionButton(
                icon = Icons.Outlined.Download,
                label = "Скачать",
                size = size,
                iconSize = config.actionIconSizeDp.dp,
                onClick = onDownload,
            )
        }
        if (config.showAiFigure) {
            ActionButton(
                icon = Icons.Outlined.AutoAwesome,
                label = "ИИ",
                tint = MaterialTheme.colorScheme.tertiary,
                size = size,
                iconSize = config.actionIconSizeDp.dp,
                onClick = onAiFigure,
            )
        }
        if (config.showStats) {
            ActionButton(
                icon = Icons.Outlined.Insights,
                label = "Инсайты",
                size = size,
                iconSize = config.actionIconSizeDp.dp,
                onClick = onStats,
            )
        }
        if (showPluginMenu) {
            ActionButton(
                icon = Icons.Outlined.Extension,
                label = "Плагины",
                tint = MaterialTheme.colorScheme.tertiary,
                size = size,
                iconSize = config.actionIconSizeDp.dp,
                onClick = onPluginMenu,
            )
        }
        Avatar(url = video.music.coverUrl.ifBlank { video.author.avatarUrl }, size = 34.dp)
    }
}

@Composable
private fun ActionButton(
    icon: ImageVector,
    label: String,
    size: Dp,
    iconSize: Dp,
    tint: Color = Color.White,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.36f),
            modifier = Modifier.size(size),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier.size(iconSize),
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.92f),
            maxLines = 1,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

// ---------------------------------------------------------------------------
// Комментарии
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsSheet(
    comments: List<Comment>,
    loading: Boolean,
    onDismiss: () -> Unit,
    onLike: (String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Комментарии",
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = comments.size.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            if (loading) {
                Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.CircularProgressIndicator()
                }
            } else if (comments.isEmpty()) {
                Text(
                    text = "Комментариев пока нет",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.height(420.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 16.dp,
                        vertical = 12.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(comments, key = { it.id }) { comment ->
                        CommentRow(comment = comment, onLike = { onLike(comment.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentRow(comment: Comment, onLike: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    Row(Modifier.fillMaxWidth()) {
        Avatar(url = comment.avatarUrl, size = 36.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = comment.nickname.ifBlank { comment.username },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = comment.text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .combinedClickable(
                        onClick = {},
                        onLongClick = { clipboard.setText(AnnotatedString(comment.text)) },
                    ),
            )
            Text(
                text = comment.createdAt.timeAgo() + if (comment.replyCount > 0) " • ${comment.replyCount} ответов" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            IconButton(onClick = onLike, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = if (comment.liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = null,
                    tint = if (comment.liked) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = comment.likes.formatCount(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Инсайты
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsSheet(video: VideoPost, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val exact = remember { NumberFormat.getIntegerInstance(Locale.getDefault()) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
        ) {
            Text("Инсайты ролика", style = MaterialTheme.typography.titleLarge)
            Text(
                text = video.id,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            StatRow("Просмотры", exact.format(video.stats.views))
            StatRow("Лайки", exact.format(video.stats.likes))
            StatRow("Комментарии", exact.format(video.stats.comments))
            StatRow("Репосты", exact.format(video.stats.shares))
            StatRow("Скачивания", exact.format(video.stats.downloads))
            StatRow("Опубликовано", video.createdAt.formatDate())
            StatRow("Регион автора", video.author.region.ifBlank { video.region.ifBlank { "—" } })
            StatRow("Битрейт", "${video.bitrateKbps} кбит/с")
            StatRow(
                "Разрешение",
                video.bestVariant?.let { "${it.width}×${it.height}" } ?: "—",
            )
            StatRow("Длительность", video.durationMs.formatDuration())
            video.bestVariant?.size?.takeIf { it > 0 }?.let { StatRow("Размер", it.formatBytes()) }
            StatRow("Подписи", if (video.subtitlesUrl.isNotBlank()) "есть" else "нет")
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

// ---------------------------------------------------------------------------
// Скорость
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeedSheet(current: Float, onSelect: (Float) -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 4.dp),
        ) {
            Text("Скорость воспроизведения", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(10.dp))
            speeds.forEach { speed ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSelect(speed) }
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (speed == speed.toInt().toFloat()) "${speed.toInt()}x"
                        else "${speed}x",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    if (kotlin.math.abs(current - speed) < 0.01f) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Меню видео от .bip-плагинов (хук video_menu)
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginMenuSheet(
    entries: List<PluginMenuEntry>,
    onSelect: (PluginMenuEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text("Действия плагинов", style = MaterialTheme.typography.titleLarge)
            Text(
                text = "${entries.size} пунктов от подключённых .bip",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            entries.take(20).forEach { entry ->
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clickable { onSelect(entry) },
                    shape = RoundedCornerShape(18.dp),
                    alpha = 0.55f,
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Extension,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(entry.title, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = entry.id.substringBefore(':'),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = Icons.Outlined.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Загрузки
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadSheet(
    video: VideoPost,
    onDismiss: () -> Unit,
    onDownload: (DownloadKind) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text("Скачать", style = MaterialTheme.typography.titleLarge)
            Text(
                text = video.bestVariant?.let {
                    "Видео ${it.quality.ifBlank { "best" }} • ${it.bitrate / 1000} кбит/с без водяного знака"
                } ?: "Доступен только поток",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            DownloadRow(
                icon = Icons.Outlined.Movie,
                title = "Видео MP4",
                subtitle = "Максимальный доступный битрейт",
                onClick = { onDownload(DownloadKind.VIDEO) },
            )
            DownloadRow(
                icon = Icons.Outlined.MusicNote,
                title = "Аудио M4A",
                subtitle = "Дорожка извлекается без перекодирования",
                onClick = { onDownload(DownloadKind.AUDIO) },
            )
            DownloadRow(
                icon = Icons.Outlined.Image,
                title = "Обложка",
                subtitle = "Кадр в исходном разрешении",
                enabled = video.coverUrl.isNotBlank(),
                onClick = { onDownload(DownloadKind.COVER) },
            )
            DownloadRow(
                icon = Icons.Outlined.Subtitles,
                title = "Субтитры SRT",
                subtitle = if (video.subtitlesUrl.isBlank()) "У ролика нет подписей" else "Автоматические субтитры TikTok",
                enabled = video.subtitlesUrl.isNotBlank(),
                onClick = { onDownload(DownloadKind.SUBTITLES) },
            )
            Text(
                text = "Файлы сохраняются в Movies/NearTok, Music/NearTok и Download/NearTok.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

@Composable
private fun DownloadRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        alpha = if (enabled) 0.55f else 0.25f,
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Таймкоды
// ---------------------------------------------------------------------------

private val TIMESTAMP_REGEX = Regex("(?<!\\d)(\\d{1,2}):([0-5]\\d)(?!\\d)")

fun buildTimestampedText(text: String): AnnotatedString = buildAnnotatedString {
    append(text)
    TIMESTAMP_REGEX.findAll(text).forEach { match ->
        addStringAnnotation("ts", match.value, match.range.first, match.range.last + 1)
        addStyle(
            SpanStyle(
                color = Color(0xFF9BE7FF),
                fontWeight = FontWeight.SemiBold,
                textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
            ),
            match.range.first,
            match.range.last + 1,
        )
    }
}

fun parseTimestampMs(raw: String): Long? {
    val parts = raw.split(':')
    if (parts.size != 2) return null
    val minutes = parts[0].toLongOrNull() ?: return null
    val seconds = parts[1].toLongOrNull() ?: return null
    return (minutes * 60L + seconds) * 1000L
}
