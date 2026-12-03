package com.neartok.app.presentation.feed

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.viewinterop.AndroidView
import com.neartok.app.core.model.VideoPost
import com.neartok.app.data.feed.WebFeedParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class WebFeedState { IDLE, LOADING, READY, ERROR }

/**
 * Невидимый WebView с настоящей веб-лентой TikTok.
 *
 * TikTok подписывает свои запросы сам (webmssdk), поэтому мы не повторяем
 * закрытые алгоритмы X-Bogus/X-Gorgon: страница грузится как в браузере,
 * а её же ответы `/api/recommend/item_list/` перехватываются и разбираются
 * в обычные [VideoPost] для нативного интерфейса.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebFeedHost(
    sessionId: String?,
    enabled: Boolean,
    onItems: (List<VideoPost>) -> Unit,
    onState: (WebFeedState, String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnItems by rememberUpdatedState(onItems)
    val currentOnState by rememberUpdatedState(onState)
    val parser = remember { WebFeedParser() }
    val scope = rememberCoroutineScope()
    val received = remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }

    AndroidView(
        modifier = modifier.fillMaxSize().alpha(0.01f),
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                setBackgroundColor(Color.BLACK)
                isFocusable = false
                isFocusableInTouchMode = false
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                settings.mediaPlaybackRequiresUserGesture = true
                settings.javaScriptCanOpenWindowsAutomatically = false
                settings.cacheMode = WebSettings.LOAD_DEFAULT
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                settings.userAgentString = WEB_FEED_USER_AGENT
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                addJavascriptInterface(
                    FeedBridge { raw ->
                        scope.launch {
                            val items = withContext(Dispatchers.Default) { parser.parse(raw) }
                            if (items.isNotEmpty()) {
                                received.value = true
                                currentOnState(WebFeedState.READY, null)
                                currentOnItems(items)
                            }
                        }
                    },
                    "NearTokFeed",
                )

                webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                        if (url?.contains("tiktok.com") == true) {
                            currentOnState(WebFeedState.LOADING, null)
                        }
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        view ?: return
                        if (url?.contains("tiktok.com") != true) return
                        view.evaluateJavascript(HOOK_JS, null)
                        view.postDelayed({
                            if (!received.value) {
                                view.evaluateJavascript(SCROLL_JS, null)
                                view.evaluateJavascript(MUTE_JS, null)
                            }
                        }, 2_500)
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?,
                    ) {
                        if (request?.isForMainFrame == true) {
                            currentOnState(
                                WebFeedState.ERROR,
                                error?.description?.toString() ?: "Ошибка веб-ленты TikTok",
                            )
                        }
                    }
                }

                if (enabled) {
                    tag = sessionId ?: ANON_SESSION
                    loadUrl(FOR_YOU_URL)
                } else {
                    currentOnState(WebFeedState.IDLE, null)
                }
                webView = this
            }
        },
        update = { view ->
            webView = view
            val current = view.tag as? String
            val desired = sessionId ?: ANON_SESSION
            if (enabled && current != desired) {
                view.tag = desired
                received.value = false
                view.loadUrl(FOR_YOU_URL)
            }
            if (!enabled && current != null) {
                view.tag = null
                view.loadUrl("about:blank")
                currentOnState(WebFeedState.IDLE, null)
            }
        },
    )

    LaunchedEffect(sessionId, enabled) {
        if (!enabled) return@LaunchedEffect
        while (isActive) {
            delay(4_000)
            webView?.evaluateJavascript(SCROLL_JS, null)
            webView?.evaluateJavascript(MUTE_JS, null)
            if (!received.value && webView != null) {
                // TikTok иногда отдаёт ленту только после второго витка прокрутки.
                webView?.evaluateJavascript("window.scrollBy(0, 1);", null)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.let { view ->
                runCatching { view.stopLoading() }
                runCatching { view.loadUrl("about:blank") }
                runCatching { view.destroy() }
            }
            webView = null
        }
    }
}

class FeedBridge(private val callback: (String) -> Unit) {
    @JavascriptInterface
    fun onPayload(json: String) {
        if (json.isNotBlank()) callback(json)
    }
}

private const val FOR_YOU_URL = "https://www.tiktok.com/foryou?lang=ru"
private const val ANON_SESSION = "anonymous"

/**
 * Веб-лента TikTok лучше всего работает с десктопным Chrome: мобильный UA
 * часто приводит на страницу «откройте приложение» без самой ленты.
 */
internal const val WEB_FEED_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

private val HOOK_JS = """
(function () {
  if (window.__nearTokHooked) return;
  window.__nearTokHooked = true;

  function send(url, text) {
    try {
      if (!url || !text) return;
      if (!/item_list|recommend|post\/item|challenge\/item|music\/item/i.test(url)) return;
      NearTokFeed.onPayload(String(text));
    } catch (e) {}
  }

  var originalFetch = window.fetch;
  if (originalFetch) {
    window.fetch = function (input, init) {
      var url = (typeof input === 'string') ? input : ((input && input.url) || '');
      return originalFetch.apply(this, arguments).then(function (response) {
        try {
          response.clone().text().then(function (text) { send(url, text); }).catch(function () {});
        } catch (e) {}
        return response;
      });
    };
  }

  var originalOpen = XMLHttpRequest.prototype.open;
  XMLHttpRequest.prototype.open = function (method, url) {
    this.__nearTokUrl = url;
    return originalOpen.apply(this, arguments);
  };

  var originalSend = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.send = function () {
    var request = this;
    request.addEventListener('load', function () {
      try { send(request.__nearTokUrl, request.responseText); } catch (e) {}
    });
    return originalSend.apply(this, arguments);
  };
})();
"""

private const val SCROLL_JS =
    "window.scrollTo(0, Math.max(document.body.scrollHeight, document.documentElement.scrollHeight));"

private const val MUTE_JS =
    "document.querySelectorAll('video').forEach(function(v){try{v.muted=true;v.pause();}catch(e){}});"
