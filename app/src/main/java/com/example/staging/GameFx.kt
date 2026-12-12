package com.example.staging

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import com.example.R

/** Short game sounds bundled with the app (generated tones, no third-party audio). */
internal enum class Fx(val res: Int, val strongBuzz: Boolean) {
    Tap(R.raw.fx_tap, false),
    Correct(R.raw.fx_correct, false),
    Wrong(R.raw.fx_wrong, true),
    Coin(R.raw.fx_coin, false),
    Chest(R.raw.fx_chest, true),
    LevelUp(R.raw.fx_levelup, true),
    Win(R.raw.fx_win, true),
}

/** One SoundPool for the whole app; sounds load once and play instantly after that. */
internal object GameSounds {
    private var pool: SoundPool? = null
    private val ids = mutableMapOf<Fx, Int>()
    private const val PREFS = "trendz_game"
    private const val MUTED = "sound_muted"

    fun muted(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(MUTED, false)
    fun setMuted(context: Context, value: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(MUTED, value).apply()

    @Synchronized
    private fun ensure(context: Context): SoundPool {
        pool?.let { return it }
        val created = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
        Fx.entries.forEach { ids[it] = created.load(context.applicationContext, it.res, 1) }
        pool = created
        return created
    }

    fun play(context: Context, fx: Fx) {
        if (muted(context)) return
        runCatching { ensure(context).play(ids.getValue(fx), 0.8f, 0.8f, 1, 0, 1f) }
    }

    fun warmUp(context: Context) { runCatching { ensure(context) } }
}

/** Sound plus a matching buzz; use from composables. */
internal class GameFeel(private val context: Context, private val haptics: HapticFeedback) {
    fun play(fx: Fx) {
        GameSounds.play(context, fx)
        haptics.performHapticFeedback(if (fx.strongBuzz) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove)
    }
}

@Composable
internal fun rememberGameFeel(): GameFeel {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val feel = remember(context, haptics) { GameFeel(context, haptics) }
    LaunchedEffect(Unit) { GameSounds.warmUp(context) }
    return feel
}

/** Plays [fx] each time [counter] goes up (not on first show). */
@Composable
internal fun FxOnIncrease(counter: Int, fx: Fx, feel: GameFeel = rememberGameFeel()) {
    val last = remember { intArrayOf(counter) }
    LaunchedEffect(counter) {
        if (counter > last[0]) feel.play(fx)
        last[0] = counter
    }
}

/** "🔥 ×5 combo" that pops a little each time the streak of correct answers grows. */
@Composable
internal fun ComboMeter(combo: Int) {
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (combo >= 3) 1f else 0.85f,
        androidx.compose.animation.core.spring(dampingRatio = 0.4f, stiffness = 600f), label = "combo")
    val bump = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(combo) {
        if (combo >= 3) {
            bump.snapTo(1.25f)
            bump.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.35f, stiffness = 500f))
        }
    }
    // Always takes the same height, so the keypad never jumps when the meter appears.
    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.height(36.dp), contentAlignment = androidx.compose.ui.Alignment.CenterStart) {
        if (combo >= 3) androidx.compose.material3.Text(comboLabel(combo),
            androidx.compose.ui.Modifier.graphicsLayer { scaleX = scale * bump.value; scaleY = scale * bump.value },
            style = androidx.compose.material3.MaterialTheme.typography.titleLarge,
            color = androidx.compose.ui.graphics.Color(0xFFE8590C),
            fontWeight = androidx.compose.ui.text.font.FontWeight.Black)
    }
}

internal fun comboLabel(combo: Int) = when {
    combo >= 15 -> "🔥 ×$combo  UNSTOPPABLE"
    combo >= 10 -> "🔥 ×$combo  ON FIRE"
    combo >= 5 -> "🔥 ×$combo  combo!"
    else -> "🔥 ×$combo"
}
