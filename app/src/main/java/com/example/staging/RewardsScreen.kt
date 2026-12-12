package com.example.staging

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

internal fun JSONObject.claimPeriod(): String? =
    field("period").takeIf { it.isNotBlank() && optBoolean("ready") && !optBoolean("claimed") }

internal fun JSONObject.rewardCoins() = optInt("coins") + optInt("duplicate_coins")

private val chests = linkedMapOf("daily" to "Daily chest", "weekly" to "Weekly chest", "levelup" to "Tier chest")

@Composable
internal fun RewardsScreen(model: StagingModel) {
    var cards by rememberSaveable { mutableStateOf(false) }
    BackHandler { if (!model.busy) model.playerPage(null) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton({ model.playerPage(null) }, enabled = !model.busy) { Text("← Home") }
        TextButton({ model.openRewards() }, enabled = !model.busy) { Text("Refresh") }
    }
    model.reveal?.let { prize ->
        val scale = remember(prize) { Animatable(0.3f) }
        val feel = rememberGameFeel()
        LaunchedEffect(prize) {
            if (!prize.optBoolean("already")) feel.play(Fx.Chest)
            scale.animateTo(1f, spring(dampingRatio = 0.48f, stiffness = 160f))
            if (!prize.optBoolean("already") && prize.rewardCoins() > 0) feel.play(Fx.Coin)
        }
        AlertDialog(onDismissRequest = model::dismissReward,
            title = { Text(if (prize.optBoolean("already")) "Already collected" else "Chest opened!") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("🎁", Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value }, fontSize = 64.sp)
                    Text("+${prize.rewardCoins()} coins", style = MaterialTheme.typography.headlineSmall)
                    prize.optJSONObject("card")?.let {
                        Text(it.field("name"), style = MaterialTheme.typography.titleMedium)
                        Text(it.field("fact"))
                        if (prize.optBoolean("duplicate")) Text("Includes ${prize.optInt("duplicate_coins")} bonus coins for a duplicate")
                    }
                    prize.optJSONObject("item")?.let { Text("New item · " + it.field("name")) }
                    Text("Balance · ${prize.optInt("balance")} coins")
                }
            }, confirmButton = { Button(model::dismissReward) { Text("Done") } })
    }
    val data = model.rewards ?: return
    val collection = data.optJSONArray("cards")?.records().orEmpty().sortedByDescending { it.optInt("copies") > 0 }
    val owned = collection.count { it.optInt("copies") > 0 }
    Text("Rewards", style = MaterialTheme.typography.headlineMedium)
    Text("🪙  ${data.optJSONObject("coins")?.optInt("balance")} coins", style = MaterialTheme.typography.titleLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FilterChip(!cards, { cards = false }, { Text("Chests") })
        FilterChip(cards, { cards = true }, { Text("Cards · $owned / ${collection.size}") })
    }
    if (cards) {
        Text("Open chests to uncover the stories behind each card.")
        collection.forEach { card ->
            val copies = card.optInt("copies")
            val found = copies > 0
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor =
                if (found) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("#${card.field("number")} · ${card.field("rarity").uppercase()} · " + if (found) "×$copies" else "🔒 Locked",
                        style = MaterialTheme.typography.labelMedium)
                    Text(card.field("name"), style = MaterialTheme.typography.titleLarge)
                    Text(card.field("subtitle"))
                    if (found) Text(card.field("fact"))
                }
            }
        }
        return
    }
    chests.forEach { (kind, title) ->
        val chest = data.optJSONObject("chests")?.optJSONObject(kind) ?: return@forEach
        val ready = chest.claimPeriod() != null
        val claimed = chest.optBoolean("claimed")
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text((if (claimed) "✅ " else if (ready) "🎁 " else "🔒 ") + title, style = MaterialTheme.typography.titleLarge)
                if (claimed) Text("Collected")
                else {
                    if (kind == "daily" && !ready) Text("Complete a practice round today.")
                    if (kind == "levelup" && !ready) {
                        val tier = chest.optJSONObject("tier")
                        val target = tier?.optInt("next_floor") ?: 0
                        Text(if (target > 0) "${chest.optInt("season_xp")} / $target XP to ${tier?.field("next_name")}" else "No new tier reward yet.")
                    }
                    chest.optJSONArray("quests")?.records()?.forEach { quest ->
                        val goal = quest.optInt("goal").coerceAtLeast(1)
                        val done = quest.optInt("done").coerceIn(0, goal)
                        Text("${quest.field("label")} · $done/$goal")
                        LinearProgressIndicator(progress = { done.toFloat()/goal }, modifier = Modifier.fillMaxWidth())
                    }
                    data.optJSONObject("odds")?.optJSONObject(kind)?.let {
                        Text("Card chance ${it.optInt("card_chance")}% · Item chance ${it.optInt("item_chance")}%", style = MaterialTheme.typography.bodySmall)
                    }
                    if (ready) Button({ model.claimChest(kind) }, enabled = !model.busy && model.reveal == null) {
                        Text("Open ${title.lowercase()}")
                    }
                }
            }
        }
    }
}
