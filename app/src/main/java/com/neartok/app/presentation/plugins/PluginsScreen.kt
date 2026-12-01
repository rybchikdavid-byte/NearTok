@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.neartok.app.presentation.plugins

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.neartok.app.core.model.InstalledPlugin
import com.neartok.app.core.model.PluginLogEntry
import com.neartok.app.core.model.PluginMenuEntry
import com.neartok.app.core.util.formatDate
import com.neartok.app.presentation.components.EmptyState
import com.neartok.app.presentation.components.GlassSurface
import java.io.File

@Composable
fun PluginsScreen(
    viewModel: PluginsViewModel = hiltViewModel(),
) {
    val plugins by viewModel.plugins.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    var logsFor by remember { mutableStateOf<InstalledPlugin?>(null) }
    var deleteFor by remember { mutableStateOf<InstalledPlugin?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::install)
    }

    LaunchedEffect(state.message, state.error) {
        val text = state.message ?: state.error ?: return@LaunchedEffect
        snackbar.showSnackbar(text)
        viewModel.consumeMessage()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Плагины .bip", fontWeight = FontWeight.Bold)
                        Text(
                            text = "${plugins.size} установлено • ${plugins.count { it.enabled }} активно",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                ),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { picker.launch(arrayOf("*/*")) },
                icon = {
                    if (state.installing) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Add, contentDescription = null)
                    }
                },
                text = { Text(if (state.installing) "Установка…" else "Импорт .bip") },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { EngineCard(onDocs = { picker.launch(arrayOf("*/*")) }) }

            if (plugins.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Outlined.Extension,
                        title = "Пока пусто",
                        message = "Импортируйте .bip — ZIP с manifest.json, main.js или classes.dex и папкой assets.",
                        actionLabel = "Выбрать файл",
                        onAction = { picker.launch(arrayOf("*/*")) },
                    )
                }
            }

            items(plugins, key = { it.id }) { plugin ->
                PluginCard(
                    plugin = plugin,
                    logsCount = logs.count { it.pluginId == plugin.id },
                    onToggle = { viewModel.setEnabled(plugin.id, it) },
                    onLogs = { logsFor = plugin },
                    onDelete = { deleteFor = plugin },
                    onSettings = { entry -> viewModel.runSettings(plugin.id, entry) },
                )
            }

            item {
                Text(
                    text = "Плагины выполняются в песочнице: JS — QuickJS, DEX — отдельный DexClassLoader. " +
                        "Сетевые, ленточные и цветовые хуки включаются только с разрешениями из manifest.json.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
    }

    logsFor?.let { plugin ->
        LogsDialog(
            plugin = plugin,
            entries = logs.filter { it.pluginId == plugin.id },
            onClear = { viewModel.clearLogs(plugin.id) },
            onDismiss = { logsFor = null },
        )
    }

    deleteFor?.let { plugin ->
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            title = { Text("Удалить плагин?") },
            text = { Text("${plugin.manifest.name} будет удалён вместе с настройками и логами.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.uninstall(plugin.id)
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
private fun EngineCard(onDocs: () -> Unit) {
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        alpha = 0.72f,
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Extension,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("NearTok Plugin Engine", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "manifest.json • JS / DEX • assets",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onDocs) { Text("Файл") }
            }
            Text(
                text = "Хуки: сеть, лента, меню видео, настройки, палитра Material 3, подпись запросов, сообщения.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun PluginCard(
    plugin: InstalledPlugin,
    logsCount: Int,
    onToggle: (Boolean) -> Unit,
    onLogs: () -> Unit,
    onDelete: () -> Unit,
    onSettings: (PluginMenuEntry) -> Unit,
) {
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        alpha = if (plugin.enabled) 0.72f else 0.38f,
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PluginIcon(plugin)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = plugin.manifest.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (plugin.palette != null) {
                            Icon(
                                imageVector = Icons.Outlined.Palette,
                                contentDescription = "Своя палитра",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .size(16.dp),
                            )
                        }
                    }
                    Text(
                        text = "v${plugin.manifest.version} • ${plugin.manifest.author.ifBlank { "неизвестный автор" }} • ${plugin.manifest.type.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = plugin.enabled, onCheckedChange = onToggle)
            }

            if (plugin.manifest.description.isNotBlank()) {
                Text(
                    text = plugin.manifest.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }

            if (plugin.manifest.permissions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    plugin.manifest.permissions.forEach { permission ->
                        PermissionChip(permission)
                    }
                }
            }

            if (plugin.manifest.settings.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    plugin.manifest.settings.forEach { entry ->
                        TextButton(
                            onClick = { onSettings(entry) },
                            enabled = plugin.enabled,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(entry.title.ifBlank { entry.id })
                        }
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${plugin.manifest.hooks.size} хуков • ${plugin.installedAt.formatDate()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onLogs) {
                    Icon(
                        imageVector = Icons.Outlined.BugReport,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (logsCount > 0) "Логи ($logsCount)" else "Логи")
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = "Удалить",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            plugin.lastError?.let { error ->
                Text(
                    text = error,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun PluginIcon(plugin: InstalledPlugin) {
    val path = plugin.iconPath
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        if (path != null && File(path).isFile) {
            AsyncImage(
                model = File(path),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.Extension,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun PermissionChip(permission: String) {
    val label = when (permission) {
        "network" -> "сеть"
        "feed" -> "лента"
        "ui" -> "интерфейс"
        "storage" -> "файлы"
        "signature" -> "подпись"
        "messages" -> "сообщения"
        else -> permission
    }
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f))
            .padding(horizontal = 9.dp, vertical = 3.dp),
    )
}

@Composable
private fun LogsDialog(
    plugin: InstalledPlugin,
    entries: List<PluginLogEntry>,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Логи • ${plugin.manifest.name}") },
        text = {
            if (entries.isEmpty()) {
                Text(
                    text = "Ошибок нет. Плагин ещё не выводил сообщений.",
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(entries.takeLast(200).reversed()) { entry ->
                        Column {
                            Text(
                                text = "${entry.time.formatDate()} • ${entry.level}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (entry.level == "error") MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = entry.message,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Закрыть") }
        },
        dismissButton = {
            TextButton(onClick = onClear) { Text("Очистить") }
        },
    )
}
