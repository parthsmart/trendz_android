package com.example.staging

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

private fun unit(currency: String) = if (currency == "coins") "coins" else "XP"

internal fun prizeStatus(status: String, currency: String): String {
    val back = if (currency == "coins") "coins returned" else "XP returned"
    return when (status) {
        "requested" -> "Waiting: collect it from your trainer"
        "given" -> "Collected"
        "rejected" -> "Not given ($back)"
        "cancelled" -> "Cancelled ($back)"
        else -> status
    }
}

/** What the button under a prize should say, and whether it can be pressed. */
internal fun prizeButton(item: JSONObject, coins: Long, xp: Long): Pair<String, Boolean> {
    if (!item.isNull("stock") && item.optLong("stock") <= 0) return "Out of stock" to false
    val currency = item.field("currency")
    val short = item.optLong("cost") - if (currency == "coins") coins else xp
    return if (short > 0) "$short ${unit(currency)} to go" to false else "Get it" to true
}

/** The website's Store prizes: spend coins or XP on things collected at the centre. */
@Composable
internal fun PrizeShopScreen(model: StagingModel) =
    Loaded("Prize shop", model, model::prizeShop, back = { model.playerPage(PlayerTab.Rewards) }) { first ->
        var shop by remember(first) { mutableStateOf(first) }
        var asking by remember { mutableStateOf<JSONObject?>(null) }
        var note by remember { mutableStateOf("") }
        var working by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()

        fun send(done: String, call: suspend () -> JSONObject) {
            working = true
            note = ""
            scope.launch {
                try { shop = call(); note = done }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { note = friendlyError(e) }
                working = false
            }
        }

        val items = shop.optJSONArray("items")?.records().orEmpty()
        val mine = shop.optJSONArray("redemptions")?.records().orEmpty()
        val coins = shop.optLong("coins")
        val xp = shop.optLong("balance")
        val coinPrizes = items.any { it.field("currency") == "coins" }
        val xpPrizes = items.any { it.field("currency") != "coins" } || !coinPrizes

        GamePanel(tone = Tone.Night) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                if (coinPrizes) Column {
                    Text("$coins", style = MaterialTheme.typography.headlineMedium)
                    Text("coins to spend")
                }
                if (xpPrizes) Column {
                    Text("$xp", style = MaterialTheme.typography.headlineMedium)
                    Text("XP to spend")
                }
            }
            Text(if (coinPrizes) "Class prizes are paid in coins and handed out by your teacher."
                else "Spending XP never lowers your level, tier or place on the leaderboard.")
        }
        if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.titleMedium)

        if (items.isEmpty()) GameEmpty("No prizes yet", "Your trainer will add some soon.")
        items.forEach { item ->
            val (label, open) = prizeButton(item, coins, xp)
            GamePanel {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Rounded.CardGiftcard, null, Modifier.size(40.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.field("name"), style = MaterialTheme.typography.titleLarge)
                        item.field("description").takeIf(String::isNotBlank)?.let { Text(it, color = Play.InkSoft) }
                        val left = if (item.isNull("stock")) "" else " · ${item.optLong("stock")} left"
                        Text("${item.optLong("cost")} ${unit(item.field("currency"))}$left", style = MaterialTheme.typography.titleMedium)
                    }
                }
                if (shop.optBoolean("can_request"))
                    GameButton({ asking = item }, Modifier.fillMaxWidth(), open && !working, if (open) Tone.Leaf else Tone.Sand) { Text(label) }
            }
        }

        if (mine.isNotEmpty()) {
            GameHeading("My prizes")
            mine.forEach { row ->
                GamePanel {
                    Text(row.field("name"), style = MaterialTheme.typography.titleLarge)
                    Text("${row.optLong("cost")} ${unit(row.field("currency"))} · ${shortDay(row.field("requested_at"))}", color = Play.InkSoft)
                    Text(prizeStatus(row.field("status"), row.field("currency")) +
                        row.field("note").takeIf(String::isNotBlank)?.let { ": $it" }.orEmpty())
                    if (row.field("status") == "requested" && shop.optBoolean("can_request"))
                        GameLink("Cancel this request", { send("Cancelled. It has been given back to you.") { model.cancelPrize(row.getLong("id")) } },
                            enabled = !working)
                }
            }
        }

        asking?.let { item ->
            GameConfirm("Get ${item.field("name")}?",
                "This spends ${item.optLong("cost")} ${unit(item.field("currency"))}. Your trainer will hand it to you at the centre.",
                "Get it", "Not now", {
                    asking = null
                    send("Asked for. Collect it from your trainer.") { model.requestPrize(item.getLong("id")) }
                }, { asking = null }, yesTone = Tone.Leaf)
        }
    }
