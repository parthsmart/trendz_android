package com.example.staging

import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import okhttp3.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

internal fun JSONArray?.playerIds(): Set<String> =
    if (this == null) emptySet() else (0 until length()).map { getJSONObject(it).getString("id") }.toSet()

internal fun JSONArray?.ids(): List<String> =
    if (this == null) emptyList() else List(length()) { getString(it) }

/**
 * Students on the shared duel-lobby channel. Website pages and app versions from 1.2 mark themselves
 * with v = 2 and are already in [OnlinePlayers]; the others are on an older app.
 */
internal class LobbyMembers(private val me: String) {
    private val refs = mutableMapOf<String, MutableMap<String, Boolean>>()

    /** Returns the students who are here with an older app. */
    fun update(event: String, payload: JSONObject): Set<String> {
        if (event == "presence_state") refs.clear()
        fun applyMembers(group: JSONObject?, joining: Boolean) {
            if (group == null) return
            for (id in group.keys()) {
                if (id == me) continue
                val metas = group.getJSONObject(id).getJSONArray("metas")
                val devices = refs.getOrPut(id) { mutableMapOf() }
                repeat(metas.length()) {
                    val meta = metas.getJSONObject(it)
                    val ref = meta.getString("phx_ref")
                    if (joining) devices[ref] = meta.optInt("v") < 2 else devices.remove(ref)
                }
                if (devices.isEmpty()) refs.remove(id)
            }
        }
        applyMembers(if (event == "presence_state") payload else payload.optJSONObject("joins"), true)
        applyMembers(payload.optJSONObject("leaves"), false)
        return refs.filterValues { true in it.values }.keys.toSet()
    }
}

/**
 * The "Online now" list: it loads in pages from duel_online() and is kept fresh by the short
 * updates on the duel-online channel. Nobody is cut off: the rest is behind "Show more".
 */
internal class OnlinePlayers(private val me: String) {
    private val players = linkedMapOf<String, JSONObject>()
    /** Friends who are online but further down the list than the pages read so far. */
    private val pinned = mutableSetOf<String>()
    private var older = emptyMap<String, JSONObject>()
    private var total = 0
    private var open = true
    var more = false
        private set
    /** How many the next page skips. */
    val shown get() = players.keys.count { it !in pinned }

    /** Everyone to show, students on an older app last. */
    fun list(): List<JSONObject> = players.values + older.filterKeys { it !in players }.values
    fun count(): Int = maxOf(total + older.keys.count { it !in players }, list().size)
    fun ids(): Set<String> = players.keys + older.keys

    fun load(page: JSONObject, next: Boolean = false) {
        if (!next) { players.clear(); pinned.clear() }
        val rows = page.getJSONArray("players")
        repeat(rows.length()) { rows.getJSONObject(it).let { row -> row.getString("id").let { id -> players[id] = row; pinned -= id } } }
        total = page.getInt("count")
        more = page.getBoolean("more")
        open = page.optBoolean("open", true)
    }

    /** Students to look up after an update, or null when the whole list must be read again. */
    fun update(message: JSONObject): Set<String>? {
        if (message.optBoolean("again")) return null
        message.optJSONArray("off").ids().forEach(players::remove)
        val fresh = message.optJSONArray("on").ids().filter { it != me && it !in players }.toSet()
        if (!open) return if (fresh.isEmpty()) emptySet() else null
        message.optJSONArray("busy").ids().forEach { players[it]?.put("busy", true) }
        message.optJSONArray("free").ids().forEach { players[it]?.put("busy", false) }
        total = maxOf(0, message.optInt("count") - 1)
        // While the whole list is on screen, arrivals join it; a longer one has "Show more".
        if (!more && players.size + fresh.size <= 200) return fresh
        if (fresh.isNotEmpty()) more = true
        return emptySet()
    }

    fun add(rows: List<JSONObject>) = rows.forEach {
        val id = it.getString("id")
        if (id !in players) { players[id] = it; if (more) pinned += id }
    }

    /** What the server says about the students on screen: gone without a word, or in a round. */
    fun check(asked: Collection<String>, status: JSONObject) {
        val here = status.optJSONArray("online_ids").ids().toSet()
        val busy = status.optJSONArray("busy_ids").ids().toSet()
        asked.filter { it !in here }.forEach(players::remove)
        asked.forEach { players[it]?.put("busy", it in busy) }
    }

    fun missingOlder(ids: Set<String>): Set<String> = ids - older.keys - me

    fun older(ids: Set<String>, rows: List<JSONObject>) {
        older = (older + rows.associateBy { it.getString("id") }).filterKeys { it in ids }
    }
}

internal sealed interface LobbyEvent {
    /** duel-online is connected: read the list now, nothing falls in between. */
    data object Ready : LobbyEvent
    data class Online(val message: JSONObject) : LobbyEvent
    /** A challenge arrived, was answered or was taken back. */
    data object Challenge : LobbyEvent
    data class OlderApps(val ids: Set<String>) : LobbyEvent
}

/** Turns a frame from the lobby socket into an event, or null when it is none of ours. */
internal class LobbyFrames(me: String) {
    private val members = LobbyMembers(me)
    private val mine = "realtime:duel-user:$me"

    fun read(frame: JSONObject): LobbyEvent? {
        val topic = frame.getString("topic")
        val event = frame.getString("event")
        val body = frame.optJSONObject("payload") ?: JSONObject()
        return when {
            topic == OLDER_TOPIC && (event == "presence_state" || event == "presence_diff") ->
                LobbyEvent.OlderApps(members.update(event, body))
            event != "broadcast" -> null
            topic == ONLINE_TOPIC && body.optString("event") == "online" ->
                LobbyEvent.Online(body.optJSONObject("payload") ?: JSONObject())
            topic == mine -> LobbyEvent.Challenge
            else -> null
        }
    }
}

internal const val ONLINE_TOPIC = "realtime:duel-online"
internal const val OLDER_TOPIC = "realtime:duel-lobby"

private val client = OkHttpClient.Builder().followRedirects(false).build()

/** One socket for everything the duel screens listen to. [olderApps] also joins the shared channel of app 1.1 and before. */
internal fun lobbyEvents(project: String, key: String, token: String, me: String, olderApps: Boolean) = callbackFlow {
    val frames = LobbyFrames(me)
    val sequence = AtomicInteger()
    val joins = java.util.concurrent.ConcurrentHashMap<String, String>()
    val url = project.replaceFirst("https://", "wss://") + "/realtime/v1/websocket?apikey=$key&vsn=1.0.0"
    fun send(socket: WebSocket, event: String, payload: JSONObject, topic: String) {
        val ref = sequence.incrementAndGet().toString()
        if (event == "phx_join") joins[ref] = topic
        socket.send(JSONObject().put("topic", topic).put("event", event).put("ref", ref).put("payload", payload).toString())
    }
    fun join(socket: WebSocket, topic: String, presence: Boolean = false) {
        val config = JSONObject().put("private", true)
            .put("presence", JSONObject().put("key", if (presence) me else "").put("enabled", presence))
            .put("broadcast", JSONObject().put("self", false).put("ack", false))
            .put("postgres_changes", JSONArray())
        send(socket, "phx_join", JSONObject().put("config", config).put("access_token", token), topic)
    }

    val socket = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            join(webSocket, ONLINE_TOPIC)
            join(webSocket, "realtime:duel-user:$me")
            if (olderApps) join(webSocket, OLDER_TOPIC, presence = true)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            try {
                val frame = JSONObject(text)
                val event = frame.getString("event")
                val joined = if (event == "phx_reply") joins.remove(frame.optString("ref")) else null
                when {
                    event == "phx_error" || event == "phx_close" -> close(IOException("Lobby disconnected"))
                    event == "phx_reply" && frame.getJSONObject("payload").optString("status") == "error" ->
                        close(IOException("Lobby unavailable"))
                    joined == ONLINE_TOPIC -> trySend(LobbyEvent.Ready)
                    joined == OLDER_TOPIC -> {
                        val info = JSONObject().put("id", me).put("at", System.currentTimeMillis()).put("where", "duels").put("v", 2)
                        send(webSocket, "presence", JSONObject().put("type", "presence")
                            .put("event", "track").put("payload", info), OLDER_TOPIC)
                    }
                    else -> frames.read(frame)?.let { trySend(it) }
                }
            } catch (_: org.json.JSONException) {
                close(IOException("Unexpected lobby response"))
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            close(IOException("Lobby disconnected"))
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            close()
        }
    })
    val heartbeat = launch {
        while (true) {
            delay(25000)
            send(socket, "heartbeat", JSONObject(), "phoenix")
        }
    }
    awaitClose {
        heartbeat.cancel()
        socket.close(1000, "Leaving lobby")
    }
}.buffer(kotlinx.coroutines.channels.Channel.UNLIMITED)
