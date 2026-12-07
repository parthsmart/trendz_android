package com.example.staging

import android.os.SystemClock
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

internal fun serverTime(value: String): Long {
    // PostgreSQL returns microseconds, while the Android 7 parser accepts milliseconds.
    val normalized = value.replace(Regex("""[.](\d+)""")) {
        "." + it.groupValues[1].take(3).padEnd(3, '0')
    }
    val pattern = if ('.' in normalized) "yyyy-MM-dd'T'HH:mm:ss.SSSXXX" else "yyyy-MM-dd'T'HH:mm:ssXXX"
    return requireNotNull(SimpleDateFormat(pattern, Locale.US).parse(normalized)).time
}

internal class LiveRace(private val service: DuelService, private val requests: Mutex, initialId: String? = null) {
    val style = service.raceStyle
    var lastCue = ""
    var id by mutableStateOf(initialId)
        private set
    var state by mutableStateOf<JSONObject?>(null)
        private set
    var input by mutableStateOf("")
    var notice by mutableStateOf("")
    var sending by mutableStateOf(false)
    var start by mutableLongStateOf(0L)
    var end by mutableLongStateOf(0L)
    var ghostIn by mutableIntStateOf(10)
    var asking by mutableStateOf(false)
        private set
    var rematchNotice by mutableStateOf("")
        private set
    val finished get() = state?.optString("status") in listOf("done", "expired")
    val index get() = state?.getJSONObject("me")?.getInt("attempted") ?: 0

    private fun joinRematch(next: String) {
        if (next.isBlank() || next == id) return
        input = ""
        state = null
        notice = ""
        rematchNotice = ""
        id = next
    }

    suspend fun rematch() {
        if (!finished || asking) return
        asking = true
        rematchNotice = ""
        try {
            requests.withLock {
                if (!finished) return
                val reply = withContext(Dispatchers.IO) { service.rematch(requireNotNull(id)) }
                if (!reply.isNull("duel_id")) joinRematch(reply.getString("duel_id"))
                else sync()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            rematchNotice = e.message ?: "Could not request a rematch. Try again."
        } finally {
            asking = false
        }
    }

    suspend fun watchRematch() {
        while (finished) {
            delay(3000)
            requests.withLock {
                if (!finished) return
                try {
                    sync()
                    val row = requireNotNull(state)
                    if (!row.isNull("rematch_id")) joinRematch(row.getString("rematch_id"))
                    notice = ""
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    notice = "Reconnecting to your opponent…"
                }
            }
        }
    }

    private suspend fun search() {
        val reply = withContext(Dispatchers.IO) { service.match("live_queue") }
        if (!reply.isNull("duel_id")) {
            id = reply.getString("duel_id")
            return
        }
        ghostIn = reply.optInt("ghost_after", 10) - reply.optInt("waited_seconds")
        if (ghostIn <= 0) {
            id = withContext(Dispatchers.IO) { service.match("live_ghost").getString("duel_id") }
        }
    }

    private suspend fun sync() {
        val before = SystemClock.elapsedRealtime()
        val data = withContext(Dispatchers.IO) { service.liveState(requireNotNull(id)) }
        val offset = before + (SystemClock.elapsedRealtime() - before) / 2 - serverTime(data.getString("server_now"))
        start = serverTime(data.getString("start_at")) + offset
        end = serverTime(data.getString("end_at")) + offset
        if (data.getJSONObject("me").getInt("attempted") != index) input = ""
        state = data
    }

    suspend fun run() {
        while (!finished) {
            try {
                requests.withLock {
                    if (id == null) search()
                    if (id != null) sync()
                }
                notice = ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice = e.message ?: "Could not connect to the race."
                if (id == null) return
                delay(2500)
                continue
            }
            val now = SystemClock.elapsedRealtime()
            delay(when {
                id == null -> 2500L
                now < start -> (start - now + 40).coerceAtMost(2000L)
                now >= end || state?.optJSONArray("questions") == null -> 500L
                else -> (end - now + 50).coerceAtMost(2000L)
            })
        }
    }

    suspend fun answer(question: Int, value: String) {
        if (sending || value.toLongOrNull() == null) return
        sending = true
        try {
            requests.withLock {
                if (question != index || finished || SystemClock.elapsedRealtime() >= end) return
                val reply = withContext(Dispatchers.IO) {
                    service.liveAnswer(requireNotNull(id), question, value)
                }
                if (reply.optBoolean("ok")) {
                    val current = requireNotNull(state)
                    val me = JSONObject(current.getJSONObject("me").toString())
                        .put("attempted", reply.getInt("my_attempted")).put("correct", reply.getInt("my_correct"))
                    state = JSONObject(current.toString()).put("me", me)
                    input = ""
                } else {
                    sync()
                    notice = "Answer declined. Check the current question."
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            notice = "Checking your answer with the server…"
        } finally {
            sending = false
        }
    }
}
