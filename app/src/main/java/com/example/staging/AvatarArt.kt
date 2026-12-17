package com.example.staging

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** True for the website's cartoon avatar token, "look:1|skin|hair|...". */
internal fun isLookToken(value: String?): Boolean =
    value != null && Regex("""^look:1\|[a-z0-9_|+]+$""").matches(value) && value.split('|').size == 11

/**
 * Turns avatar tokens into pictures with the website's own avatar artwork (assets/avatarArt.js),
 * drawn once in one hidden WebView and kept in memory, so lists of players stay light.
 */
internal object AvatarArt {
    private val cache = LruCache<String, ImageBitmap>(120)
    private val lock = Mutex()
    private var view: WebView? = null
    private var pending: CompletableDeferred<String?>? = null

    fun cached(token: String): ImageBitmap? = cache.get(token)

    private class Bridge {
        @JavascriptInterface fun done(data: String?) { pending?.complete(data) }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun renderer(context: Context): WebView {
        view?.let { return it }
        val loaded = CompletableDeferred<Unit>()
        val web = WebView(context.applicationContext).apply {
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.blockNetworkLoads = true
            addJavascriptInterface(Bridge(), "AvatarOut")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String?) { loaded.complete(Unit) }
            }
            val art = context.assets.open("avatarArt.js").bufferedReader().use { it.readText() }
            val html = "<html><body><script>$art\n" + """
                function drawToken(token, size) {
                  try { drawLook(parseLookToken(token), size); } catch (e) { AvatarOut.done(null); }
                }
                function drawLook(look, size) {
                  try {
                    if (!look) { AvatarOut.done(null); return; }
                    var img = new Image();
                    img.onload = function () {
                      var c = document.createElement('canvas'); c.width = size; c.height = size;
                      c.getContext('2d').drawImage(img, 0, 0, size, size);
                      AvatarOut.done(c.toDataURL('image/png'));
                    };
                    img.onerror = function () { AvatarOut.done(null); };
                    img.src = 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(avatarSvg(normalizeLook(look)));
                  } catch (e) { AvatarOut.done(null); }
                }
            </script></body></html>"""
            loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
        }
        withTimeoutOrNull(5000) { loaded.await() }
        view = web
        return web
    }

    /** The picture for [token], or null when it can't be drawn (the caller shows the initial instead). */
    suspend fun picture(context: Context, token: String): ImageBitmap? {
        if (!isLookToken(token)) return null
        return draw(context, token, "drawToken(${org.json.JSONObject.quote(token)}, 160)")
    }

    /** A shop look (JSON from the store) drawn the same way, for item thumbnails. */
    suspend fun look(context: Context, look: String): ImageBitmap? {
        val json = runCatching { org.json.JSONObject(look).toString() }.getOrNull() ?: return null
        return draw(context, "json:$json", "drawLook($json, 160)")
    }

    private suspend fun draw(context: Context, token: String, script: String): ImageBitmap? {
        cache.get(token)?.let { return it }
        return lock.withLock {
            cache.get(token)?.let { return@withLock it }
            withContext(Dispatchers.Main) {
                val web = renderer(context)
                val result = CompletableDeferred<String?>()
                pending = result
                web.evaluateJavascript(script, null)
                val data = withTimeoutOrNull(4000) { result.await() }
                pending = null
                data
            }?.substringAfter("base64,", "")?.takeIf { it.isNotEmpty() }?.let { encoded ->
                withContext(Dispatchers.Default) {
                    val bytes = Base64.decode(encoded, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }
            }?.also { cache.put(token, it) }
        }
    }
}
