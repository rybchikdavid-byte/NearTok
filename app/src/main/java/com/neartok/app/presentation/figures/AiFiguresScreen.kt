@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.neartok.app.presentation.figures

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.neartok.app.core.model.AiFigure
import com.neartok.app.core.util.formatBytes
import com.neartok.app.presentation.components.EmptyState
import com.neartok.app.presentation.components.GlassSurface
import java.io.File

@Composable
fun AiFiguresScreen(
    viewModel: AiFiguresViewModel = hiltViewModel(),
) {
    val figures by viewModel.figures.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    var detailFor by remember { mutableStateOf<AiFigure?>(null) }
    var deleteFor by remember { mutableStateOf<AiFigure?>(null) }
    var sendFor by remember { mutableStateOf<AiFigure?>(null) }
    var selectedVideo by remember { mutableStateOf<Uri?>(null) }
    var selectedAudio by remember { mutableStateOf<Uri?>(null) }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::import)
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        selectedVideo = uri
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        selectedAudio = uri
    }

    LaunchedEffect(state.message, state.error) {
        val text = state.message ?: state.error ?: return@LaunchedEffect
        snackbar.showSnackbar(text)
        viewModel.consumeMessage()
    }

    LaunchedEffect(state.exportedFile) {
        val file = state.exportedFile ?: return@LaunchedEffect
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Экспорт фигуры"))
        }
        viewModel.clearExport()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Фигуры для ИИ", fontWeight = FontWeight.Bold)
                        Text(
                            text = "${figures.size} в каталоге • ${if (config.aiEndpoint.isBlank()) "сервер не задан" else "сервер готов"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { zipPicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                icon = {
                    if (state.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Filled.Add, contentDescription = null)
                },
                text = { Text("Импорт пакета") },
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 110.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                FigureIntro(
                    endpoint = config.aiEndpoint,
                    onPick = { zipPicker.launch(arrayOf("*/*")) },
                )
            }

            if (figures.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(
                        icon = Icons.Outlined.AutoAwesome,
                        title = "Каталог пуст",
                        message = "Импортируйте ZIP с figure.json, превью, 3D-моделью, голосовым профилем и референсами.",
                        actionLabel = "Выбрать ZIP",
                        onAction = { zipPicker.launch(arrayOf("*/*")) },
                    )
                }
            }

            items(figures, key = { it.id }) { figure ->
                FigureCard(
                    figure = figure,
                    preview = viewModel.fileFor(figure.id, figure.previewFile),
                    onClick = { detailFor = figure },
                )
            }
        }
    }

    detailFor?.let { figure ->
        FigureDetailDialog(
            figure = figure,
            preview = viewModel.fileFor(figure.id, figure.previewFile),
            onSend = {
                selectedVideo = null
                selectedAudio = null
                sendFor = figure
            },
            onExport = {
                viewModel.export(figure.id)
                detailFor = null
            },
            onDelete = {
                deleteFor = figure
                detailFor = null
            },
            onDismiss = { detailFor = null },
        )
    }

    sendFor?.let { figure ->
        SendDialog(
            figure = figure,
            endpoint = config.aiEndpoint,
            video = selectedVideo,
            audio = selectedAudio,
            busy = state.busy,
            onPickVideo = { videoPicker.launch(arrayOf("video/*")) },
            onPickAudio = { audioPicker.launch(arrayOf("audio/*")) },
            onSend = {
                val video = selectedVideo
                if (video != null) {
                    viewModel.sendToServer(figure.id, video, selectedAudio)
                    sendFor = null
                }
            },
            onDismiss = { sendFor = null },
        )
    }

    deleteFor?.let { figure ->
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            title = { Text("Удалить фигуру?") },
            text = { Text("«${figure.name}» и все её файлы будут удалены с устройства.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(figure.id)
                    deleteFor = null
                }) { Text("Удалить") }
            },
            dismissButton = {
                TextButton(onClick = { deleteFor = null }) { Text("Отмена") }
            },
        )
    }
}

@Composable
private fun FigureIntro(endpoint: String, onPick: () -> Unit) {
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        shape = RoundedCornerShape(26.dp),
        alpha = 0.66f,
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.tertiaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Пакеты фигур", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "figure.json • preview • model • voice • config • refs",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onPick) { Text("ZIP") }
            }
            Text(
                text = if (endpoint.isBlank()) {
                    "Отправка на ИИ: укажите endpoint в Настройках → ИИ-сервер."
                } else {
                    "Отправка на ИИ: $endpoint"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (endpoint.isBlank()) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun FigureCard(figure: AiFigure, preview: File?, onClick: () -> Unit) {
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        alpha = 0.58f,
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                if (preview != null) {
                    AsyncImage(
                        model = preview,
                        contentDescription = figure.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Image,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(36.dp),
                    )
                }
                if (figure.modelFile.isNotBlank()) {
                    Text(
                        text = figure.modelFile.substringAfterLast('.').uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            Column(Modifier.padding(10.dp)) {
                Text(
                    text = figure.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = figure.tags.take(2).joinToString(" • ").ifBlank { "без тегов" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun FigureDetailDialog(
    figure: AiFigure,
    preview: File?,
    onSend: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(figure.name) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (preview != null) {
                    AsyncImage(
                        model = preview,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1.4f)
                            .clip(RoundedCornerShape(18.dp)),
                    )
                }
                if (figure.description.isNotBlank()) {
                    Text(
                        text = figure.description,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
                if (figure.tags.isNotEmpty()) {
                    Text(
                        text = figure.tags.joinToString("  ") { "#$it" },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                figure.modelFile.takeIf { it.isNotBlank() }?.let { FileRow(Icons.Outlined.Movie, "Модель", it) }
                figure.voiceFile.takeIf { it.isNotBlank() }?.let { FileRow(Icons.Outlined.MusicNote, "Голос", it) }
                figure.configFile.takeIf { it.isNotBlank() }?.let { FileRow(Icons.Outlined.FileDownload, "Конфиг", it) }
                if (figure.referenceFiles.isNotEmpty()) {
                    FileRow(Icons.Outlined.Image, "Референсы", "${figure.referenceFiles.size} файлов")
                }
                Row(
                    modifier = Modifier.padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(onClick = onSend) { Text("Отправить") }
                    TextButton(onClick = onExport) { Text("Экспорт") }
                    TextButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Удалить", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Закрыть") }
        },
    )
}

@Composable
private fun FileRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String) {
    Row(
        modifier = Modifier.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SendDialog(
    figure: AiFigure,
    endpoint: String,
    video: Uri?,
    audio: Uri?,
    busy: Boolean,
    onPickVideo: () -> Unit,
    onPickAudio: () -> Unit,
    onSend: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Отправить на сервер") },
        text = {
            Column {
                Text(
                    text = "Фигура «${figure.name}» уйдёт вместе с видео и, если выбрано, аудио на настроенный endpoint.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (endpoint.isBlank()) {
                    Text(
                        text = "Endpoint не задан. Откройте Настройки → ИИ-сервер и укажите URL.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = onPickVideo) {
                    Icon(Icons.Outlined.Movie, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(video?.lastPathSegment?.substringAfterLast('/') ?: "Выбрать видео")
                }
                TextButton(onClick = onPickAudio) {
                    Icon(Icons.Outlined.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(audio?.lastPathSegment?.substringAfterLast('/') ?: "Аудио (необязательно)")
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onSend,
                enabled = !busy && video != null && endpoint.isNotBlank(),
            ) {
                Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (busy) "Отправка…" else "Отправить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        },
    )
}
