package com.example.staging

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

// The website's shared/skills.js, so weak spots are picked, asked and moved between boxes the same way on both.

internal data class SkillStat(val key: String, val attempts: Int, val accuracy: Double, val medianMs: Long?)
internal data class SkillBox(val key: String, val box: Int, val dueOn: String, val reviews: Int = 0)
internal data class SkillQuestion(val key: String, val text: String, val answer: Long)
internal data class SkillAnswer(val key: String, val correct: Boolean, val ms: Long?)

internal const val DRILL_SECONDS = 180
internal const val GRADUATED_BOX = 4
private val LEITNER_DAYS = listOf(0, 1, 3, 7, 14)

private fun digits(n: Long) = Math.abs(n).toString().length

private fun carries(a: Long, b: Long): Boolean {
    var x = Math.abs(a)
    var y = Math.abs(b)
    while (x > 0 || y > 0) {
        if (x % 10 + y % 10 >= 10) return true
        x /= 10
        y /= 10
    }
    return false
}

private fun borrows(a: Long, b: Long): Boolean {
    var x = Math.abs(a)
    var y = Math.abs(b)
    while (y > 0) {
        if (x % 10 < y % 10) return true
        x /= 10
        y /= 10
    }
    return false
}

internal fun mulKey(a: Long, b: Long): String {
    val x = Math.abs(a)
    val y = Math.abs(b)
    if (x in 2..9 && y in 2..9) return "mul:1x1:${minOf(x, y)}x${maxOf(x, y)}"
    return "mul:${maxOf(digits(x), digits(y))}dx${minOf(digits(x), digits(y))}d"
}

internal fun divKey(a: Long, b: Long) = "div:${digits(a)}d/${digits(b)}d"

internal fun sumKey(numbers: List<Long>): String? {
    if (numbers.size < 2) return null
    val width = numbers.maxOf(::digits)
    if (numbers.size == 2) {
        val (a, b) = numbers
        return if (b >= 0) "add:${width}d:${if (carries(a, b)) "carry" else "simple"}"
        else "sub:${width}d:${if (borrows(a, -b)) "borrow" else "simple"}"
    }
    return "addsub:${minOf(width, 20)}d:${minOf(numbers.size, 50)}r"
}

internal fun skillLabel(key: String): String {
    fun match(pattern: String) = Regex(pattern).matchEntire(key)?.groupValues
    match("mul:1x1:(\\d)x(\\d)")?.let { return "${it[1]} × ${it[2]} family" }
    match("mul:(\\d+)dx(\\d+)d")?.let { return "${it[1]}-digit × ${it[2]}-digit" }
    match("div:(\\d+)d/(\\d+)d")?.let { return "${it[1]}-digit ÷ ${it[2]}-digit" }
    match("add:(\\d+)d:(carry|simple)")?.let { return "${it[1]}-digit addition" + if (it[2] == "carry") " with carry" else "" }
    match("sub:(\\d+)d:(borrow|simple)")?.let { return "${it[1]}-digit subtraction" + if (it[2] == "borrow") " with borrow" else "" }
    match("addsub:(\\d+)d:(\\d+)r")?.let { return "${it[1]}-digit sums, ${it[2]} rows" }
    match("(sqrt|cbrt):(\\d+)d")?.let { return "${if (it[1] == "sqrt") "Square" else "Cube"} root of ${it[2]}-digit" }
    match("flash:(\\d+)d:(\\d+)r")?.let { return "Flash ${it[1]}-digit, ${it[2]} numbers" }
    match("(memoriad|jmcwc):([a-z_]+)")?.let { return (if (it[1] == "jmcwc") "JMCWC " else "Memoriad ") + it[2].replace('_', ' ') }
    return key
}

private fun levelFactor(level: String?): Double {
    val l = level.orEmpty()
    return when {
        l.startsWith("KA-") -> 1.8
        l == "Level 1" || l == "Level 2" -> 1.4
        l == "Level 3" || l == "Level 4" -> 1.0
        l == "Level 5" || l == "Level 6" -> 0.85
        l == "Graduate" || l == "Master" || l == "Grandmaster" -> 0.7
        else -> 1.0
    }
}

private fun targetMs(key: String, level: String?): Long {
    fun part(pattern: String) = Regex(pattern).find(key)?.groupValues
    val base: Int = if (key.startsWith("mul:1x1:")) 2500
    else part("^mul:(\\d+)dx(\\d+)d$")?.let { maxOf(3000, 1500 * it[1].toInt() * it[2].toInt()) }
        ?: part("^div:(\\d+)d/(\\d+)d$")?.let { maxOf(3000, 1500 * maxOf(1, it[1].toInt() - it[2].toInt() + 1) * it[2].toInt()) }
        ?: part("^(add|sub):(\\d+)d:(\\w+)$")?.let { maxOf(2000, 1200 * it[2].toInt() + if (it[3] == "simple") 0 else 800) }
        ?: part("^addsub:(\\d+)d:(\\d+)r$")?.let { maxOf(2000, 700 * it[1].toInt() * it[2].toInt()) }
        ?: part("^sqrt:(\\d+)d$")?.let { maxOf(3000, 2000 * it[1].toInt()) }
        ?: part("^cbrt:(\\d+)d$")?.let { maxOf(3000, 1500 * it[1].toInt()) }
        ?: if (key.startsWith("flash:")) 4000 else 10000
    return (base * levelFactor(level)).roundToInt().toLong()
}

internal fun isMastered(stat: SkillStat?, level: String?): Boolean =
    stat != null && stat.attempts >= 5 && stat.accuracy >= 0.9 && stat.medianMs != null && stat.medianMs <= targetMs(stat.key, level)

private fun weakness(stat: SkillStat, level: String?): Double {
    val accuracy = ((1 - stat.accuracy) / 0.5).coerceIn(0.0, 1.0)
    val ratio = stat.medianMs?.let { it.toDouble() / targetMs(stat.key, level) } ?: 1.0
    return 0.6 * accuracy + 0.4 * (ratio - 1).coerceIn(0.0, 1.0)
}

private fun median(values: List<Long>): Long? {
    if (values.isEmpty()) return null
    val v = values.sorted()
    val mid = v.size / 2
    return if (v.size % 2 == 1) v[mid] else (v[mid - 1] + v[mid] + 1) / 2
}

internal data class SkillOutcome(val key: String, val correct: Int, val total: Int, val medianMs: Long?)

internal fun drillOutcomes(answers: List<SkillAnswer>): List<SkillOutcome> = answers.groupBy { it.key }.map { (key, list) ->
    SkillOutcome(key, list.count { it.correct }, list.size, median(list.filter { it.correct }.mapNotNull { it.ms }))
}

private fun addDays(day: String, days: Int): String {
    val format = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US)
    calendar.time = format.parse(day) ?: return day
    calendar.add(Calendar.DAY_OF_MONTH, days)
    return format.format(calendar.time)
}

/** Where a skill moves after a drill: up when accurate and quick, back to the start when mostly wrong. */
internal fun nextReview(before: SkillBox?, outcome: SkillOutcome, today: String, level: String?): SkillBox {
    val box = (before?.box ?: 0).coerceIn(0, GRADUATED_BOX)
    if (outcome.total <= 0) return SkillBox(outcome.key, box, before?.dueOn ?: today, before?.reviews ?: 0)
    val accuracy = outcome.correct.toDouble() / outcome.total
    val fast = outcome.medianMs != null && outcome.medianMs <= targetMs(outcome.key, level)
    val next = when {
        accuracy >= 0.9 && fast && outcome.total >= 3 -> minOf(GRADUATED_BOX, box + 1)
        accuracy < 0.7 -> 0
        else -> box
    }
    return SkillBox(outcome.key, next, addDays(today, maxOf(1, LEITNER_DAYS[next])), (before?.reviews ?: 0) + 1)
}

private fun drillable(key: String): Boolean {
    val shape = Regex("mul:1x1:\\dx\\d|mul:\\d+dx\\d+d|div:\\d+d/\\d+d|add:\\d+d:(carry|simple)|sub:\\d+d:(borrow|simple)|addsub:\\d+d:\\d+r|sqrt:\\d+d|cbrt:\\d+d")
    return shape.matches(key) && !Regex("\\d{2,}d").containsMatchIn(key.removePrefix("addsub:")) && !Regex("addsub:\\d+d:\\d{2,}r").containsMatchIn(key)
}

private fun starters(level: String?): List<String> {
    val l = level.orEmpty()
    return when {
        l.startsWith("KA-") -> listOf("add:1d:simple", "sub:1d:simple", "add:1d:carry", "addsub:1d:4r")
        l == "Level 1" || l == "Level 2" -> listOf("add:2d:carry", "sub:2d:borrow", "mul:1x1:7x8", "mul:1x1:6x7")
        l == "Level 3" || l == "Level 4" -> listOf("mul:2dx1d", "div:3d/1d", "mul:1x1:7x8", "addsub:2d:5r")
        else -> listOf("mul:3dx2d", "div:4d/2d", "sqrt:4d", "mul:2dx2d")
    }
}

/** Up to four skills: reviews that are due, then the weakest, then the level's starters. */
internal fun pickDrillSkills(stats: List<SkillStat>, boxes: List<SkillBox>, today: String, level: String?, size: Int = 4): List<String> {
    val out = mutableListOf<String>()
    fun push(key: String) { if (drillable(key) && key !in out && out.size < size) out += key }
    boxes.filter { it.dueOn.isNotEmpty() && it.dueOn <= today && it.box < GRADUATED_BOX }.sortedWith(compareBy({ it.dueOn }, { it.box })).forEach { push(it.key) }
    val graduated = boxes.filter { it.box >= GRADUATED_BOX }.map { it.key }.toSet()
    val waiting = boxes.filter { it.dueOn > today }.map { it.key }.toSet()
    stats.filter { it.attempts >= 3 && !isMastered(it, level) && it.key !in graduated && it.key !in waiting }
        .sortedByDescending { weakness(it, level) }.forEach { push(it.key) }
    val byKey = stats.associateBy { it.key }
    if (out.size < size) starters(level).filter { it !in graduated && it !in waiting && !isMastered(byKey[it], level) }.forEach(::push)
    return out
}

private fun Random.between(lo: Long, hi: Long) = nextLong(lo, hi + 1)
private fun Random.nDigit(n: Int): Long {
    if (n <= 1) return between(2, 9)
    var low = 1L
    repeat(n - 1) { low *= 10 }
    return between(low, low * 10 - 1)
}

internal fun sumLine(numbers: List<Long>) = numbers.mapIndexed { i, v -> if (i == 0) "$v" else "${if (v < 0) "−" else "+"} ${Math.abs(v)}" }.joinToString(" ")

internal fun generateForSkill(key: String, random: Random = Random.Default): SkillQuestion? {
    fun part(pattern: String) = Regex(pattern).matchEntire(key)?.groupValues
    repeat(60) {
        var made: Pair<SkillQuestion, String?>? = null
        val family = part("mul:1x1:(\\d)x(\\d)")
        val mul = part("mul:(\\d+)dx(\\d+)d")
        val div = part("div:(\\d+)d/(\\d+)d")
        val add = part("add:(\\d+)d:(carry|simple)")
        val sub = part("sub:(\\d+)d:(borrow|simple)")
        val long = part("addsub:(\\d+)d:(\\d+)r")
        val root = part("(sqrt|cbrt):(\\d+)d")
        when {
            family != null -> {
                var a = family[1].toLong()
                var b = family[2].toLong()
                if (random.nextBoolean()) a = b.also { b = a }
                made = SkillQuestion(key, "$a × $b", a * b) to mulKey(a, b)
            }
            mul != null -> {
                val a = random.nDigit(mul[1].toInt())
                val b = random.nDigit(mul[2].toInt())
                made = SkillQuestion(key, "$a × $b", a * b) to mulKey(a, b)
            }
            div != null -> {
                val b = random.nDigit(div[2].toInt())
                val low = 10.0.pow(div[1].toInt() - 1)
                val lo = ceil(low / b).toLong()
                val hi = floor((low * 10 - 1) / b).toLong()
                if (hi < maxOf(2, lo)) return null
                val quotient = random.between(maxOf(2, lo), hi)
                made = SkillQuestion(key, "${quotient * b} ÷ $b", quotient) to divKey(quotient * b, b)
            }
            add != null || sub != null -> {
                val n = (add ?: sub)!![1].toInt()
                var a = if (n == 1) random.between(1, 9) else random.nDigit(n)
                var b = if (n == 1) random.between(1, 9) else random.nDigit(n)
                if (add != null) made = SkillQuestion(key, "$a + $b", a + b) to sumKey(listOf(a, b))
                else {
                    if (b > a) a = b.also { b = a }
                    made = SkillQuestion(key, "$a − $b", a - b) to sumKey(listOf(a, -b))
                }
            }
            long != null -> {
                val n = long[1].toInt()
                val numbers = mutableListOf<Long>()
                var total = 0L
                repeat(long[2].toInt()) { i ->
                    var v = if (n == 1) random.between(1, 9) else random.nDigit(n)
                    if (i > 0 && total - v >= 0 && random.nextDouble() < 0.4) v = -v
                    numbers += v
                    total += v
                }
                made = SkillQuestion(key, sumLine(numbers), total) to sumKey(numbers)
            }
            root != null -> {
                val power = if (root[1] == "sqrt") 2 else 3
                val n = root[2].toInt()
                val lo = ceil(10.0.pow(n - 1).pow(1.0 / power) - 1e-9).toLong()
                val hi = floor((10.0.pow(n) - 1).pow(1.0 / power) + 1e-9).toLong()
                if (hi < maxOf(2, lo)) return null
                val r = random.between(maxOf(2, lo), hi)
                var v = 1L
                repeat(power) { v *= r }
                made = SkillQuestion(key, (if (power == 2) "√" else "∛") + v, r) to "${root[1]}:${digits(v)}d"
            }
            else -> return null
        }
        if (made?.second == key) return made?.first
    }
    return null
}

internal fun buildDrillQueue(skills: List<String>, count: Int, random: Random = Random.Default): List<SkillQuestion> {
    val out = mutableListOf<SkillQuestion>()
    var i = 0
    while (skills.isNotEmpty() && out.size < count && i < count * 4) {
        generateForSkill(skills[i % skills.size], random)?.let { out += it }
        i++
    }
    return out
}
