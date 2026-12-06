package com.example.staging

import org.json.JSONArray
import org.json.JSONObject

internal fun JSONObject.field(key: String) = if (isNull(key)) "" else optString(key).trim()
internal fun JSONArray.records() = List(length()) { getJSONObject(it) }

internal data class Assignment(val row: JSONObject, val homework: Boolean, val completion: JSONObject? = null) {
    val id = row.getString(if (homework) "id" else "task_id")
    val title = row.getString(if (homework) "title" else "task_title")
    val type = row.field(if (homework) "activity_type" else "task_section")
    val done = if (homework) completion?.field("status") == "completed" else row.optBoolean("done")
    val pending = homework && completion?.field("status") == "pending_review"
    val paper = homework && type in listOf("paper", "custom")
    val required = row.optInt("required_count", 1).coerceAtLeast(1)
    val count = if (homework) completion?.optInt("progress_count") ?: 0 else row.optInt("done_count")
    val mode = when (type) {
        "basics" -> PracticeMode.Basics
        "flash" -> PracticeMode.Flash
        "element", "elements" -> PracticeMode.Elements
        "memoriad" -> PracticeMode.Memory
        "round" -> PracticeMode.Main
        else -> null
    }

    fun config(extra: JSONObject = JSONObject()): TrainingConfig {
        val settings = row.optJSONObject("settings") ?: extra
        fun number(key: String, default: Int) = settings.optInt(if (homework) key else "flash_$key", default)
        val activity = row.field("task_activity_key")
        val key = when (mode) {
            PracticeMode.Basics -> row.field("task_category_id").ifBlank { row.field("category_id") }.ifBlank { settings.field("category_id") }
            PracticeMode.Elements -> activity.ifBlank { settings.field("drill") }
            PracticeMode.Flash -> settings.field(if (homework) "mode" else "flash_mode").ifBlank { "add" }
            PracticeMode.Memory -> when (val module = activity.ifBlank { settings.field("module") }) {
                "calendar" -> "calendar:${settings.optInt("dates", settings.optInt("date_count", 25))}"
                "additions" -> module
                "division" -> "division:${settings.optInt("dividend_digits", 10)}:${settings.optInt("divisor_digits", 5)}"
                "multiplications" -> "multiplications:${settings.optInt("digits", 8)}"
                "square_roots" -> "square_roots:${settings.optInt("digits", 10)}"
                else -> ""
            }
            else -> ""
        }
        require(key.isNotBlank()) { "This assignment needs a category. Ask your teacher to update it." }
        val seconds = row.optInt("duration_seconds", settings.optInt("duration_seconds", 60))
        return TrainingConfig(mode == PracticeMode.Flash, key, if (seconds in listOf(30,60,120,300)) seconds else 60,
            number("digits", 1), number("count", 10), number("speed_ms", 1000),
            mode == PracticeMode.Elements, mode == PracticeMode.Memory, this)
    }

    fun credit(session: String? = null, result: String? = null): JSONObject {
        require(homework && !done && !pending && (if (paper) session == null else !session.isNullOrBlank()))
        return JSONObject().put("p_assignment_id", id)
            .put("p_session_id", session ?: JSONObject.NULL)
            .put("p_result_id", if (type == "basics" && result != null) result else JSONObject.NULL)
            .put("p_activity_result_id", if (type != "basics" && result != null) result else JSONObject.NULL)
            .put("p_notes", if (paper) "Submitted by student for teacher review" else JSONObject.NULL)
    }
}

internal fun homeworkRows(rows: JSONArray, completions: JSONArray, student: String, level: String?): List<Assignment> {
    val byId = completions.records().filter { it.field("student_id") == student }.associateBy { it.getString("assignment_id") }
    return rows.records().mapNotNull { row ->
        val completion = byId[row.getString("id")]
        val eligible = when (row.field("target_type")) {
            "all" -> true
            "student" -> row.field("target_student_id") == student
            "level" -> !level.isNullOrBlank() && row.field("target_level") == level
            else -> false
        }
        if (eligible || completion != null) Assignment(row, true, completion) else null
    }
}
