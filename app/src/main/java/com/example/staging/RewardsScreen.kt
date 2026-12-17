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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

internal fun JSONObject.claimPeriod(): String? =
    field("period").takeIf { it.isNotBlank() && optBoolean("ready") && !optBoolean("claimed") }

internal fun JSONObject.rewardCoins() = optInt("coins") + optInt("duplicate_coins")

private val chests = linkedMapOf("daily" to "Daily prize", "weekly" to "Weekly prize", "levelup" to "Tier prize")

private fun rarityTone(rarity: String) = when (rarity.lowercase()) {
    "legendary" -> Tone.Gold
    "epic" -> Tone.Brass
    "rare" -> Tone.Sea
    else -> Tone.Leaf
}

@Composable
private fun ChestReveal(prize: JSONObject, close: () -> Unit) {
    val already = prize.optBoolean("already")
    val lid = remember(prize) { Animatable(0f) }
    val loot = remember(prize) { Animatable(0f) }
    val feel = rememberGameFeel()
    LaunchedEffect(prize) {
        if (!already) feel.play(Fx.Chest)
        lid.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 140f, visibilityThreshold = .02f))
    }
    LaunchedEffect(prize) {
        loot.animateTo(1f, tween(420, 420, FastOutSlowInEasing))
        if (!already && prize.rewardCoins() > 0) feel.play(Fx.Coin)
    }
    FullMoment(close, confetti = !already) {
        SceneText(if (already) "Already collected" else "Prize opened!", style = MaterialTheme.typography.displaySmall, align = TextAlign.Center)
        ChestArt(Modifier.size(190.dp), open = { lid.value })
        Column(Modifier.graphicsLayer { alpha = loot.value; translationY = (1f - loot.value) * 60.dp.toPx() },
            Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CoinArt(Modifier.size(40.dp))
                SceneText("+${prize.rewardCoins()} coins", style = MaterialTheme.typography.headlineLarge, color = Play.Gold)
            }
            prize.optJSONObject("card")?.let { card ->
                GamePanel(tone = rarityTone(card.field("rarity"))) {
                    Text("New card".takeUnless { prize.optBoolean("duplicate") } ?: "Card you already have", style = MaterialTheme.typography.labelLarge)
                    Text(card.field("name"), style = MaterialTheme.typography.headlineSmall)
                    Text(card.field("fact"))
                    if (prize.optBoolean("duplicate")) Text("Includes ${prize.optInt("duplicate_coins")} bonus coins for a duplicate")
                }
            }
            prize.optJSONObject("item")?.let { GamePanel(tone = Tone.Gold) { Text("New item: " + it.field("name"), style = MaterialTheme.typography.titleLarge) } }
            SceneText("You now have ${prize.optInt("balance")} coins")
        }
        GameButton(close, Modifier.fillMaxWidth(), big = true) { Text("Done") }
    }
}

@Composable
internal fun RewardsScreen(model: StagingModel) {
    var cards by rememberSaveable { mutableStateOf(false) }
    var reading by remember { mutableStateOf<JSONObject?>(null) }
    BackHandler { if (!model.busy) model.playerPage(null) }
    model.reveal?.let { ChestReveal(it, model::dismissReward) }
    GameTitleBar("Rewards", refresh = { model.openRewards() }, refreshEnabled = !model.busy)
    val data = model.rewards
    if (data == null) {
        if (model.busy) GameLoading("Fetching your prizes…") else GameEmpty("Your prizes didn’t load", "Tap refresh to try again.")
        return
    }
    val collection = data.optJSONArray("cards")?.records().orEmpty().sortedByDescending { it.optInt("copies") > 0 }
    val owned = collection.count { it.optInt("copies") > 0 }
    GameChoices(listOf(false to "Prizes", true to "Cards $owned/${collection.size}"), cards, tone = Tone.Brass) { cards = it }
    if (cards) {
        GameBar(owned.toFloat() / collection.size.coerceAtLeast(1), color = Play.Gold, track = Color(0x40FFFFFF))
        Text("Open prizes to find cards. Tap one you own to read its story.")
        collection.chunked(2).forEach { pair ->
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { card ->
                    val copies = card.optInt("copies")
                    val found = copies > 0
                    GamePanel(Modifier.weight(1f).fillMaxHeight(), if (found) rarityTone(card.field("rarity")) else Tone.Off,
                        if (found) ({ reading = card }) else null, padding = PaddingValues(13.dp), spacing = 4.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("#${card.field("number")}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            if (found) Text("×$copies", style = MaterialTheme.typography.titleMedium) else LockArt(Modifier.size(22.dp))
                        }
                        Text(card.field("name"), style = MaterialTheme.typography.titleLarge)
                        Text(card.field("subtitle"), style = MaterialTheme.typography.bodySmall)
                        Text(card.field("rarity").replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelLarge)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        reading?.let { card ->
            FullMoment({ reading = null }, confetti = false) {
                GamePanel(tone = rarityTone(card.field("rarity")), padding = PaddingValues(22.dp), spacing = 12.dp) {
                    Text("#${card.field("number")} · ${card.field("rarity").replaceFirstChar { it.uppercase() }}", style = MaterialTheme.typography.titleMedium)
                    Text(card.field("name"), style = MaterialTheme.typography.displaySmall)
                    Text(card.field("subtitle"), style = MaterialTheme.typography.titleMedium)
                    Text(card.field("fact"), style = MaterialTheme.typography.bodyLarge)
                }
                GameButton({ reading = null }, tone = Tone.Sand) { Text("Close") }
            }
        }
        return
    }
    chests.forEach { (kind, title) ->
        val chest = data.optJSONObject("chests")?.optJSONObject(kind) ?: return@forEach
        val ready = chest.claimPeriod() != null
        val claimed = chest.optBoolean("claimed")
        GamePanel(tone = if (ready) Tone.Gold else Tone.Paper, spacing = 10.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (ready) WaitingChest(kind) else ChestArt(Modifier.size(88.dp), kind, locked = !claimed, open = { if (claimed) .8f else 0f })
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, style = MaterialTheme.typography.headlineSmall)
                    if (claimed) Text("Collected") else if (ready) Text("Ready to open!", style = MaterialTheme.typography.titleMedium)
                    if (kind == "daily" && !ready && !claimed) Text("Complete a practice round today.")
                    if (kind == "levelup" && !ready && !claimed) {
                        val tier = chest.optJSONObject("tier")
                        val target = tier?.optInt("next_floor") ?: 0
                        Text(if (target > 0) "${chest.optInt("season_xp")} / $target XP to ${tier?.field("next_name")}" else "No new tier reward yet.")
                        if (target > 0) GameBar(chest.optInt("season_xp").toFloat() / target, color = Play.Brass)
                    }
                }
            }
            if (!claimed) {
                chest.optJSONArray("quests")?.records()?.forEach { quest ->
                    val goal = quest.optInt("goal").coerceAtLeast(1)
                    val done = quest.optInt("done").coerceIn(0, goal)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(quest.field("label"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        if (done >= goal) CheckArt(Modifier.size(22.dp)) else Text("$done/$goal", style = MaterialTheme.typography.titleSmall)
                    }
                    GameBar(done.toFloat() / goal, height = 12.dp)
                }
                data.optJSONObject("odds")?.optJSONObject(kind)?.let {
                    Text("Card chance ${it.optInt("card_chance")}% · Item chance ${it.optInt("item_chance")}%", style = MaterialTheme.typography.bodySmall)
                }
                if (ready) GameButton({ model.claimChest(kind) }, Modifier.fillMaxWidth(), enabled = !model.busy && model.reveal == null, big = true, fx = null) {
                    Text("Open ${title.lowercase()}")
                }
            }
        }
    }
    GameButton({ model.openPage(PlayerTab.Prizes) }, Modifier.fillMaxWidth(), !model.busy, Tone.Paper) { Text("Prize shop at your centre") }
}

/** A chest that is ready rattles now and then. */
@Composable
private fun WaitingChest(kind: String) {
    val shake by rememberInfiniteTransition(label = "Chest").animateFloat(0f, 0f, infiniteRepeatable(keyframes {
        durationMillis = 2400
        0f at 1500; -7f at 1580; 7f at 1680; -6f at 1780; 5f at 1880; 0f at 2000
    }), label = "shake")
    ChestArt(Modifier.size(88.dp).graphicsLayer { rotationZ = shake }, kind)
}
