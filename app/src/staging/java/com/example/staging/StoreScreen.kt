package com.example.staging

import android.util.Base64
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

internal val shelves = listOf("hair", "hair_color", "outfit", "outfit_color", "headwear", "headwear_color", "accessory", "background", "frame")
internal fun defaultAvatar() = JSONObject("""{"skin":2,"hair":"short","hair_color":"black","outfit":"tee","outfit_color":"blue","headwear":"none","headwear_color":"navy","accessories":[],"background":"sky","frame":"none"}""")

internal fun storeShelves(data: JSONObject) = if (data.optBoolean("extras_enabled"))
    shelves + listOf("pet", "runner", "victory", "entrance", "abacus_skin", "sound_pack", "emote_pack") else shelves

internal fun tryOn(look: JSONObject, key: String): JSONObject {
    val slot = key.substringBefore('.')
    require(slot in shelves)
    val value = key.substringAfter('.')
    val next = JSONObject(look.toString())
    if (slot != "accessory") return next.put(slot, value)
    val a = look.optJSONArray("accessories") ?: JSONArray()
    val values = List(a.length()) { a.getString(it) }
    return next.put("accessories", JSONArray(if (value in values) values - value else (values + value).takeLast(2)))
}

internal fun JSONObject.shopPrice() = optInt("price", optInt("cost", -1))

@Suppress("SetJavaScriptEnabled")
@Composable
private fun Portrait(look: String) {
    // Only bundled artwork runs here. Pass the student look as encoded data.
    AndroidView(modifier = Modifier.size(134.dp), factory = { context ->
        WebView(context).apply {
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.blockNetworkLoads = true
            settings.javaScriptEnabled = true
            setBackgroundColor(0)
        }
    }, onRelease = { it.destroy() }, update = { view ->
        if (view.tag != look) {
            view.tag = look
            val art = view.context.assets.open("avatarArt.js").bufferedReader().use { it.readText() }
            val encoded = Base64.encodeToString(look.toByteArray(), Base64.NO_WRAP)
            val html = "<style>body{margin:0}svg{width:100%}</style><body><script>" + art +
                "\ndocument.body.innerHTML=avatarSvg(JSON.parse(atob('$encoded')))</script>"
            view.loadData(Base64.encodeToString(html.toByteArray(), Base64.NO_WRAP), "text/html", "base64")
        }
    })
}

@Composable
internal fun StoreScreen(model: StagingModel) {
    var state by remember { mutableStateOf<JSONObject?>(null) }
    var look by remember { mutableStateOf(defaultAvatar()) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var inventory by remember { mutableStateOf(false) }
    var slot by remember { mutableStateOf("hair") }
    var preview by remember { mutableStateOf<JSONObject?>(null) }
    preview?.let { RacePreview(it) { preview = null } }
    var purchase by remember { mutableStateOf<JSONObject?>(null) }
    val scope = rememberCoroutineScope()
    fun request(action: String, value: String = "") {
        if (busy) return
        busy = true
        note = ""
        scope.launch {
            try {
                val result = model.shop(action, value)
                state = result
                if (action != "equip" && action != "buy") look = result.getJSONObject("style").optJSONObject("look") ?: defaultAvatar()
                note = when (action) {
                    "buy" -> "Added to inventory. Select it to try it on."
                    "equip" -> "Inventory updated"
                    "save" -> "Avatar saved"
                    "photo" -> "Profile photo restored"
                    else -> ""
                }
                if (action == "buy") inventory = true
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                state = null
                note = "Couldn’t confirm your store details. Refresh to check your items and balance."
            } finally { busy = false }
        }
    }
    LaunchedEffect(Unit) { request("load") }
    BackHandler { if (!busy) model.playerPage(null) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton({ model.playerPage(null) }, enabled = !busy) { Text("← Home") }
        TextButton({ request("load") }, enabled = !busy) { Text("Refresh") }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (note.isNotBlank()) Text(note)
    val data = state ?: return
    val coins = data.getJSONObject("coins").getInt("balance")
    val categories = storeShelves(data)
    val items = data.getJSONArray("items").records().filter { it.field("slot") in categories }
    val style = data.getJSONObject("style")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Portrait(look.toString())
        Column {
            Text("Avatar studio", style = MaterialTheme.typography.titleLarge)
            Text("🪙  $coins coins", style = MaterialTheme.typography.titleMedium)
            Button({ request("save", look.toString()) }, enabled = !busy) { Text("Save avatar") }
            if (data.optBoolean("has_photo") && style.field("mode") == "avatar")
                TextButton({ request("photo") }, enabled = !busy) { Text("Use photo") }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!inventory, { inventory = false }, { Text("Store") })
        FilterChip(inventory, { inventory = true }, { Text("Inventory · " + items.count { it.optBoolean("owned") }) })
    }
    var menu by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ menu = true }, Modifier.fillMaxWidth()) {
            Text(slot.replace('_',' ').replaceFirstChar { it.uppercase() } + "  ▼")
        }
        DropdownMenu(menu, { menu = false }) {
        categories.forEach { key ->
            DropdownMenuItem({ Text(key.replace('_',' ').replaceFirstChar { it.uppercase() }) }, { slot = key; menu = false })
        }
        }
    }
    if (inventory && slot in shelves) {
        Text("Skin tone · Tap to preview")
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            repeat(6) { i ->
                FilterChip(look.optInt("skin") == i, { look = JSONObject(look.toString()).put("skin", i) }, { Text("${i+1}") })
            }
        }
    }
    if (slot == "accessory") Text("Wear up to two. Tap again to remove.")
    val list = items.filter { it.field("slot") == slot && it.optBoolean("owned") == inventory }
    if (list.isEmpty()) Text(if (inventory) "No items here yet." else "You own this whole collection!")
    list.forEach { item ->
        val key = item.getString("key")
        val value = key.substringAfter('.')
        val price = item.shopPrice()
        val worn = if (slot == "accessory") look.optJSONArray("accessories")?.let { a ->
            (0 until a.length()).any { a.optString(it) == value }
        } == true else look.field(slot) == value
        val locked = item.field("unlock").isNotEmpty()
        val seasonal = item.field("season").let { it.isNotBlank() && it != data.field("season_theme") }
        OutlinedCard(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.field("name"), style = MaterialTheme.typography.titleMedium)
                    if (slot in listOf("runner", "pet", "entrance", "victory", "sound_pack"))
                        TextButton({ preview = item }) { Text("Preview") }
                    if (!inventory) Text(when {
                        locked -> item.field("how").ifBlank { "Earn through practice" }
                        seasonal -> "Season exclusive"
                        else -> "$price coins" + if (item.optBoolean("featured")) " · Sale" else ""
                    })
                }
                if (inventory && slot == "emote_pack") Text("Unlocked")
                else if (inventory && slot !in shelves) {
                    val active = style.optJSONObject("extras")?.field(slot).orEmpty().ifBlank { "none" } == value
                    TextButton({ request("equip", if (active) "$slot.none" else key) }, enabled = !busy && !(active && value == "none")) {
                        Text(if (!active) "Equip" else if (value == "none") "Selected" else "Remove")
                    }
                } else if (inventory) TextButton({ look = tryOn(look, key) }, enabled = !busy) {
                    Text(if (!worn) "Try on" else if (slot == "accessory") "Remove" else "Selected")
                } else if (!locked && !seasonal && price > 0) {
                    OutlinedButton({ purchase = item }, enabled = !busy && coins >= price) {
                        Text(if (coins >= price) "Buy" else "Need ${price-coins} more")
                    }
                }
            }
        }
    }
    purchase?.let { item ->
        AlertDialog(onDismissRequest = { purchase = null }, title = { Text("Buy " + item.field("name") + "?") },
            text = { Text("Spend ${item.shopPrice()} coins? You’ll have ${coins-item.shopPrice()} left.") },
            confirmButton = { Button({ purchase = null; request("buy", item.getString("key")) }) { Text("Confirm purchase") } },
            dismissButton = { TextButton({ purchase = null }) { Text("Cancel") } })
    }
}
