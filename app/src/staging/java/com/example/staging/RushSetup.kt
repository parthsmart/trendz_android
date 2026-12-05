package com.example.staging

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
    Row {
        Text("Rush", Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge)
        TextButton(model::leaveRush, enabled = !model.busy) { Text("Back home") }
    }
    @Composable fun choices(options: Map<String, String>, current: String, select: (String) -> Unit) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (key, label) ->
                FilterChip(current == key, { select(key) }, { Text(label) }, enabled = !model.busy)
            }
        }
    }
    choices(mapOf("classic" to "Classic", "survival" to "Survival"), variant) { variant = it }
    Text(if (variant == "classic") "Score as many as you can before time runs out." else "Three wrong answers end the run. Skip for free.")
    choices(mapOf("60" to "1 min", "120" to "2 min", "180" to "3 min"), seconds.toString()) { seconds = it.toInt() }
    if (restricted) Text("Add & subtract") else
        choices(mapOf("add_sub" to "+ / −", "mul_div" to "× / ÷", "mixed" to "All four"), mix) { mix = it }
    val best = model.dashboard?.rush?.let { config.best(it) }
    Text(best?.let { "Personal best · $it correct" } ?: "Set your first record for this combination")
    Button({ model.startRush(config) }, Modifier.fillMaxWidth(), enabled = !model.busy) { Text("Start Rush") }
    Text("Level leaderboard", style = MaterialTheme.typography.titleLarge)
    choices(mapOf("week" to "This week", "month" to "This month"), period) { period = it }
    val board = rows
    when {
        failed -> TextButton({ retry++ }) { Text("Leaderboard unavailable · Retry") }
        board == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
        board.length() == 0 -> Text("No scores yet. Take the lead!")
        else -> repeat(board.length()) { i ->
            val row = board.getJSONObject(i)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("#${row.optInt("rank")}")
                Text(if (row.optBoolean("is_me")) "You" else row.optString("display_name"), Modifier.weight(1f))
                Text("${row.optInt("best")} correct", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
