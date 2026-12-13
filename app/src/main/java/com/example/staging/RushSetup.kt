package com.example.staging

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.json.JSONArray

internal val mixLabels = mapOf("add_sub" to "Add & subtract", "mul_div" to "Multiply & divide", "mixed" to "All four")
internal data class RushConfig(val seconds: Int, val variant: String, val mix: String) {
    fun best(rows: JSONArray): Int? = List(rows.length()) { rows.getJSONObject(it) }.firstOrNull {
        it.optString("variant") == variant && it.optString("mix") == mix && it.optInt("seconds") == seconds
    }?.getInt("best")
}

@Composable
internal fun RushSetup(model: StagingModel) {
    BackHandler { model.leaveRush() }
    var seconds by rememberSaveable { mutableIntStateOf(60) }
    var variant by rememberSaveable { mutableStateOf("classic") }
    var mix by rememberSaveable { mutableStateOf("add_sub") }
    var period by rememberSaveable { mutableStateOf("week") }
    val level = model.dashboard?.level.orEmpty().trim()
    val restricted = level.isBlank() || level.startsWith("KA-", true)
    val config = RushConfig(seconds, variant, if (restricted) "add_sub" else mix)
    var rows by remember(config, period) { mutableStateOf<JSONArray?>(null) }
    var failed by remember(config, period) { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(config, period, retry) {
        failed = false
        delay(200)
        try { rows = model.rushBoard(config, period) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    GameTitleBar("Rush", model::leaveRush, !model.busy)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf("classic" to "Classic", "survival" to "Survival").forEach { (key, label) ->
            GamePanel(Modifier.weight(1f), if (variant == key) Tone.Sea else Tone.Paper, { variant = key }, !model.busy, PaddingValues(12.dp), 4.dp) {
                if (key == "classic") BoltArt(Modifier.size(48.dp)) else HeartArt(Modifier.size(48.dp))
                Text(label, style = MaterialTheme.typography.titleLarge)
                Text(if (key == "classic") "Score all you can before time runs out" else "Three wrong answers and it’s over", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    GameHeading("How long?")
    GameChoices(listOf(60 to "1 min", 120 to "2 min", 180 to "3 min"), seconds, !model.busy) { seconds = it }
    if (!restricted) {
        GameHeading("What?")
        GameChoices(listOf("add_sub" to "+ and −", "mul_div" to "× and ÷", "mixed" to "All four"), mix, !model.busy, Tone.Brass) { mix = it }
    }
    val best = model.dashboard?.rush?.let { config.best(it) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TrophyArt(Modifier.size(40.dp))
        Text(best?.let { "Your best: $it correct" } ?: "No score here yet. Set your first one!", style = MaterialTheme.typography.titleLarge)
    }
    GameButton({ model.startRush(config) }, Modifier.fillMaxWidth(), enabled = !model.busy, big = true) { Text("Start Rush") }
    GameHeading("Top scores in your level")
    GameChoices(listOf("week" to "This week", "month" to "This month"), period, !model.busy) { period = it }
    val board = rows
    when {
        failed -> GameEmpty("Scores didn’t load") { GameButton({ retry++ }, tone = Tone.Sand) { Text("Try again") } }
        board == null -> GameLoading("Loading scores…")
        board.length() == 0 -> GameEmpty("No scores yet", "Take the lead!")
        else -> board.records().forEach { row ->
            BoardRow("#${row.optInt("rank")}", row.optInt("rank"), row.optString("display_name"), "${row.optInt("best")}", row.optBoolean("is_me"))
        }
    }
}
