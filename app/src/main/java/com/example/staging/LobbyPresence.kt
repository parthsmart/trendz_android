package com.example.staging

import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import okhttp3.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

internal fun JSONArray?.playerIds(): Set<String> =
    if (this == null) emptySet() else (0 until length()).map { getJSONObject(it).getString("id") }.toSet()

internal class LobbyMembers(private val me: String) {
    private val refs = mutableMapOf<String, MutableSet<String>>()

    fun update(event: String, payload: JSONObject): Set<String> {
        if (event == "presence_state") refs.clear()
        fun applyMembers(group: JSONObject?, joining: Boolean) {
            if (group == null) return
            for (id in group.keys()) {
                if (id == me) continue
                val metas = group.getJSONObject(id).getJSONArray("metas")
                val devices = refs.getOrPut(id) { mutableSetOf() }
                repeat(metas.length()) {
                    val ref = metas.getJSONObject(it).getString("phx_ref")
                    if (joining) devices.add(ref) else devices.remove(ref)
                }
                if (devices.isEmpty()) refs.remove(id)
            }
        }
        applyMembers(if (event == "presence_state") payload else payload.optJSONObject("joins"), true)
        applyMembers(payload.optJSONObject("leaves"), false)
        return refs.keys.toSet()
    }
}

private val client = OkHttpClient.Builder().followRedirects(false).build()

internal fun lobbyPresence(project: String, key: String, token: String, me: String) = callbackFlow {
    val members = LobbyMembers(me)
    val topic = "realtime:duel-lobby"
    val sequence = AtomicInteger()
    val url = project.replaceFirst("https://", "wss://") + "/realtime/v1/websocket?apikey=$key&vsn=1.0.0"
    fun send(socket: WebSocket, event: String, payload: JSONObject, channel: String = topic) {
        socket.send(JSONObject().put("topic", channel).put("event", event)
            .put("ref", sequence.incrementAndGet().toString()).put("payload", payload).toString())
    }

    val socket = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            val config = JSONObject().put("private", true)
                .put("presence", JSONObject().put("key", me).put("enabled", true))
                .put("broadcast", JSONObject().put("self", false).put("ack", false))
                .put("postgres_changes", JSONArray())
            send(webSocket, "phx_join", JSONObject().put("config", config).put("access_token", token))
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            try {
                val frame = JSONObject(text)
                val event = frame.getString("event")
                val body = frame.getJSONObject("payload")
                when (event) {
                    "phx_reply" -> if (body.optString("status") == "error") {
                        close(IOException("Lobby unavailable"))
                    } else if (frame.optString("ref") == "1") {
                        val info = JSONObject().put("id", me).put("at", System.currentTimeMillis()).put("where", "duels")
                        send(webSocket, "presence", JSONObject().put("type", "presence")
                            .put("event", "track").put("payload", info))
                    }
                    "presence_state", "presence_diff" -> trySend(members.update(event, body))
                    "phx_error", "phx_close" -> close(IOException("Lobby disconnected"))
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
}
