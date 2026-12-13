package com.example.staging

import android.os.SystemClock.elapsedRealtime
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun ElementPlayer(run: TrainingRun, now: Long, model: StagingModel, leave: () -> Unit) {
    val i = run.cursor
    val total = run.items.length()
    val answered = run.answers.count { it.isNotBlank() }
    val value = run.answers[i]
    var confirm by remember(run) { mutableStateOf(false) }
    if (confirm) GameConfirm("Hand in?", "$answered of $total answered. You can still go back and make changes.", "Hand in", "Keep going",
        model::finishTraining, { confirm = false }, !model.busy, Tone.Leaf)
    val calendar = run.config.module == "calendar"
    val separator = when (run.config.key) {
        "ratio" -> "/"
        "prime_factors" -> "x"
        else -> null
    }
    fun advance() {
        if (i < total - 1) run.move(1, elapsedRealtime()) else confirm = true
    }
    PlayField(top = {
        PlayTop(leave, ((run.end - now + 999) / 1000).toInt().coerceAtLeast(0), (run.end - now).toFloat() / (run.end - run.start).coerceAtLeast(1),
            "$answered/$total", "answered", !model.busy)
        SceneText(listOf(run.data.optString("title"), "Question ${i + 1}").filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.titleSmall)
    }, keys = {
        if (calendar) weekdays.chunked(2).forEachIndexed { row, days ->
            Row(Modifier.widthIn(max = 560.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                days.forEachIndexed { column, day ->
                    val index = (row * 2 + column).toString()
                    GameButton({
                        val time = elapsedRealtime()
                        run.write(index, time)
                        run.move(1, time)
                    }, Modifier.weight(1f), tone = if (value == index) Tone.Gold else Tone.Paper) { Text(day) }
                }
            }
        } else {
            if (separator != null) GameButton({ run.write(value + separator, elapsedRealtime()) }, tone = Tone.Sand,
                enabled = value.isNotBlank() && separator !in value) { Text("Insert $separator") }
            GameKeypad(value.isNotEmpty(), { run.write(value + it, elapsedRealtime()) }, { run.write(value.dropLast(1), elapsedRealtime()) },
                { advance() }, enabled = !model.busy, submitLabel = if (i == total - 1) "Hand in" else "Next")
        }
        Row(Modifier.widthIn(max = 560.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            GameLink("Previous", { run.move(-1, elapsedRealtime()) }, enabled = i > 0)
            GameLink("Skip", { run.move(1, elapsedRealtime()) }, enabled = i < total - 1)
            GameLink("Finish and save", { confirm = true }, enabled = answered > 0 && !model.busy)
        }
    }) {
        PopStage(i, modifier = Modifier.fillMaxSize()) {
            val additions = run.config.module == "additions"
            val answer = when {
                calendar -> value.toIntOrNull()?.let { weekdays[it] }.orEmpty()
                run.config.module == "square_roots" -> {
                    val split = run.rootSlots - 5
                    val slots = value.padEnd(run.rootSlots, '_')
                    slots.take(split) + "." + slots.drop(split)
                }
                else -> value
            }
            QuestionBoard(if (additions) null else run.prompt(), if (additions) run.prompt().lines() else null, answer, Modifier.fillMaxWidth(),
                if (calendar) "Which day?" else "?")
        }
    }
}
