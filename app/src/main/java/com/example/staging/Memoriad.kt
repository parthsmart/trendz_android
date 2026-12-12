package com.example.staging

import org.json.JSONArray
import org.json.JSONObject

internal val weekdays = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

internal fun memoryChoices(rule: JSONObject): Map<String, String> = buildMap {
    if (rule.opt("allowed") == false) return@buildMap
    val all = rule.opt("all") == true
    val modules = rule.optJSONObject("modules")
    val list = rule.optJSONArray("modules") ?: JSONArray()
    fun enabled(name: String): Boolean {
        if (all) return true
        if (modules != null) return modules.optJSONObject(name)?.let { it.opt("allowed") != false } == true
        return (0 until list.length()).any { list.optString(it) == name }
    }
    if (enabled("calendar")) {
        val variants = if (modules != null) modules.optJSONObject("calendar")?.optJSONArray("variants")
            else rule.optJSONArray("calendar_variants")
        for (n in 25..125 step 25) {
            if (all || variants == null || variants.length() == 0 || (0 until variants.length()).any { variants.optInt(it) == n })
                put("calendar:$n", "Calendar · $n dates")
        }
    }
    if (enabled("additions")) put("additions", "Addition · 10 rows")
    if (enabled("multiplications")) for (n in 3..10) put("multiplications:$n", "Multiply · ${n}D × ${n}D")
    if (enabled("division")) for (n in 4..10) for (d in 2..minOf(5, n - 2))
        put("division:$n:$d", "Division · ${n}D ÷ ${d}D")
    if (enabled("square_roots")) for (n in 4..10) put("square_roots:$n", "Square roots · ${n}D")
}

internal fun memoryStart(key: String): JSONObject {
    val parts = key.split(':')
    val settings = JSONObject().put("concentration_seconds", 3)
    when (parts.first()) {
        "calendar" -> settings.put("dates", parts[1].toInt())
        "division" -> settings.put("dividend_digits", parts[1].toInt()).put("divisor_digits", parts[2].toInt())
        "multiplications", "square_roots" -> settings.put("digits", parts[1].toInt())
        "additions" -> Unit
        else -> error("Unknown Memoriad module")
    }
    return JSONObject().put("action", "start").put("module", parts.first()).put("settings", settings)
}

internal fun TrainingRun.prompt(): String {
    if (!config.memory) return items.getString(cursor)
    if (config.module == "square_roots") return "√" + items.getString(cursor)
    val q = items.getJSONArray(cursor)
    return when (config.module) {
        "calendar" -> {
            val month = listOf("Jan","Feb","Mar","Apr","May","Jun","Jul","Aug","Sep","Oct","Nov","Dec")[q.getInt(1) - 1]
            "${q.getInt(2)} $month ${q.getInt(0)}"
        }
        "additions" -> List(q.length()) { q.getString(it) }.joinToString("\n")
        "multiplications" -> "${q.getString(0)} × ${q.getString(1)}"
        else -> "${q.getString(0)} ÷ ${q.getString(1)}"
    }
}
