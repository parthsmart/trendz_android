package com.example.staging

import androidx.compose.runtime.*
import org.json.JSONArray
import org.json.JSONObject

internal data class TrainingOptions(val mode: PracticeMode, val choices: Map<String, String>)

internal fun trainingChoices(mode: PracticeMode, rule: JSONObject, rows: JSONArray): Map<String, String> {
    fun keys(field: String): List<String>? = rule.optJSONArray(field)?.let { a ->
        List(a.length()) { a.optString(it).trim().lowercase() }
    }
    if (rule.opt("allowed") == false) return emptyMap()
    if (mode == PracticeMode.Flash) {
        val allowed = keys("modes")
        return mapOf("add" to "Addition", "add_sub" to "Add & subtract", "simple" to "Simple")
            .filterKeys { allowed == null || it in allowed }
    }
    fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9]"), "")
    val allowed = keys("categories").orEmpty().map(::norm).filter(String::isNotEmpty)
    return buildMap {
        repeat(rows.length()) { i ->
            val row = rows.getJSONObject(i)
            val id = row.getString("id")
            val name = row.getString("name")
            if (rule.opt("all") == true || norm(id) in allowed || norm(name) in allowed) put(id, name)
        }
    }
}

internal data class TrainingConfig(val flash: Boolean, val key: String, val seconds: Int = 60,
    val digits: Int = 1, val count: Int = 10, val speed: Int = 1000) {
    fun payload(): JSONObject = if (flash) JSONObject().put("p_settings", JSONObject()
        .put("mode", key).put("digits", digits).put("count", count).put("speed_ms", speed))
    else JSONObject().put("action", "start").put("kind", "basics").put("category_id", key)
        .put("mode", "timed").put("seconds", seconds)
}

internal class TrainingRun(val config: TrainingConfig, val data: JSONObject, created: Long) {
    val items = data.getJSONArray(if (config.flash) "numbers" else "questions")
    val start = created + data.optInt("prep_seconds", 3) * 1000L
    val speed = data.optJSONObject("settings")?.optInt("speed_ms", config.speed) ?: config.speed
    val end = start + if (config.flash) items.length() * speed.toLong()
        else data.getInt("time_limit_seconds") * 1000L
    val answers = mutableStateListOf<String>()
    var input by mutableStateOf("")
        private set
    var used by mutableIntStateOf(0)
        private set
    var result by mutableStateOf<JSONObject?>(null)
    val frozen get() = used != 0
    fun accepts(now: Long) = !frozen && if (config.flash) now >= end
        else now in start until end && answers.size < items.length()
    fun edit(value: String, now: Long) {
        if (accepts(now) && value.removePrefix("-").length <= 10) input = value
    }
    fun next(now: Long) {
        if (!config.flash && accepts(now) && input.toLongOrNull() != null) {
            answers.add(input)
            input = ""
        }
    }
    fun freeze(now: Long): Boolean {
        if (frozen) return true
        if (config.flash) {
            if (!accepts(now) || input.toLongOrNull() == null) return false
        } else if (answers.isEmpty()) return false
        used = ((now.coerceAtMost(end) - start + 500) / 1000).toInt().coerceAtLeast(1)
        return true
    }
}
