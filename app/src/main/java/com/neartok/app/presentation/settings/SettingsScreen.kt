package com.neartok.app.presentation.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Message
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neartok.app.core.model.DownloadKind
import com.neartok.app.core.model.DownloadRecord
import com.neartok.app.core.model.InstalledPlugin
import com.neartok.app.core.model.PluginPaletteSpec
import com.neartok.app.core.util.formatBytes
import com.neartok.app.core.util.formatCount
import com.neartok.app.core.util.formatDate
import com.neartok.app.presentation.customization.CustomizationConfig
import com.neartok.app.presentation.customization.DoubleTapAction
import com.neartok.app.presentation.customization.LongPressAction
import com.neartok.app.presentation.customization.SwipeGestureMode
import com.neartok.app.presentation.customization.ThemeMode

private typealias Update = ((CustomizationConfig) -> CustomizationConfig) -> Unit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenArchive: () -> Unit,
    onOpenAccounts: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val progress by viewModel.downloadProgress.collectAsStateWithLifecycle()
    val archived by viewModel.archivedMessages.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val plugins by viewModel.plugins.collectAsStateWithLifecycle()
    val palettes by viewModel.palettes.collectAsStateWithLifecycle()

    val update: Update = { block -> viewModel.update(block) }

    var accentDialog by remember { mutableStateOf(false) }
    var paletteDialog by remember { mutableStateOf(false) }
    var keywordsDialog by remember { mutableStateOf(false) }
    var regionDialog by remember { mutableStateOf(false) }
    var aiDialog by remember { mutableStateOf(false) }
    var resetDialog by remember { mutableStateOf(false) }
    var gestureDialog by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Настройки", fontWeight = FontWeight.Bold)
                        Text(
                            text = "NearTok ${viewModel.version} • Material You",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 120.dp),
        ) {
            item {
                AppearanceSection(
                    config = config,
                    plugins = plugins,
                    palettes = palettes,
                    update = update,
                    onAccent = { accentDialog = true },
                    onPalette = { paletteDialog = true },
                )
            }
            item { OverlaySection(config, update) }
            item { TypographySection(config, update) }
            item { GestureSection(config, update, onDialog = { gestureDialog = it }) }
            item {
                FeedSettingsSection(
                    config = config,
                    update = update,
                    onKeywords = { keywordsDialog = true },
                )
            }
            item {
                RegionSection(
                    config = config,
                    update = update,
                    onDetails = { regionDialog = true },
                )
            }
            item { PlayerSection(config, update) }
            item { AiSection(config, onOpen = { aiDialog = true }) }
            item {
                MessagesSection(
                    config = config,
                    update = update,
                    archivedCount = archived.size,
                    onOpenArchive = onOpenArchive,
                    onClear = viewModel::clearArchive,
                )
            }
            item {
                DownloadsSection(
                    downloads = downloads,
                    progress = progress,
                    onClear = viewModel::clearDownloads,
                )
            }
            item {
                AboutSection(
                    version = viewModel.version,
                    sessionsCount = sessions.size,
                    onOpenAccounts = onOpenAccounts,
                    onReset = { resetDialog = true },
                )
            }
        }
    }

    if (accentDialog) {
        AccentDialog(
            current = config.accentColor,
            onSelect = { color -> update { it.copy(accentColor = color) } },
            onDismiss = { accentDialog = false },
        )
    }

    if (paletteDialog) {
        val options = buildList {
            add("" to "Системная / акцент")
            palettes.forEach { (id, palette) ->
                val plugin = plugins.firstOrNull { it.id == id }
                add(id to (plugin?.manifest?.name ?: palette.name))
            }
        }
        ChoiceDialog(
            title = "Палитра плагина",
            options = options,
            selected = config.pluginThemeId.orEmpty(),
            onSelect = { id -> update { it.copy(pluginThemeId = id.ifBlank { null }) } },
            onDismiss = { paletteDialog = false },
        )
    }

    if (keywordsDialog) {
        KeywordsDialog(
            keywords = config.blockedKeywords,
            onSave = { list -> update { it.copy(blockedKeywords = list) } },
            onDismiss = { keywordsDialog = false },
        )
    }

    if (regionDialog) {
        RegionDialog(
            current = config.toRegionConfig(),
            onSave = { region ->
                update {
                    it.copy(
                        region = region.region,
                        mcc = region.mcc,
                        mnc = region.mnc,
                        carrierRegion = region.carrierRegion,
                        sysRegion = region.sysRegion,
                    )
                }
            },
            onDismiss = { regionDialog = false },
        )
    }

    if (aiDialog) {
        AiServerDialog(
            endpoint = config.aiEndpoint,
            apiKey = config.aiApiKey,
            onSave = { endpoint, key ->
                update { it.copy(aiEndpoint = endpoint, aiApiKey = key) }
            },
            onDismiss = { aiDialog = false },
        )
    }

    if (resetDialog) {
        ConfirmResetDialog(
            onConfirm = viewModel::reset,
            onDismiss = { resetDialog = false },
        )
    }

    when (gestureDialog) {
        "double" -> ChoiceDialog(
            title = "Двойной тап",
            options = listOf(
                DoubleTapAction.LIKE.name to "Лайк",
                DoubleTapAction.PLAY_PAUSE.name to "Пауза / воспроизведение",
                DoubleTapAction.NONE.name to "Ничего",
            ),
            selected = config.doubleTapAction.name,
            onSelect = { key ->
                DoubleTapAction.entries.firstOrNull { it.name == key }?.let { action ->
                    update { it.copy(doubleTapAction = action) }
                }
            },
            onDismiss = { gestureDialog = null },
        )
        "long" -> ChoiceDialog(
            title = "Долгое нажатие",
            options = listOf(
                LongPressAction.SPEED_2X.name to "Ускорение 2x",
                LongPressAction.PAUSE.name to "Пауза",
                LongPressAction.NONE.name to "Ничего",
            ),
            selected = config.longPressAction.name,
            onSelect = { key ->
                LongPressAction.entries.firstOrNull { it.name == key }?.let { action ->
                    update { it.copy(longPressAction = action) }
                }
            },
            onDismiss = { gestureDialog = null },
        )
        "swipe" -> ChoiceDialog(
            title = "Горизонтальный свайп",
            options = listOf(
                SwipeGestureMode.SEEK.name to "Перемотка",
                SwipeGestureMode.BRIGHTNESS_VOLUME.name to "Яркость / громкость",
                SwipeGestureMode.NONE.name to "Выключено",
            ),
            selected = config.swipeMode.name,
            onSelect = { key ->
                SwipeGestureMode.entries.firstOrNull { it.name == key }?.let { mode ->
                    update { it.copy(swipeMode = mode) }
                }
            },
            onDismiss = { gestureDialog = null },
        )
    }
}

// ---------------------------------------------------------------------------
// Секции
// ---------------------------------------------------------------------------

@Composable
private fun AppearanceSection(
    config: CustomizationConfig,
    plugins: List<InstalledPlugin>,
    palettes: Map<String, PluginPaletteSpec>,
    update: Update,
    onAccent: () -> Unit,
    onPalette: () -> Unit,
) {
    SettingsSection(
        title = "Оформление",
        subtitle = "Material You, палитра и форма карточек",
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ThemeMode.entries.forEach { mode ->
                FilterChip(
                    selected = config.themeMode == mode,
                    onClick = { update { it.copy(themeMode = mode) } },
                    label = {
                        Text(
                            when (mode) {
                                ThemeMode.SYSTEM -> "Система"
                                ThemeMode.LIGHT -> "Светлая"
                                ThemeMode.DARK -> "Тёмная"
                            },
                        )
                    },
                )
            }
        }
        SwitchRow(
            title = "Dynamic Color",
            subtitle = "Палитра из системных обоев (Android 12+)",
            checked = config.dynamicColor,
            onCheckedChange = { value -> update { it.copy(dynamicColor = value) } },
        )
        SwitchRow(
            title = "AMOLED-чёрный",
            subtitle = "Чистый чёрный фон в тёмной теме",
            checked = config.amoledBlack,
            onCheckedChange = { value -> update { it.copy(amoledBlack = value) } },
        )
        NavRow(
            icon = Icons.Outlined.ColorLens,
            title = "Акцентный цвет",
            subtitle = colorHexLabel(config.accentColor),
            onClick = onAccent,
        )
        NavRow(
            icon = Icons.Outlined.Palette,
            title = "Палитра .bip-плагина",
            subtitle = config.pluginThemeId?.let { id ->
                plugins.firstOrNull { it.id == id }?.manifest?.name ?: palettes[id]?.name ?: id
            } ?: "Не выбрана",
            onClick = onPalette,
        )
        SliderRow(
            title = "Скругление углов",
            valueLabel = "${config.cornerRadiusDp.toInt()} dp",
            value = config.cornerRadiusDp,
            range = 8f..44f,
            onChange = { value -> update { it.copy(cornerRadiusDp = value) } },
        )
        SwitchRow(
            title = "Размытие подложек",
            subtitle = "RenderEffect, Android 12+",
            checked = config.blurEnabled,
            onCheckedChange = { value -> update { it.copy(blurEnabled = value) } },
        )
        SliderRow(
            title = "Радиус размытия",
            valueLabel = "${config.blurRadiusDp.toInt()} dp",
            value = config.blurRadiusDp,
            range = 0f..40f,
            onChange = { value -> update { it.copy(blurRadiusDp = value) } },
        )
        SliderRow(
            title = "Плотность стекла",
            valueLabel = "${(config.glassAlpha * 100).toInt()}%",
            value = config.glassAlpha,
            range = 0.2f..0.95f,
            onChange = { value -> update { it.copy(glassAlpha = value) } },
        )
    }
}

@Composable
private fun OverlaySection(config: CustomizationConfig, update: Update) {
    SettingsSection(
        title = "Оверлей видео",
        subtitle = "Прозрачность, размеры и видимые элементы",
    ) {
        SliderRow(
            title = "Прозрачность оверлея",
            valueLabel = "${(config.overlayAlpha * 100).toInt()}%",
            value = config.overlayAlpha,
            range = 0.2f..1f,
            onChange = { value -> update { it.copy(overlayAlpha = value) } },
        )
        SliderRow(
            title = "Размер кнопок",
            valueLabel = "${config.actionButtonSizeDp.toInt()} dp",
            value = config.actionButtonSizeDp,
            range = 34f..64f,
            onChange = { value -> update { it.copy(actionButtonSizeDp = value) } },
        )
        SliderRow(
            title = "Отступ между кнопками",
            valueLabel = "${config.actionButtonSpacingDp.toInt()} dp",
            value = config.actionButtonSpacingDp,
            range = 4f..24f,
            onChange = { value -> update { it.copy(actionButtonSpacingDp = value) } },
        )
        SliderRow(
            title = "Размер иконок",
            valueLabel = "${config.actionIconSizeDp.toInt()} dp",
            value = config.actionIconSizeDp,
            range = 16f..34f,
            onChange = { value -> update { it.copy(actionIconSizeDp = value) } },
        )
        SliderRow(
            title = "Отступ колонки справа",
            valueLabel = "${config.actionRailPaddingDp.toInt()} dp",
            value = config.actionRailPaddingDp,
            range = 0f..28f,
            onChange = { value -> update { it.copy(actionRailPaddingDp = value) } },
        )
        SwitchRow("Лайк", checked = config.showLike, onCheckedChange = { v -> update { it.copy(showLike = v) } })
        SwitchRow("Комментарии", checked = config.showComments, onCheckedChange = { v -> update { it.copy(showComments = v) } })
        SwitchRow("Репост", checked = config.showShare, onCheckedChange = { v -> update { it.copy(showShare = v) } })
        SwitchRow("Скачивание", checked = config.showDownload, onCheckedChange = { v -> update { it.copy(showDownload = v) } })
        SwitchRow("ИИ-фигуры", checked = config.showAiFigure, onCheckedChange = { v -> update { it.copy(showAiFigure = v) } })
        SwitchRow("Подписка на автора", checked = config.showFollow, onCheckedChange = { v -> update { it.copy(showFollow = v) } })
        SwitchRow("Музыка", checked = config.showMusic, onCheckedChange = { v -> update { it.copy(showMusic = v) } })
        SwitchRow("Инсайты", checked = config.showStats, onCheckedChange = { v -> update { it.copy(showStats = v) } })
        SwitchRow(
            title = "Чистый экран",
            subtitle = "Скрыть всё, кроме видео; тап возвращает интерфейс",
            checked = config.cleanMode,
            onCheckedChange = { v -> update { it.copy(cleanMode = v) } },
        )
    }
}

@Composable
private fun TypographySection(config: CustomizationConfig, update: Update) {
    SettingsSection(title = "Типографика", subtitle = "Размер описаний и комментариев") {
        SliderRow(
            title = "Описание видео",
            valueLabel = "${(config.descriptionFontScale * 100).toInt()}%",
            value = config.descriptionFontScale,
            range = 0.8f..1.6f,
            onChange = { value -> update { it.copy(descriptionFontScale = value) } },
        )
        SliderRow(
            title = "Комментарии",
            valueLabel = "${(config.commentFontScale * 100).toInt()}%",
            value = config.commentFontScale,
            range = 0.8f..1.6f,
            onChange = { value -> update { it.copy(commentFontScale = value) } },
        )
    }
}

@Composable
private fun GestureSection(
    config: CustomizationConfig,
    update: Update,
    onDialog: (String) -> Unit,
) {
    SettingsSection(title = "Жесты", subtitle = "Двойной тап, долгое нажатие, свайпы") {
        NavRow(
            icon = Icons.Outlined.Gesture,
            title = "Двойной тап",
            subtitle = when (config.doubleTapAction) {
                DoubleTapAction.LIKE -> "Лайк"
                DoubleTapAction.PLAY_PAUSE -> "Пауза / воспроизведение"
                DoubleTapAction.NONE -> "Ничего"
            },
            onClick = { onDialog("double") },
        )
        NavRow(
            icon = Icons.Outlined.Tune,
            title = "Долгое нажатие",
            subtitle = when (config.longPressAction) {
                LongPressAction.SPEED_2X -> "Ускорение 2x"
                LongPressAction.PAUSE -> "Пауза"
                LongPressAction.NONE -> "Ничего"
            },
            onClick = { onDialog("long") },
        )
        NavRow(
            icon = Icons.Outlined.Gesture,
            title = "Горизонтальный свайп",
            subtitle = when (config.swipeMode) {
                SwipeGestureMode.SEEK -> "Перемотка"
                SwipeGestureMode.BRIGHTNESS_VOLUME -> "Яркость / громкость"
                SwipeGestureMode.NONE -> "Выключено"
            },
            onClick = { onDialog("swipe") },
        )
        SwitchRow(
            title = "Тактильная отдача",
            checked = config.haptics,
            onCheckedChange = { value -> update { it.copy(haptics = value) } },
        )
    }
}

@Composable
private fun FeedSettingsSection(
    config: CustomizationConfig,
    update: Update,
    onKeywords: () -> Unit,
) {
    SettingsSection(title = "Лента и призрак", subtitle = "Фильтры, приватность и стоп-слова") {
        SwitchRow(
            title = "Ghost Mode",
            subtitle = "Не отправлять просмотры и прочтения",
            checked = config.ghostMode,
            onCheckedChange = { value -> update { it.copy(ghostMode = value) } },
        )
        SwitchRow(
            title = "Скрывать LIVE",
            checked = config.hideLive,
            onCheckedChange = { value -> update { it.copy(hideLive = value) } },
        )
        SwitchRow(
            title = "Скрывать рекламу",
            checked = config.hideAds,
            onCheckedChange = { value -> update { it.copy(hideAds = value) } },
        )
        SwitchRow(
            title = "Скрывать слайд-шоу",
            checked = config.hideSlideshows,
            onCheckedChange = { value -> update { it.copy(hideSlideshows = value) } },
        )
        SliderRow(
            title = "Минимум лайков",
            valueLabel = config.minLikes.formatCount(),
            value = config.minLikes.toFloat(),
            range = 0f..100_000f,
            steps = 9,
            onChange = { value -> update { it.copy(minLikes = value.toLong()) } },
        )
        NavRow(
            icon = Icons.Outlined.VisibilityOff,
            title = "Стоп-слова",
            subtitle = if (config.blockedKeywords.isEmpty()) "Не заданы"
            else "${config.blockedKeywords.size} • ${config.blockedKeywords.take(3).joinToString(", ")}",
            onClick = onKeywords,
        )
    }
}

@Composable
private fun RegionSection(
    config: CustomizationConfig,
    update: Update,
    onDetails: () -> Unit,
) {
    SettingsSection(title = "Регион", subtitle = "Подмена без VPN в сетевом перехватчике") {
        SwitchRow(
            title = "Подменять регион",
            subtitle = "region, app_region, carrier_region, sys_region, mcc_mnc",
            checked = config.regionSpoofEnabled,
            onCheckedChange = { value -> update { it.copy(regionSpoofEnabled = value) } },
        )
        NavRow(
            icon = Icons.Outlined.Public,
            title = "Параметры региона",
            subtitle = "${config.region} • MCC/MNC ${config.mcc}${config.mnc} • ${config.carrierRegion}",
            onClick = onDetails,
        )
    }
}

@Composable
private fun PlayerSection(config: CustomizationConfig, update: Update) {
    SettingsSection(title = "Плеер", subtitle = "Скорость, предзагрузка и кэш") {
        Text(
            text = "Скорость",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = 16.dp, top = 8.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f).forEach { speed ->
                FilterChip(
                    selected = kotlin.math.abs(config.playbackSpeed - speed) < 0.01f,
                    onClick = { update { it.copy(playbackSpeed = speed) } },
                    label = { Text(if (speed == speed.toInt().toFloat()) "${speed.toInt()}x" else "${speed}x") },
                )
            }
        }
        SliderRow(
            title = "Предзагрузка вперёд",
            valueLabel = "${config.preloadCount} видео",
            value = config.preloadCount.toFloat(),
            range = 1f..3f,
            steps = 1,
            onChange = { value -> update { it.copy(preloadCount = value.toInt()) } },
        )
        SliderRow(
            title = "Кэш на диске",
            valueLabel = "${config.cacheSizeMb} МБ",
            value = config.cacheSizeMb.toFloat(),
            range = 128f..2048f,
            steps = 14,
            onChange = { value -> update { it.copy(cacheSizeMb = (value / 128).toInt() * 128) } },
        )
    }
}

@Composable
private fun AiSection(config: CustomizationConfig, onOpen: () -> Unit) {
    SettingsSection(title = "ИИ-сервер", subtitle = "Отправка фигур вместе с видео и аудио") {
        NavRow(
            icon = Icons.Outlined.AutoAwesome,
            title = "Endpoint и ключ",
            subtitle = config.aiEndpoint.ifBlank { "Не задан" },
            onClick = onOpen,
        )
    }
}

@Composable
private fun MessagesSection(
    config: CustomizationConfig,
    update: Update,
    archivedCount: Int,
    onOpenArchive: () -> Unit,
    onClear: () -> Unit,
) {
    SettingsSection(title = "Сообщения", subtitle = "Архив до события удаления") {
        SwitchRow(
            title = "Сохранять удалённые сообщения",
            subtitle = "Перехват ответов /im/ и пометка recalled",
            checked = config.saveDeletedMessages,
            onCheckedChange = { value -> update { it.copy(saveDeletedMessages = value) } },
        )
        NavRow(
            icon = Icons.Outlined.Message,
            title = "Сохранённые сообщения",
            subtitle = "$archivedCount в архиве",
            onClick = onOpenArchive,
        )
        if (archivedCount > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onClear) {
                    Icon(Icons.Outlined.DeleteSweep, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Очистить архив")
                }
            }
        }
    }
}

@Composable
private fun DownloadsSection(
    downloads: List<DownloadRecord>,
    progress: Map<String, Float>,
    onClear: () -> Unit,
) {
    SettingsSection(title = "Загрузки", subtitle = "WorkManager и MediaStore") {
        val active = progress.filterValues { it < 1f }
        if (active.isNotEmpty()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                active.forEach { (id, value) ->
                    Text(
                        text = "В процессе: ${id.take(8)}… ${(value * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                    )
                    LinearProgressIndicator(
                        progress = { value },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                    )
                }
            }
        }
        if (downloads.isEmpty()) {
            Text(
                text = "История пуста. Скачивайте видео из ленты кнопкой «Скачать».",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        } else {
            downloads.take(4).forEach { record ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = record.fileName.ifBlank { record.title },
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                        )
                        Text(
                            text = "${kindLabel(record.kind)} • ${record.sizeBytes.formatBytes()} • ${record.completedAt.formatDate()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onClear) { Text("Очистить историю") }
            }
        }
    }
}

@Composable
private fun AboutSection(
    version: String,
    sessionsCount: Int,
    onOpenAccounts: () -> Unit,
    onReset: () -> Unit,
) {
    SettingsSection(title = "О приложении", subtitle = "NearTok — клиент TikTok на Material You") {
        NavRow(
            icon = Icons.Outlined.Person,
            title = "Аккаунты",
            subtitle = "$sessionsCount сессий",
            onClick = onOpenAccounts,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Версия $version", style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = "Подпись: .bip sign_request или детерминированный fallback. " +
                        "X-Gorgon/X-Argus не переизобретаются — их выдаёт провайдер подписи.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onReset) { Text("Сбросить настройки") }
        }
    }
}

private fun kindLabel(kind: DownloadKind): String = when (kind) {
    DownloadKind.VIDEO -> "видео"
    DownloadKind.AUDIO -> "аудио"
    DownloadKind.COVER -> "обложка"
    DownloadKind.SUBTITLES -> "субтитры"
}
