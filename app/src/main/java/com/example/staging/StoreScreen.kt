package com.example.staging

import android.util.Base64
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
private fun Portrait(look: String, size: Dp = 134.dp) {
    // Only bundled artwork runs here. Pass the student look as encoded data.
    AndroidView(modifier = Modifier.size(size), factory = { context ->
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

private val skinTones = listOf(0xFFFBE3D1, 0xFFF2C7A5, 0xFFE0A97E, 0xFFC68858, 0xFF9A6440, 0xFF6B4226).map { Color(it) }
private fun shelfName(key: String) = key.replace('_', ' ').replaceFirstChar { it.uppercase() }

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
    var fitting by remember { mutableStateOf<JSONObject?>(null) }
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
    GameTitleBar("Avatar shop", { model.playerPage(null) }, !busy, { request("load") })
    val data = state
    if (data == null) {
        if (busy) GameLoading("Opening the shop…") else GameEmpty("The shop didn’t open", note)
        return
    }
    val coins = data.getJSONObject("coins").getInt("balance")
    val categories = storeShelves(data)
    val items = data.getJSONArray("items").records().filter { it.field("slot") in categories }
    val style = data.getJSONObject("style")
    GamePanel(tone = Tone.Sea) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Portrait(look.toString())
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CoinArt(Modifier.size(28.dp))
                    Text("$coins", style = MaterialTheme.typography.headlineSmall)
                }
                GameButton({ request("save", look.toString()) }, Modifier.fillMaxWidth(), enabled = !busy, tone = Tone.Gold) { Text("Save look") }
                if (data.optBoolean("has_photo") && style.field("mode") == "avatar")
                    GameLink("Use photo", { request("photo") }, enabled = !busy)
            }
        }
        if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.titleSmall)
    }
    GameChoices(listOf(false to "Shop", true to "My things " + items.count { it.optBoolean("owned") }), inventory, tone = Tone.Brass) { inventory = it }
    GamePicker(categories.map { it to shelfName(it) }, slot, "Shelf") { slot = it }
    if (inventory && slot in shelves) {
        Text("Skin tone", style = MaterialTheme.typography.titleSmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            skinTones.forEachIndexed { i, tone ->
                val on = look.optInt("skin") == i
                Box(Modifier.size(48.dp).selectable(on, role = Role.RadioButton) { look = JSONObject(look.toString()).put("skin", i) }
                    .semantics { contentDescription = "Skin tone ${i + 1}" }
                    .background(tone, CircleShape).border(if (on) 5.dp else 2.dp, if (on) Play.Sea else Play.Paper, CircleShape))
            }
        }
    }
    if (slot == "accessory") Text(if (inventory) "Wear up to two. Tap again to remove." else "You can wear two at once.")
    val list = items.filter { it.field("slot") == slot && it.optBoolean("owned") == inventory }
    if (list.isEmpty()) GameEmpty(if (inventory) "Nothing here yet" else "You own this whole collection!")
    fun buyable(item: JSONObject) = item.field("unlock").isEmpty() && item.shopPrice() > 0 &&
        item.field("season").let { it.isBlank() || it == data.field("season_theme") }
    list.forEach { item ->
        val key = item.getString("key")
        val value = key.substringAfter('.')
        val price = item.shopPrice()
        val worn = if (slot == "accessory") look.optJSONArray("accessories")?.let { a ->
            (0 until a.length()).any { a.optString(it) == value }
        } == true else look.field(slot) == value
        GamePanel(tone = if (inventory && slot in shelves && worn) Tone.Gold else Tone.Paper, padding = PaddingValues(13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (slot in shelves) LookThumb(tryOn(look, key).toString())
                Column(Modifier.weight(1f)) {
                    Text(item.field("name"), style = MaterialTheme.typography.titleLarge)
                    if (!inventory) {
                        if (buyable(item)) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            CoinArt(Modifier.size(19.dp))
                            Text("$price" + when {
                                coins < price -> " · ${price - coins} more to go"
                                item.optBoolean("featured") -> " · Sale"
                                else -> ""
                            }, style = MaterialTheme.typography.titleSmall)
                        } else Text(if (item.field("unlock").isNotEmpty()) item.field("how").ifBlank { "Earn through practice" }
                            else if (price > 0) "Season exclusive" else "Not for sale")
                    }
                    if (slot in listOf("runner", "pet", "entrance", "victory", "sound_pack")) GameLink("Preview", { preview = item })
                }
                if (inventory && slot == "emote_pack") Text("Unlocked")
                else if (inventory && slot !in shelves) {
                    val active = style.optJSONObject("extras")?.field(slot).orEmpty().ifBlank { "none" } == value
                    GameButton({ request("equip", if (active) "$slot.none" else key) }, enabled = !busy && !(active && value == "none"),
                        tone = if (active) Tone.Sand else Tone.Leaf) {
                        Text(if (!active) "Equip" else if (value == "none") "Selected" else "Remove")
                    }
                } else if (inventory) GameButton({ look = tryOn(look, key) }, enabled = !busy, tone = if (worn) Tone.Sand else Tone.Leaf) {
                    Text(if (!worn) "Wear" else if (slot == "accessory") "Remove" else "Wearing")
                } else if (slot in shelves) GameButton({ fitting = item }, enabled = !busy, tone = Tone.Leaf) { Text("Try on") }
                else if (buyable(item)) GameButton({ fitting = item }, enabled = !busy && coins >= price, tone = Tone.Leaf) { Text("Buy") }
            }
        }
    }
    fitting?.let { item ->
        val price = item.shopPrice()
        val open = buyable(item)
        AlertDialog(onDismissRequest = { fitting = null }, title = { Text(item.field("name"), style = MaterialTheme.typography.headlineSmall) },
            text = {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (item.field("slot") in shelves) Portrait(tryOn(look, item.getString("key")).toString(), 190.dp)
                    Text(when {
                        !open -> item.field("how").ifBlank { "This one can’t be bought right now." }
                        coins >= price -> "Spend $price coins? You’ll have ${coins - price} left."
                        else -> "$price coins. You need ${price - coins} more."
                    }, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                }
            },
            confirmButton = { if (open && coins >= price) GameButton({ fitting = null; request("buy", item.getString("key")) }, enabled = !busy, tone = Tone.Gold) { Text("Buy for $price") } },
            dismissButton = { GameButton({ fitting = null }, tone = Tone.Sand) { Text("Close") } })
    }
}

/** The student's own look wearing this item, small, so the shelf shows what each thing is before Try on. */
@Composable
private fun LookThumb(look: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val picture by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, look) { value = AvatarArt.look(context, look) }
    Box(Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(Play.Sand), contentAlignment = Alignment.Center) {
        picture?.let { androidx.compose.foundation.Image(it, null, Modifier.fillMaxSize()) }
    }
}
