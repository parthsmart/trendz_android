package com.example.staging

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import org.json.JSONObject

internal data class RaceStyle(val pet: String = "", val runner: String = "", val entrance: String = "",
    val victory: String = "", val sound: String = "")

private val icons = mapOf(
    "pet" to mapOf("hamster" to "🐹", "turtle" to "🐢", "cat" to "🐈", "pup" to "🐶",
        "penguin" to "🐧", "phoenix" to "🔥", "beetle" to "🪲"),
    "runner" to mapOf("bead" to "🟠", "plane" to "✈️", "rocket" to "🚀", "racecar" to "🏎️",
        "comet" to "☄️", "lightning" to "⚡", "flame" to "🔥"),
    "entrance" to mapOf("spark" to "✨", "whoosh" to "💨", "portal" to "🌀", "thunder" to "🌩️"),
    "victory" to mapOf("confetti" to "🎉", "fireworks" to "🎆", "beads" to "🧮",
        "trophy" to "🏆", "crown" to "👑", "spotlight" to "🌟")
)
private val packs = mapOf("classic" to 1, "chime" to 3, "arcade" to 5, "marimba" to 7, "star" to 9)

internal fun raceStyleFrom(enabled: Boolean, extras: JSONObject?): RaceStyle {
    if (!enabled || extras == null) return RaceStyle()
    fun icon(slot: String) = icons[slot]?.get(extras.field(slot)).orEmpty()
    return RaceStyle(icon("pet"), icon("runner"), icon("entrance"), icon("victory"),
        extras.field("sound_pack").takeIf { it in packs }.orEmpty())
}

@Composable
internal fun RunnerTrack(progress: Float, runner: String, color: Color) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(7.dp),
            color = color, trackColor = color.copy(alpha = .18f))
        if (runner.isNotEmpty()) Text(runner, Modifier.offset(x = (maxWidth - 26.dp).coerceAtLeast(0.dp) * progress.coerceIn(0f, 1f)),
            fontSize = 19.sp)
    }
}

@Composable
internal fun EffectIcon(icon: String) {
    if (icon.isEmpty()) return
    val pop = remember(icon) { Animatable(0f) }
    LaunchedEffect(icon) { pop.animateTo(1f, spring(dampingRatio = .38f, stiffness = 100f)) }
    Text(icon, fontSize = 32.sp, modifier = Modifier.graphicsLayer {
        scaleX = pop.value
        scaleY = pop.value
        rotationZ = (1 - pop.value) * -55
    })
}

@Composable
private fun Cue(pack: String, event: String, celebrate: Boolean) {
    if (pack !in packs || event.isEmpty()) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(pack, event) {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
        val player = try { ToneGenerator(AudioManager.STREAM_MUSIC, 32) } catch (_: RuntimeException) { return@LaunchedEffect }
        try {
            for (step in 0..(if (celebrate) 2 else 0)) {
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) break
                player.startTone((packs.getValue(pack) + step * 2) % 10, 85)
                delay(125)
            }
        } finally { player.release() }
    }
}

@Composable
internal fun RaceAudio(race: LiveRace, correct: Int, won: Boolean, entering: Boolean) {
    if (race.style.sound.isEmpty()) return
    val event = when {
        won -> "win"
        race.finished -> ""
        entering -> "start"
        correct > 0 -> "score$correct"
        else -> ""
    }
    var cue by remember(race) { mutableStateOf("") }
    LaunchedEffect(race.id, event) {
        val key = "${race.id}/$event"
        if (event.isNotEmpty() && race.lastCue != key) {
            race.lastCue = key
            cue = key
        }
    }
    Cue(race.style.sound, cue, cue.endsWith("/win"))
}

@Composable
internal fun RacePreview(item: JSONObject, close: () -> Unit) {
    val slot = item.field("slot")
    val style = raceStyleFrom(true, JSONObject().put(slot, item.field("key").substringAfter('.')))
    var replay by remember { mutableIntStateOf(0) }
    AlertDialog(onDismissRequest = close, title = { Text(item.field("name")) }, text = {
        key(replay) {
            val progress = remember { Animatable(0f) }
            LaunchedEffect(Unit) { progress.animateTo(.95f, tween(1600)) }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (slot == "victory") "You won" else "Get ready", Modifier.weight(1f))
                    EffectIcon(style.entrance + style.victory)
                }
                Text(style.pet + " You")
                RunnerTrack(progress.value, style.runner, MaterialTheme.colorScheme.primary)
                if (style.sound.isNotEmpty()) {
                    Text("🔊 Victory sound")
                    Cue(style.sound, "preview", true)
                }
            }
        }
    }, confirmButton = { TextButton(close) { Text("Done") } },
        dismissButton = { TextButton({ replay++ }) { Text("Replay") } })
}
