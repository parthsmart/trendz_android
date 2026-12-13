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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import org.json.JSONObject

internal data class RaceStyle(val pet: String = "", val runner: String = "", val entrance: String = "",
    val victory: String = "", val sound: String = "")

/** The items this version can show, by store slot. Anything newer is left out until the app knows it. */
private val known = mapOf(
    "pet" to setOf("hamster", "turtle", "cat", "pup", "penguin", "phoenix", "beetle"),
    "runner" to setOf("bead", "plane", "rocket", "racecar", "comet", "lightning", "flame"),
    "entrance" to setOf("spark", "whoosh", "portal", "thunder"),
    "victory" to setOf("confetti", "fireworks", "beads", "trophy", "crown", "spotlight")
)
private val packs = mapOf("classic" to 1, "chime" to 3, "arcade" to 5, "marimba" to 7, "star" to 9)

internal fun raceStyleFrom(enabled: Boolean, extras: JSONObject?): RaceStyle {
    if (!enabled || extras == null) return RaceStyle()
    fun item(slot: String) = extras.field(slot).takeIf { it in known.getValue(slot) }.orEmpty()
    return RaceStyle(item("pet"), item("runner"), item("entrance"), item("victory"),
        extras.field("sound_pack").takeIf { it in packs }.orEmpty())
}

@Composable
internal fun RunnerTrack(progress: Float, runner: String, color: Color) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.CenterStart) {
        GameBar(progress, color = color, track = color.copy(alpha = .22f), height = 12.dp, animate = false)
        itemIcon(runner)?.let { Icon(it, null, Modifier.offset(x = (maxWidth - 26.dp).coerceAtLeast(0.dp) * progress.coerceIn(0f, 1f)).size(24.dp)) }
    }
}

@Composable
internal fun EffectIcon(key: String) {
    val icon = itemIcon(key) ?: return
    val pop = remember(icon) { Animatable(0f) }
    LaunchedEffect(icon) { pop.animateTo(1f, spring(dampingRatio = .38f, stiffness = 100f)) }
    Icon(icon, null, Modifier.size(60.dp).graphicsLayer {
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemIcon(style.pet)?.let { Icon(it, null, Modifier.size(24.dp)) }
                    Text("You")
                }
                RunnerTrack(progress.value, style.runner, MaterialTheme.colorScheme.primary)
                if (style.sound.isNotEmpty()) {
                    Text("Playing the victory sound")
                    Cue(style.sound, "preview", true)
                }
            }
        }
    }, confirmButton = { GameButton(close, tone = Tone.Leaf) { Text("Done") } },
        dismissButton = { GameButton({ replay++ }, tone = Tone.Sand) { Text("Replay") } })
}
