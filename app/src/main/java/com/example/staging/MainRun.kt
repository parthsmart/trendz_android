package com.example.staging

import android.os.SystemClock
import androidx.compose.runtime.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private fun JSONArray?.rows() = List(this?.length() ?: 0) { this!!.getJSONObject(it) }

internal class MainMenu(val data: JSONObject, rule: JSONObject) {
    private val paper = data.optJSONObject("paper")
    private val sections = paper?.optJSONArray("sections").rows()
    private val labels = data.optJSONArray("categories").rows().associate { it.getString("key") to it.optString("label") }
    private val allowed = rule.optJSONArray("categories") ?: JSONArray()
    val ready = data.optBoolean("assigned") && !data.optBoolean("blocked") && data.optBoolean("paper_available")
    val choices = sections.map { it.optString("category_key", it.optString("key")) }.distinct().filter { key ->
        ready && key.isNotBlank() && (rule.optBoolean("all") ||
            (0 until allowed.length()).any { allowed.optString(it).trim().equals(key, true) })
    }
    val full = choices.isNotEmpty() && choices.size == sections.size
    val canStartFull = full && data.optInt("unfinished_flat_count") < data.optInt("flat_cap_limit", 3)
    val attempts = data.optJSONArray("attempts").rows().filter {
        it.optString("status") in listOf("paused", "running") &&
            (if (it.optString("mode") == "flat") full else it.optString("category_key") in choices)
    }
    fun title(key: String) = labels[key]?.takeIf { it.isNotBlank() } ?: key.replace('_', ' ').replaceFirstChar { it.uppercase() }
    /** The practice set being built or solved; it goes when this menu does. */
    var custom by mutableStateOf<CustomSet?>(null)
    var pendingId by mutableStateOf<String?>(null)
    var requestId = UUID.randomUUID().toString()
    private var requested: String? = null
    fun create(key: String?): JSONObject {
        require(if (key == null) canStartFull else key in choices)
        val selected = key ?: "flat"
        if (requested != selected) requestId = UUID.randomUUID().toString()
        requested = selected
        return JSONObject().put("action", "create").put("request_id", requestId)
            .put("mode", if (key == null) "flat" else "category").put("category_key", key)
    }
}

internal class MainRun(initial: JSONObject) {
    var row by mutableStateOf(initial)
    val running get() = row.optString("status") == "running"
    val questions = initial.optJSONArray("questions").rows()
    val answers = mutableStateMapOf<String, String>()
    val dirty = mutableStateMapOf<String, String>()
    var index by mutableIntStateOf(0)
    var syncedAt by mutableLongStateOf(SystemClock.elapsedRealtime())
    var hidden by mutableStateOf(false)
    var sending by mutableStateOf(false)
    var failed by mutableStateOf<String?>(null)
    private var pending: JSONObject? = null

    init {
        val saved = initial.optJSONObject("answers") ?: JSONObject()
        for (q in questions) {
            val id = q.getString("id")
            if (!saved.isNull(id)) answers[id] = saved.getString(id)
        }
        index = questions.indexOfFirst { answers[it.getString("id")].isNullOrBlank() }.coerceAtLeast(0)
    }

    fun edit(id: String, value: String) {
        if (hidden || !running || value.length > 200) return
        answers[id] = value
        dirty[id] = value
    }

    fun request(action: String): JSONObject {
        pending?.let { return it }
        val body = JSONObject().put("action", action).put("attempt_id", row.getString("id"))
            .put("lease_id", row.getString("lease_id"))
        if (dirty.isNotEmpty()) {
            body.put("answers", JSONObject(dirty.toMap())).put("save_seq", row.optInt("save_seq", -1) + 1)
        }
        pending = body
        return body
    }

    fun receive(next: JSONObject, body: JSONObject) {
        require(next.getString("id") == row.getString("id"))
        val sent = body.optJSONObject("answers")
        sent?.keys()?.forEach { if (dirty[it] == sent.optString(it)) dirty.remove(it) }
        pending = null
        failed = null
        row = next
        syncedAt = SystemClock.elapsedRealtime()
    }
}
