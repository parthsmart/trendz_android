package com.example.staging

import android.net.Uri
import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject

/** A website page opened inside the app: [path] starts with /pages/ and may carry a query. */
internal class SiteVisit(val title: String, val path: String, val session: JSONObject)

/** The page itself, and pages on the same site with the same path, stay inside; anything else asks to leave. */
internal fun permittedSitePage(uri: Uri, path: String): Boolean =
    sameOrigin(uri.scheme, uri.encodedAuthority, Backend.api) && uri.encodedPath == path.substringBefore('?')

@Suppress("SetJavaScriptEnabled")
@Composable
internal fun SiteRoom(visit: SiteVisit, exit: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    BackHandler { confirm = true }
    GameTheme {
        if (confirm) GameConfirm("Leave ${visit.title}?", "You can come back from the Me tab.", "Leave", "Stay", exit, { confirm = false })
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding()) {
                Box(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) { GameTitleBar(visit.title, { confirm = true }) }
                if (failed) Box(Modifier.padding(16.dp)) {
                    GameEmpty("This page didn’t open", "Check your internet, then go back and try again.") { GameButton(exit) { Text("Go back") } }
                } else AndroidView(modifier = Modifier.fillMaxWidth().weight(1f), factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.cacheMode = WebSettings.LOAD_NO_CACHE
                        // The class room is an embedded video service that needs its own cookies.
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webChromeClient = object : WebChromeClient() {
                            // The app asks for no camera or microphone, so students watch and listen.
                            override fun onPermissionRequest(request: PermissionRequest) = request.deny()
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                if (!request.isForMainFrame || permittedSitePage(request.url, visit.path)) return false
                                if (request.url.path == "/index.html") failed = true else confirm = true
                                return true
                            }
                            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                if (request.isForMainFrame) failed = true
                            }
                            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                                if (request.isForMainFrame) failed = true
                            }
                        }
                        val data = JSONObject.quote(visit.session.toString()).replace("<", "\\u003c")
                        val target = JSONObject.quote(visit.path).replace("<", "\\u003c")
                        loadDataWithBaseURL("${Backend.api}/", """<script>
                            localStorage.setItem('${Backend.storageKey}', $data);
                            location.replace($target);
                        </script>""", "text/html", "UTF-8", null)
                    }
                }, onRelease = { view ->
                    view.stopLoading()
                    view.destroy()
                    WebStorage.getInstance().deleteOrigin(Backend.api)
                })
            }
        }
    }
}
