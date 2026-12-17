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
    if (mode == PracticeMode.Memory) return memoryChoices(rule)
    if (mode == PracticeMode.Flash) {
        val allowed = keys("modes")
        return mapOf("add" to "Addition", "add_sub" to "Add & subtract", "simple" to "Simple")
            .filterKeys { allowed == null || it in allowed }
    }
    fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9]"), "")
    if (mode == PracticeMode.Elements) {
        val drills = keys("drills").orEmpty().map(::norm)
        return elementCatalogue.filterKeys { rule.opt("all") == true || norm(it) in drills }
            .mapValues { it.value.title }
    }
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
    val digits: Int = 1, val count: Int = 10, val speed: Int = 1000, val elements: Boolean = false,
    val memory: Boolean = false, val assignment: Assignment? = null, val challenge: Boolean = false) {
    val worksheet get() = elements || memory
    val module get() = if (memory) key.substringBefore(':') else ""
    fun payload(): JSONObject = basePayload().also { body ->
        assignment?.let {
            val target = if (flash) body.getJSONObject("p_settings") else body
            target.put(if (it.homework) "homework_id" else "todo_task_id", it.id)
        }
    }
    private fun basePayload(): JSONObject = if (flash) JSONObject().put("p_settings", JSONObject()
        .put("mode", key).put("digits", digits).put("count", count).put("speed_ms", speed))
    else if (memory) memoryStart(key)
    else if (elements) JSONObject().put("action", "start").put("drill", key)
    else JSONObject().put("action", "start").put("kind", "basics").put("category_id", key)
        .put("mode", "timed").put("seconds", seconds).apply { if (challenge) put("challenge", true) }
}

internal class TrainingRun(val config: TrainingConfig, val data: JSONObject, created: Long) {
    val items = data.getJSONArray(if (config.flash) "numbers" else "questions")
    val start = created + data.optInt("prep_seconds", 3) * 1000L
    val speed = data.optJSONObject("settings")?.optInt("speed_ms", config.speed) ?: config.speed
    val end = start + if (config.flash) items.length() * speed.toLong()
        else data.getInt("time_limit_seconds") * 1000L
    val answers = mutableStateListOf<String>()
    var cursor by mutableIntStateOf(0)
        private set
    init {
        if (config.worksheet) repeat(items.length()) { answers.add("") }
    }
    val rootSlots get() = (config.key.substringAfter(':').toInt() + 1) / 2 + 5
    var timedOut = false
        private set
    fun worksheetPayload() = JSONArray().also { array ->
        answers.forEach { value ->
            array.put(when {
                value.isBlank() -> JSONObject.NULL
                config.module == "calendar" -> value.toInt()
                config.module == "square_roots" -> value.padEnd(rootSlots, '_')
                else -> value.trim()
            })
        }
    }
    fun move(delta: Int, now: Long) {
        if (config.worksheet && accepts(now)) cursor = (cursor + delta).coerceIn(0, items.length() - 1)
    }
    fun write(value: String, now: Long) {
        if (config.worksheet && accepts(now) && value.length <= (if (config.module == "square_roots") rootSlots else 30)) answers[cursor] = value
    }
    var input by mutableStateOf("")
        private set
    var used by mutableIntStateOf(0)
        private set
    var credited by mutableStateOf(false)
    var result by mutableStateOf<JSONObject?>(null)
    val frozen get() = used != 0
    fun accepts(now: Long) = !frozen && if (config.flash) now >= end
        else now in start until end && (config.worksheet || answers.size < items.length())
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
        } else if (answers.none { it.isNotBlank() } && !(data.optBoolean("weekly") && now >= end)) return false
        timedOut = now >= end
        used = ((now.coerceAtMost(end) - start + 500) / 1000).toInt().coerceAtLeast(1)
        return true
    }
}
