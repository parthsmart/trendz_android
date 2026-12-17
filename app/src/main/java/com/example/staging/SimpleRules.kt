package com.example.staging

import org.json.JSONObject
import kotlin.random.Random

// The website's simplePractice.js, flashSimple.js and oralRounds.js, rule for rule.

internal data class SimpleActivity(val key: String, val label: String, val group: String, val digits: Int = 0, val rows: Int = 0, val from: Int = 0, val to: Int = 0)

internal val simpleGroups = listOf("sums" to "Simple sums", "tables" to "Tables", "advanced" to "Mixed", "division" to "Division")

internal val simpleActivities: List<SimpleActivity> = buildList {
    add(SimpleActivity("simple_1d4r", "Simple 1D 4R", "sums", digits = 1, rows = 4))
    add(SimpleActivity("simple_2d2r", "Simple 2D 2R", "sums", digits = 2, rows = 2))
    add(SimpleActivity("simple_3d2r", "Simple 3D 2R", "sums", digits = 3, rows = 2))
    (2..9).forEach { add(SimpleActivity("table_$it", "Table of $it", "tables", from = it, to = it)) }
    add(SimpleActivity("mix_2_5", "2–5 mix dodging", "advanced", from = 2, to = 5))
    add(SimpleActivity("mix_2_9", "2–9 mix dodging", "advanced", from = 2, to = 9))
    (2..9).forEach { add(SimpleActivity("div_table_$it", "Division by $it", "division", from = it, to = it)) }
    add(SimpleActivity("div_mix_2_5", "2–5 mix division", "division", from = 2, to = 5))
    add(SimpleActivity("div_mix_2_9", "2–9 mix division", "division", from = 2, to = 9))
}

/** A missing rule means everything is open, as on the website. */
internal fun allowedSimple(rule: JSONObject?): List<SimpleActivity> {
    if (rule == null) return simpleActivities
    if (rule.opt("allowed") == false) return emptyList()
    val list = rule.optJSONArray("activities") ?: return simpleActivities
    val keys = (0 until list.length()).map { list.optString(it).trim().lowercase() }.toSet()
    return simpleActivities.filter { it.key in keys }
}

internal data class SimpleQuestion(val text: String, val answer: Long, val numbers: List<Long> = emptyList(), val skill: String? = null)

private fun rodAdds(v: Int, d: Int) = v % 5 + d % 5 <= 4 && v / 5 + d / 5 <= 1
private fun rodTakes(v: Int, d: Int) = v % 5 >= d % 5 && v / 5 >= d / 5

/** A sum a beginner can do bead by bead, with no formula. */
internal fun directSum(width: Int, count: Int, random: Random = Random.Default): List<Long> {
    val rods = IntArray(width)
    val numbers = mutableListOf<Long>()
    var previous = -1L
    repeat(count) { i ->
        var sign = 1
        if (i > 0) {
            val canAdd = rods.all { it < 9 }
            val canTake = rods.all { it > 0 }
            sign = if (canAdd && canTake) (if (random.nextBoolean()) -1 else 1) else if (canTake) -1 else 1
        }
        var picked = IntArray(width)
        var value = 0L
        for (attempt in 0 until 10) {
            picked = IntArray(width) { c ->
                if (i == 0) 1 + random.nextInt(9)
                else (1..9).filter { d -> if (sign > 0) rodAdds(rods[c], d) else rodTakes(rods[c], d) }.random(random)
            }
            value = picked.fold(0L) { total, d -> total * 10 + d }
            if (value != previous) break
        }
        for (c in 0 until width) rods[c] += sign * picked[c]
        numbers += sign * value
        previous = value
    }
    return numbers
}

internal fun simpleQuestion(activity: SimpleActivity, previous: SimpleQuestion?, missing: Boolean, random: Random = Random.Default): SimpleQuestion {
    var made = SimpleQuestion("", 0)
    for (attempt in 0 until 10) {
        made = if (activity.group == "sums") {
            val numbers = directSum(activity.digits, activity.rows, random)
            SimpleQuestion(sumLine(numbers), numbers.sum(), numbers, sumKey(numbers))
        } else {
            val n = (activity.from + random.nextInt(activity.to - activity.from + 1)).toLong()
            val times = (1 + random.nextInt(10)).toLong()
            if (activity.group == "division") SimpleQuestion(if (missing) "$n × _ = ${n * times}" else "${n * times} ÷ $n", times, skill = divKey(n * times, n))
            else SimpleQuestion("$n × $times", n * times, skill = mulKey(n, times))
        }
        if (made.text != previous?.text) break
    }
    return made
}

internal fun clockText(seconds: Long) = "%d:%02d".format(java.util.Locale.US, seconds / 60, seconds % 60)

/* ------------------------------------------------------------ calling rounds */

internal data class CallingOp(val key: String, val label: String, val symbol: String, val spoken: String)

internal val callingOps = listOf(CallingOp("add", "Addition", "+", "plus"), CallingOp("sub", "Subtraction", "−", "minus"), CallingOp("mul", "Multiplication", "×", "times"))

internal data class CallingOptions(val operations: List<CallingOp>, val digits: List<Int>)

internal fun callingOptions(rule: JSONObject?): CallingOptions {
    if (rule?.opt("allowed") == false) return CallingOptions(emptyList(), emptyList())
    val ops = rule?.optJSONArray("operations")?.let { a -> (0 until a.length()).map { a.optString(it).trim().lowercase() }.toSet() }
    val sizes = rule?.optJSONArray("digits")?.let { a -> (0 until a.length()).map { a.optInt(it) }.toSet() }
    return CallingOptions(callingOps.filter { ops == null || it.key in ops }, (1..5).filter { sizes == null || it in sizes })
}

internal data class CallingQuestion(val op: CallingOp, val digitsA: Int, val digitsB: Int, val a: Long, val b: Long) {
    val answer: Long = when (op.key) { "add" -> a + b; "sub" -> a - b; else -> a * b }
    val intro: String = "$digitsA digit ${op.spoken} $digitsB digit"
}

private fun withDigits(n: Int, random: Random): Long {
    var low = 1L
    repeat(n - 1) { low *= 10 }
    return low + random.nextLong(low * 10 - low)
}

internal fun callingQuestion(op: CallingOp, digitsA: Int, digitsB: Int, previous: CallingQuestion?, random: Random = Random.Default): CallingQuestion {
    var a = 0L
    var b = 0L
    for (attempt in 0 until 10) {
        a = withDigits(digitsA, random)
        b = withDigits(digitsB, random)
        if (op.key == "sub" && a < b) a = b.also { b = a }
        if (previous == null || previous.a != a || previous.b != b) break
    }
    return CallingQuestion(op, digitsA, digitsB, a, b)
}
