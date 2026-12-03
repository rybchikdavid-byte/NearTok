package com.neartok.app.presentation.sessions

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neartok.app.core.model.TikTokSession
import com.neartok.app.presentation.components.Avatar
import com.neartok.app.presentation.components.EmptyState
import com.neartok.app.presentation.components.GlassSurface

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionsScreen(
    onLogin: () -> Unit,
    viewModel: SessionsViewModel = hiltViewModel(),
) {
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val active by viewModel.activeSession.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    var exportFor by remember { mutableStateOf<TikTokSession?>(null) }
    var deleteFor by remember { mutableStateOf<TikTokSession?>(null) }
    var importVisible by remember { mutableStateOf(false) }
    var cookieImportVisible by remember { mutableStateOf(false) }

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
                        Text("Аккаунты", fontWeight = FontWeight.Bold)
                        Text(
                            text = "${sessions.size} сохранено • куки в Keystore",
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
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                active?.let { session ->
                    ActiveAccountCard(session)
                }
            }

            if (sessions.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Outlined.PersonAdd,
                        title = "Нет аккаунтов",
                        message = "Войдите через встроенный WebView: NearTok перехватит sessionid и другие куки автоматически.",
                        actionLabel = "Войти в TikTok",
                        onAction = onLogin,
                    )
                }
            }

            items(sessions, key = { it.id }) { session ->
                SessionRow(
                    session = session,
                    active = session.id == active?.id,
                    onSelect = { viewModel.switchTo(session.id) },
                    onExport = { exportFor = session },
                    onDelete = { deleteFor = session },
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onLogin,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Добавить")
                    }
                    OutlinedButton(
                        onClick = { importVisible = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Импорт")
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = { cookieImportVisible = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.Public, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Вставить куки из браузера")
                }
            }

            item {
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    alpha = 0.45f,
                ) {
                    Row(Modifier.padding(14.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Сессии хранятся только на устройстве в EncryptedSharedPreferences. " +
                                "Экспорт — токен NTK1: PBKDF2-HMAC-SHA256 (120 000 итераций) + AES-256-GCM. " +
                                "Без пароля токен бесполезен.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    exportFor?.let { session ->
        ExportDialog(
            session = session,
            exportedToken = state.exportedToken,
            busy = state.busy,
            onExport = { passphrase -> viewModel.export(session.id, passphrase) },
            onDismiss = {
                exportFor = null
                viewModel.clearExportedToken()
            },
        )
    }

    if (importVisible) {
        ImportDialog(
            busy = state.busy,
            onImport = { token, passphrase ->
                viewModel.import(token, passphrase)
                importVisible = false
            },
            onDismiss = { importVisible = false },
        )
    }

    if (cookieImportVisible) {
        CookieImportDialog(
            busy = state.busy,
            onImport = { header ->
                viewModel.importCookies(header)
                cookieImportVisible = false
            },
            onDismiss = { cookieImportVisible = false },
        )
    }

    deleteFor?.let { session ->
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            title = { Text("Удалить сессию?") },
            text = { Text("${session.label} будет удалён с этого устройства. Куки TikTok останутся действительными.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.remove(session.id)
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
private fun ActiveAccountCard(session: TikTokSession) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(url = session.avatarUrl, size = 62.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = session.label,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = session.handle,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Активен",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Row(
                modifier = Modifier.padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                InfoPill("sessionid", session.hasLoginCookie())
                InfoPill("регион ${session.region.ifBlank { "—" }}", true)
                InfoPill("${session.cookies.size} кук", true)
            }
        }
    }
}

@Composable
private fun InfoPill(text: String, positive: Boolean) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier
            .clip(CircleShape)
            .background(
                if (positive) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                else MaterialTheme.colorScheme.error.copy(alpha = 0.20f),
            )
            .padding(horizontal = 9.dp, vertical = 3.dp),
    )
}

@Composable
private fun SessionRow(
    session: TikTokSession,
    active: Boolean,
    onSelect: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(24.dp),
        alpha = if (active) 0.70f else 0.42f,
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(url = session.avatarUrl, size = 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = session.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = session.handle + if (session.region.isNotBlank()) " • ${session.region}" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (active) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(onClick = onExport) {
                Icon(
                    imageVector = Icons.Outlined.IosShare,
                    contentDescription = "Экспорт",
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = "Удалить",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ExportDialog(
    session: TikTokSession,
    exportedToken: String?,
    busy: Boolean,
    onExport: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var passphrase by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (exportedToken == null) "Экспорт сессии" else "Токен готов") },
        text = {
            if (exportedToken == null) {
                Column {
                    Text(
                        text = "Токен ${session.label} шифруется паролем. Его можно перенести на другое устройство.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("Пароль (мин. 6 символов)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            } else {
                Column {
                    SelectionContainer {
                        Text(
                            text = exportedToken,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        modifier = Modifier.padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(onClick = { clipboard.setText(AnnotatedString(exportedToken)) }) {
                            Text("Копировать")
                        }
                        TextButton(onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, exportedToken)
                            }
                            context.startActivity(Intent.createChooser(intent, "Поделиться токеном"))
                        }) {
                            Text("Поделиться")
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (exportedToken == null) {
                TextButton(
                    onClick = { onExport(passphrase) },
                    enabled = !busy && passphrase.length >= 6,
                ) { Text(if (busy) "Шифрование…" else "Создать") }
            } else {
                TextButton(onClick = onDismiss) { Text("Готово") }
            }
        },
        dismissButton = {
            if (exportedToken == null) {
                TextButton(onClick = onDismiss) { Text("Отмена") }
            }
        },
    )
}

@Composable
private fun CookieImportDialog(
    busy: Boolean,
    onImport: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var header by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Куки из браузера") },
        text = {
            Column {
                Text(
                    text = "Войдите на tiktok.com в любом браузере, откройте инструменты разработчика → " +
                        "Application → Cookies → tiktok.com и скопируйте значение заголовка Cookie целиком. " +
                        "Главное — чтобы в нём был sessionid.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = header,
                    onValueChange = { header = it },
                    label = { Text("sessionid=…; tt_chain_token=…; …") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onImport(header.trim()) },
                enabled = !busy && header.contains("sessionid"),
            ) { Text(if (busy) "Сохранение…" else "Добавить") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        },
    )
}

@Composable
private fun ImportDialog(
    busy: Boolean,
    onImport: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var token by remember { mutableStateOf("") }
    var passphrase by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Импорт сессии") },
        text = {
            Column {
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text("Токен NTK1:…") },
                    minLines = 3,
                    maxLines = 5,
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Пароль") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onImport(token.trim(), passphrase) },
                enabled = !busy && token.isNotBlank() && passphrase.length >= 6,
            ) { Text(if (busy) "Проверка…" else "Импортировать") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        },
    )
}
