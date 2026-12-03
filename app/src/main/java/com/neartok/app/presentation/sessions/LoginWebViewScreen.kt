package com.neartok.app.presentation.sessions

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neartok.app.core.network.NEARTOK_USER_AGENT
import com.neartok.app.data.session.SessionManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private const val LOGIN_URL = "https://www.tiktok.com/login"

/**
 * Вход через настоящую страницу TikTok. Куки собираются со всех доменов
 * (www / m / текущий адрес), после чего сессия шифруется в SessionManager.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginWebViewScreen(
    onClose: () -> Unit,
    onDone: () -> Unit,
    viewModel: LoginViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var webView by remember { mutableStateOf<WebView?>(null) }
    var pageError by remember { mutableStateOf<String?>(null) }

    BackHandler { onClose() }

    LaunchedEffect(state.done) {
        if (state.done) onDone()
    }

    /** Собирает куки со всех доменов TikTok, которые могли выставить sessionid. */
    fun collectCookies(): Map<String, String> {
        val manager = CookieManager.getInstance()
        runCatching { manager.flush() }
        val urls = buildList {
            webView?.url?.let { add(it) }
            add("https://www.tiktok.com")
            add("https://m.tiktok.com")
            add("https://www.tiktok.com/login")
        }
        val merged = linkedMapOf<String, String>()
        urls.forEach { url ->
            val header = runCatching { manager.getCookie(url) }.getOrNull() ?: return@forEach
            SessionManager.cookiesFromHeader(header).forEach { (key, value) ->
                if (value.isNotBlank()) merged[key] = value
            }
        }
        return merged
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { CookieManager.getInstance().flush() }
            runCatching { webView?.stopLoading() }
            runCatching { webView?.destroy() }
            webView = null
        }
    }

    // TikTok выставляет куки не сразу после редиректа — опрашиваем их, пока идёт вход.
    LaunchedEffect(webView, state.done) {
        while (isActive && !state.done) {
            val view = webView
            if (view != null) {
                val cookies = collectCookies()
                if (!cookies["sessionid"].isNullOrBlank() || !cookies["sessionid_ss"].isNullOrBlank()) {
                    viewModel.onCookies(cookies)
                }
            }
            delay(1_500)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text("Вход в TikTok")
                            Text(
                                text = "Войдите и нажмите «Готово»",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(Icons.Filled.Close, contentDescription = "Закрыть")
                        }
                    },
                    actions = {
                        TextButton(
                            enabled = !state.saving,
                            onClick = {
                                val cookies = collectCookies()
                                if (cookies["sessionid"].isNullOrBlank() &&
                                    cookies["sessionid_ss"].isNullOrBlank()
                                ) {
                                    Toast.makeText(
                                        context,
                                        "TikTok ещё не выдал сессию. Завершите вход и попробуйте снова.",
                                        Toast.LENGTH_LONG,
                                    ).show()
                                } else {
                                    viewModel.onCookies(cookies)
                                }
                            },
                        ) {
                            Text("Готово", color = MaterialTheme.colorScheme.primary)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                    ),
                )
                if (state.loading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        setBackgroundColor(android.graphics.Color.BLACK)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.javaScriptCanOpenWindowsAutomatically = true
                        settings.userAgentString = NEARTOK_USER_AGENT
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                viewModel.onPageLoading(true)
                                pageError = null
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                viewModel.onPageLoading(false)
                                runCatching { CookieManager.getInstance().flush() }
                                val cookies = collectCookies()
                                if (!cookies["sessionid"].isNullOrBlank() ||
                                    !cookies["sessionid_ss"].isNullOrBlank()
                                ) {
                                    viewModel.onCookies(cookies)
                                }
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?,
                            ) {
                                if (request?.isForMainFrame == true) {
                                    viewModel.onPageLoading(false)
                                    pageError = error?.description?.toString() ?: "Не удалось открыть TikTok"
                                }
                            }
                        }
                        loadUrl(LOGIN_URL)
                        webView = this
                    }
                },
                update = { view -> webView = view },
            )

            if (state.saving) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(Modifier.size(44.dp))
                        Text(
                            text = "Сохраняем сессию…",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 14.dp),
                        )
                    }
                }
            }

            val problem = state.error ?: pageError
            problem?.let { error ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(16.dp),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(error, style = MaterialTheme.typography.bodySmall)
                        TextButton(
                            onClick = {
                                pageError = null
                                viewModel.retry()
                                webView?.reload()
                            },
                        ) {
                            Text("Повторить")
                        }
                    }
                }
            }
        }
    }
}
