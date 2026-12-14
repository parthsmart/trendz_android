package com.example.staging

import android.net.Uri
import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.MilitaryTech
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject

internal enum class PracticeMode(val key: String, val title: String, val hint: String, val page: String) {
    Basics("basics", "Basics", "Build speed and accuracy", "basics"),
    Flash("flash", "Flash Anzan", "Add numbers as they flash", "flash"),
    Elements("elements", "Elements", "Train one skill at a time", "elements"),
    Memory("memoriad", "Memoriad", "Calendar and mental calculation", "memoriad"),
    Main("main_round", "Main Round", "Jr. MCWC competition practice", "round-scores")
}

internal fun practiceModes(access: JSONObject): List<PracticeMode> {
    require(access.opt("ok") == true) { "Couldn’t load practice access. Try again." }
    val settings = access.getJSONObject("settings")
    return PracticeMode.entries.filter { mode ->
        val rule = settings.optJSONObject(mode.key) ?: return@filter false
        if (rule.opt("allowed") == false) return@filter false
        if (mode == PracticeMode.Flash) return@filter rule.opt("allowed") == true && trainingChoices(mode, rule, org.json.JSONArray()).isNotEmpty()
        if (mode == PracticeMode.Memory) return@filter memoryChoices(rule).isNotEmpty()
        if (mode == PracticeMode.Main && (access.opt("main_round_eligible") != true || rule.opt("eligible") == false)) return@filter false
        val field = when (mode) {
            PracticeMode.Elements -> "drills"
            PracticeMode.Memory -> "modules"
            else -> "categories"
        }
        val topics = rule.optJSONObject("topics")
        val openTopic = mode == PracticeMode.Elements && topics != null && topics.keys().asSequence().any {
            val topic = topics.optJSONObject(it)
            topic != null && topic.opt("allowed") != false && topic.optJSONArray("drills")?.length() != 0
        }
        openTopic || rule.opt("all") == true || (rule.optJSONArray(field)?.length() ?: 0) > 0 ||
            rule.optJSONObject(field)?.let { map ->
                map.keys().asSequence().any { map.optJSONObject(it)?.opt("allowed") == true }
            } == true
    }
}

/** The other games the website offers. Those without a native screen yet open its page inside the app. */
internal enum class SiteGame(val title: String, val hint: String, val path: String) {
    Calling("Calling Rounds", "Listen to the numbers and answer", "/pages/oral-rounds.html"),
    Simple("Simple", "Quick sums, one step at a time", "/pages/simple.html"),
    Events("Battle royale and tournaments", "Live events with players from your centre", "/pages/live-duel.html?mode=royale"),
    Classes("Class vs class", "Your class against the others", "/pages/arena.html#classes"),
}

private fun JSONObject.listEmpty(key: String) = optJSONArray(key)?.length() == 0

/** Same rule as the website's menu: a game shows unless switched off or left with nothing to play. */
internal fun siteGames(access: JSONObject, callingOn: Boolean, eventsOn: Boolean = false, classesOn: Boolean = false): List<SiteGame> {
    val settings = access.optJSONObject("settings") ?: JSONObject()
    val oral = settings.optJSONObject("oral_rounds")
    val simple = settings.optJSONObject("simple_practice")
    return buildList {
        if (callingOn && oral?.opt("allowed") != false && oral?.listEmpty("operations") != true && oral?.listEmpty("digits") != true) add(SiteGame.Calling)
        if (simple?.opt("allowed") != false && simple?.listEmpty("activities") != true) add(SiteGame.Simple)
        if (eventsOn) add(SiteGame.Events)
        if (classesOn) add(SiteGame.Classes)
    }
}

@Composable
internal fun PracticeArena(model: StagingModel) {
    model.mainMenu?.let { MainRoundScreen(model, it); return }
    model.training?.let { options ->
        TrainingScreen(model, options)
        return
    }
    BackHandler { model.closePractice() }
    val modes = model.arena.orEmpty()
    GameTitleBar("Practice Arena", refresh = model::openArena, refreshEnabled = !model.busy)
    if (modes.isEmpty() && model.arenaSite.isEmpty()) GameEmpty("Nothing unlocked yet", "Ask your teacher to check your practice access.")
    modes.forEach { mode ->
        GamePanel(tone = when (mode) {
            PracticeMode.Basics -> Tone.Leaf
            PracticeMode.Flash -> Tone.Bead
            PracticeMode.Elements -> Tone.Sea
            PracticeMode.Memory -> Tone.Brass
            PracticeMode.Main -> Tone.Night
        }, onClick = { if (mode == PracticeMode.Main) model.openMain() else model.configureTraining(mode) }, enabled = !model.busy) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val art = Modifier.size(68.dp)
                when (mode) {
                    PracticeMode.Basics -> TabArt(GameTab.Arena, art)
                    PracticeMode.Flash -> BoltArt(art)
                    PracticeMode.Elements -> StarArt(art)
                    PracticeMode.Memory -> ScrollArt(art)
                    PracticeMode.Main -> TrophyArt(art)
                }
                Column(Modifier.weight(1f)) {
                    Text(mode.title, style = MaterialTheme.typography.headlineSmall)
                    Text(mode.hint)
                }
            }
        }
    }
    SiteGameTiles(model)
}

private val origin = Backend.api
private val storageKey = Backend.storageKey

internal fun permittedPracticePage(uri: Uri, mode: PracticeMode): Boolean {
    if (!sameOrigin(uri.scheme, uri.encodedAuthority, origin)) return false
    val path = uri.encodedPath
    return path == "/pages/${mode.page}.html" || when (mode) {
        PracticeMode.Basics -> path == "/pages/basics-practice.html"
        PracticeMode.Elements -> path == "/pages/element-drill.html"
        PracticeMode.Memory -> path == "/pages/memoriad-play.html"
        else -> false
    }
}

@Suppress("SetJavaScriptEnabled")
@Composable
internal fun PracticeRoom(mode: PracticeMode, session: JSONObject, exit: () -> Unit, homework: String? = null) {
    var confirm by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    BackHandler { confirm = true }
    LightStatusBar()
    GameTheme {
        if (confirm) GameConfirm("Leave practice?", "Unsaved answers may be lost.", "Leave", "Keep playing", exit, { confirm = false })
        Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().imePadding()) {
            Box(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) { GameTitleBar(mode.title, { confirm = true }) }
            if (failed) Box(Modifier.padding(16.dp)) {
                GameEmpty("Practice didn’t open", "Go back to the Arena and try again.") { GameButton(exit) { Text("Back to Arena") } }
            } else AndroidView(modifier = Modifier.fillMaxWidth().weight(1f), factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.cacheMode = WebSettings.LOAD_NO_CACHE
                    webViewClient = object : WebViewClient() {
                        override fun onPageCommitVisible(view: WebView, url: String?) { view.evaluateJavascript(EMBED_STYLE, null) }
                        override fun onPageFinished(view: WebView, url: String?) { view.evaluateJavascript(EMBED_STYLE, null) }
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            if (permittedPracticePage(request.url, mode)) return false
                            if (request.isForMainFrame) {
                                if (request.url.path == "/index.html") failed = true else confirm = true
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
                    val query = homework?.let { "?homework_id=" + java.util.UUID.fromString(it) }.orEmpty()
                    val data = JSONObject.quote(session.toString()).replace("<", "\\u003c")
                    loadDataWithBaseURL("$origin/", """<script>
                        localStorage.setItem('$storageKey', $data);
                        location.replace('/pages/${mode.page}.html$query');
                    </script>""", "text/html", "UTF-8", null)
                }
            }, onRelease = { view ->
                view.stopLoading()
                view.destroy()
                WebStorage.getInstance().deleteOrigin(origin)
            })
        }
    }
    }
}

@Composable
internal fun SiteGameTiles(model: StagingModel) {
    if (model.arenaSite.isEmpty()) return
    GameHeading("More games")
    model.arenaSite.forEach { game ->
        GamePanel(tone = when (game) { SiteGame.Calling -> Tone.Gold; SiteGame.Simple -> Tone.Paper; SiteGame.Events -> Tone.Bead; SiteGame.Classes -> Tone.Sea },
            onClick = {
                when (game) {
                    SiteGame.Classes -> model.openPage(PlayerTab.ClassRace)
                    // These two keep the Arena underneath, so Back returns to it at once.
                    SiteGame.Calling -> model.playerPage(PlayerTab.Calling)
                    SiteGame.Simple -> model.playerPage(PlayerTab.Simple)
                    else -> model.openSite(game.title, game.path)
                }
            },
            enabled = !model.busy) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Icon(when (game) {
                    SiteGame.Calling -> Icons.Rounded.RecordVoiceOver
                    SiteGame.Simple -> Icons.Rounded.Calculate
                    SiteGame.Events -> Icons.Rounded.MilitaryTech
                    SiteGame.Classes -> Icons.Rounded.Groups
                }, null, Modifier.size(56.dp))
                Column(Modifier.weight(1f)) {
                    Text(game.title, style = MaterialTheme.typography.headlineSmall)
                    Text(game.hint)
                }
            }
        }
    }
}
