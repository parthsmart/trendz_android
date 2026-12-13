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
internal class SiteVisit(val title: String, val path: String, val session: JSONObject) {
    /** Calling Rounds reads questions aloud; Android's WebView has no speechSynthesis, so the app lends its own voice. */
    val speaks: Boolean get() = path.startsWith("/pages/oral-rounds.html")
    /** Certificates print (or save as PDF) through Android's print screen. */
    val prints: Boolean get() = path.startsWith("/pages/certificate.html")
}

/** Hides the website's own top bar, tab bar and menus: the app already has its own. Safe to run more than once. */
internal const val EMBED_STYLE = """(function(){
  var root = document.head || document.documentElement; if (!root || document.getElementById('trendz-in-app')) return;
  var s = document.createElement('style'); s.id = 'trendz-in-app';
  s.textContent = '.app-header,.app-mbar,.app-mtabs,.app-rail,.msheet,.msheet-backdrop,.nav-zone{display:none!important}' +
    'body .main-content,body.has-app-rail .main-content{padding-top:12px!important;padding-bottom:16px!important;padding-left:0!important}';
  root.appendChild(s);
})();"""

/** speechSynthesis for the page, backed by [TtsBridge]. Only what Calling Rounds uses. */
internal const val SPEECH_SHIM = """(function(){
  if (window.__trendzTts || !window.AndroidTts) return; window.__trendzTts = true;
  var next = 1, waiting = {};
  window.SpeechSynthesisUtterance = function(text){ this.text = String(text||''); this.rate = 1; this.lang = 'en-IN'; };
  window.__ttsDone = function(id){ var u = waiting[id]; delete waiting[id]; if (u && u.onend) u.onend({}); };
  var synth = { speaking: false,
    speak: function(u){ var id = next++; waiting[id] = u; AndroidTts.speak(id, u.text, Number(u.rate)||1); },
    cancel: function(){ waiting = {}; AndroidTts.stop(); },
    getVoices: function(){ return [{ lang: 'en-IN', name: 'Android', default: true }]; },
    addEventListener: function(){}, removeEventListener: function(){} };
  try { Object.defineProperty(window, 'speechSynthesis', { value: synth, configurable: true }); } catch (e) { window.speechSynthesis = synth; }
})();"""

/** The phone's text-to-speech voice, called from the page through [SPEECH_SHIM]. */
internal class TtsBridge(context: android.content.Context, private val view: WebView) {
    @Volatile private var ready = false
    private lateinit var engine: android.speech.tts.TextToSpeech

    init {
        engine = android.speech.tts.TextToSpeech(context.applicationContext) { status ->
            ready = status == android.speech.tts.TextToSpeech.SUCCESS
            if (ready) engine.language = java.util.Locale("en", "IN")
        }
        engine.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
            override fun onStart(id: String) {}
            override fun onDone(id: String) = finished(id)
            @Deprecated("Deprecated in Java") override fun onError(id: String) = finished(id)
        })
    }

    private fun finished(id: String) {
        val n = id.toIntOrNull() ?: return
        view.post { view.evaluateJavascript("window.__ttsDone && window.__ttsDone($n)", null) }
    }

    @JavascriptInterface fun speak(id: Int, text: String, rate: Float) {
        if (!ready) { finished("$id"); return }
        engine.setSpeechRate(rate.coerceIn(.5f, 2f))
        engine.speak(text.take(400), android.speech.tts.TextToSpeech.QUEUE_ADD, null, "$id")
    }

    @JavascriptInterface fun stop() { engine.stop() }

    fun shutdown() { engine.stop(); engine.shutdown() }
}

/** Lets the page's Print button open Android's print screen, where Save as PDF also works. */
internal class PrintBridge(private val view: WebView, private val title: String) {
    @JavascriptInterface fun print() {
        view.post {
            val printer = view.context.getSystemService(android.content.Context.PRINT_SERVICE) as? android.print.PrintManager ?: return@post
            printer.print(title, view.createPrintDocumentAdapter(title), null)
        }
    }
}

/** The page itself, and pages on the same site with the same path, stay inside; anything else asks to leave. */
internal fun permittedSitePage(uri: Uri, path: String, also: Set<String> = emptySet()): Boolean =
    sameOrigin(uri.scheme, uri.encodedAuthority, Backend.api) && (uri.encodedPath == path.substringBefore('?').substringBefore('#') || uri.encodedPath in also)

/** Pages the student may also reach from [path] without leaving the app. */
internal fun alsoAllowed(path: String): Set<String> = when (path.substringBefore('?').substringBefore('#')) {
    "/pages/progress.html" -> setOf("/pages/resources.html", "/pages/skills.html")
    "/pages/skills.html" -> setOf("/pages/progress.html")
    else -> emptySet()
}

/** Games and class rooms ask before leaving; pages that only show information close straight away. */
internal fun asksBeforeLeaving(path: String) = path.substringBefore('?').substringBefore('#') in
    setOf("/pages/oral-rounds.html", "/pages/simple.html", "/pages/live-room.html", "/pages/live-duel.html", "/pages/basics-practice.html")

/** Dark status-bar icons while a light website page fills the screen. */
@Composable
internal fun LightStatusBar() {
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? android.app.Activity)?.window
        val bars = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        val before = bars?.isAppearanceLightStatusBars
        bars?.isAppearanceLightStatusBars = true
        onDispose { if (before != null) bars.isAppearanceLightStatusBars = before }
    }
}

@Suppress("SetJavaScriptEnabled")
@Composable
internal fun SiteRoom(visit: SiteVisit, exit: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var attempt by remember { mutableIntStateOf(0) }
    var slow by remember(attempt) { mutableStateOf(false) }
    val ask = asksBeforeLeaving(visit.path)
    val also = remember(visit.path) { alsoAllowed(visit.path) }
    val context = androidx.compose.ui.platform.LocalContext.current
    fun leave() { if (ask) confirm = true else exit() }
    BackHandler { leave() }
    LightStatusBar()
    // The website session stays in the WebView's storage only while the page is open.
    DisposableEffect(Unit) { onDispose { WebStorage.getInstance().deleteOrigin(Backend.api) } }
    LaunchedEffect(attempt) { kotlinx.coroutines.delay(15_000); if (progress < 100) slow = true }
    GameTheme {
        if (confirm) GameConfirm("Leave ${visit.title}?", "You can open it again any time.", "Leave", "Stay", exit, { confirm = false })
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding()) {
                Box(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) { GameTitleBar(visit.title, { leave() }) }
                if (!failed && progress < 100) LinearProgressIndicator({ progress / 100f }, Modifier.fillMaxWidth().height(3.dp), color = Play.Sea)
                if (!failed && slow && progress < 100) Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    GamePanel(tone = Tone.Sand) {
                        Text("This is taking a while.")
                        GameButton({ progress = 0; attempt++ }, tone = Tone.Leaf) { Text("Try again") }
                    }
                }
                if (failed) Box(Modifier.padding(16.dp)) {
                    GameEmpty("This page didn’t open", "Check your internet, then try again.") {
                        GameButton({ failed = false; progress = 0; attempt++ }, tone = Tone.Leaf) { Text("Try again") }
                    }
                } else key(attempt) { AndroidView(modifier = Modifier.fillMaxWidth().weight(1f), factory = { context ->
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
                            override fun onProgressChanged(view: WebView, newProgress: Int) { progress = newProgress }
                        }
                        val voice = if (visit.speaks) TtsBridge(context, this).also {
                            addJavascriptInterface(it, "AndroidTts")
                            tag = it
                        } else null
                        if (visit.prints) addJavascriptInterface(PrintBridge(this, visit.title), "AndroidPrint")
                        val printShim = "window.AndroidPrint && (window.print = function(){ AndroidPrint.print(); });"
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                                if (voice != null) view.evaluateJavascript(SPEECH_SHIM, null)
                                if (visit.prints) view.evaluateJavascript(printShim, null)
                                view.evaluateJavascript(EMBED_STYLE, null)
                            }
                            override fun onPageFinished(view: WebView, url: String?) {
                                if (voice != null) view.evaluateJavascript(SPEECH_SHIM, null)
                                if (visit.prints) view.evaluateJavascript(printShim, null)
                                view.evaluateJavascript(EMBED_STYLE, null)
                            }
                            override fun onPageCommitVisible(view: WebView, url: String?) {
                                view.evaluateJavascript(EMBED_STYLE, null)
                            }
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                if (!request.isForMainFrame || permittedSitePage(request.url, visit.path, also)) return false
                                val url = request.url
                                when {
                                    url.path == "/index.html" -> failed = true
                                    // Lecture videos and files live on other sites: open them in the phone's browser or player.
                                    url.scheme == "https" && !sameOrigin(url.scheme, url.encodedAuthority, Backend.api) ->
                                        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, url)) }
                                    else -> leave()
                                }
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
                    (view.tag as? TtsBridge)?.shutdown()
                    view.stopLoading()
                    view.destroy()
                }) }
            }
        }
    }
}
