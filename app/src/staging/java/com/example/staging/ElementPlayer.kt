package com.example.staging

import android.os.SystemClock.elapsedRealtime
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ui.screens.NumericKeypad

@Composable
internal fun ElementPlayer(run: TrainingRun, now: Long, model: StagingModel) {
    val i = run.cursor
    val total = run.items.length()
    val answered = run.answers.count { it.isNotBlank() }
    val value = run.answers[i]
    var confirm by remember(run) { mutableStateOf(false) }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Submit worksheet?") }, text = { Text("$answered of $total answered. You can still go back and make changes.") },
        confirmButton = { TextButton(model::finishTraining, enabled = !model.busy) { Text("Submit") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Keep practising") } })
    Text("${(run.end - now + 999) / 1000}s left   ·   $answered of $total answered")
    LinearProgressIndicator(progress = { answered.toFloat() / total }, modifier = Modifier.fillMaxWidth())
    Text("${run.data.optString("title")} · Q${i + 1}", style = MaterialTheme.typography.titleMedium)
    val calendar = run.config.module == "calendar"
    if (run.config.module == "additions") {
        Text(run.prompt(), fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            style = MaterialTheme.typography.titleMedium)
    } else Text(run.prompt(), style = MaterialTheme.typography.headlineMedium)
    if (calendar) {
        weekdays.chunked(2).forEachIndexed { row, days ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                days.forEachIndexed { column, day ->
                    val index = row * 2 + column
                    FilterChip(value == index.toString(), {
                        val time = elapsedRealtime()
                        run.write(index.toString(), time)
                        run.move(1, time)
                    }, { Text(day) }, Modifier.weight(1f))
                }
            }
        }
    } else {
        val answer = if (run.config.module == "square_roots") {
            val split = run.rootSlots - 5
            val slots = value.padEnd(run.rootSlots, '_')
            slots.take(split) + "." + slots.drop(split)
        } else value.ifBlank { "Your answer" }
        Text(answer, style = MaterialTheme.typography.titleLarge)
    }
    val separator = when (run.config.key) {
        "ratio" -> "/"
        "prime_factors" -> "x"
        else -> null
    }
    if (separator != null) OutlinedButton({ run.write(value + separator, elapsedRealtime()) },
        enabled = value.isNotBlank() && separator !in value) { Text("Insert $separator") }
    fun advance() {
        if (i < total - 1) run.move(1, elapsedRealtime()) else confirm = true
    }
    if (!calendar) NumericKeypad(value.isNotEmpty(), i == total - 1, 44.dp,
        { run.write(value + it, elapsedRealtime()) }, { run.write(value.dropLast(1), elapsedRealtime()) }, { advance() })
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton({ run.move(-1, elapsedRealtime()) }, enabled = i > 0) { Text("Previous") }
        TextButton({ run.move(1, elapsedRealtime()) }, enabled = i < total - 1) { Text("Skip") }
        TextButton({ confirm = true }, enabled = answered > 0 && !model.busy) { Text("Finish & save") }
    }
}
