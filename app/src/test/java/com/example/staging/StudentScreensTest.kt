package com.example.staging

import androidx.compose.ui.test.performSemanticsAction
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.ui.theme.TrendzTrackerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLStreamHandler
import java.time.Duration
import java.time.Instant

private const val ME = "11111111-1111-1111-1111-111111111111"

/** Answers the app's own requests inside the test. Nothing here ever reaches a network. */
private object FakeTrendz {
    val replies = mutableMapOf<String, (JSONObject) -> String>()
    val calls = mutableListOf<Pair<String, JSONObject>>()
    private var installed = false

    fun install() {
        if (installed) return
        installed = true
        URL.setURLStreamHandlerFactory { protocol ->
            if (protocol != "http" && protocol != "https") null
            else object : URLStreamHandler() { override fun openConnection(u: URL) = Reply(u) }
        }
    }

    private class Reply(url: URL) : HttpURLConnection(url) {
        private val sent = ByteArrayOutputStream()
        private val body: String? by lazy {
            val text = sent.toString("UTF-8")
            val json = if (text.startsWith("{")) JSONObject(text) else JSONObject()
            val name = if ("/storage/" in url.path) "photos" else url.path.substringAfterLast('/')
            val key = if (json.has("action")) "$name:${json.getString("action")}" else name
            synchronized(calls) { calls += key to json }
            replies[key]?.invoke(json)
        }
        override fun connect() {}
        override fun disconnect() {}
        override fun usingProxy() = false
        override fun getOutputStream() = sent
        override fun getResponseCode() = if (body == null) 404 else 200
        override fun getErrorStream() = ByteArrayInputStream("""{"message":"Not in this test: ${url.path}"}""".toByteArray())
        override fun getInputStream() = ByteArrayInputStream((body ?: throw IOException("404")).toByteArray())
    }
}

/** Opens every student screen with sample data. Set TRENDZ_SHOTS to a folder to save pictures of them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class StudentScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var model: StagingModel

    private fun on(key: String, reply: String) { FakeTrendz.replies[key] = { reply } }

    @Before fun fakeServer() {
        FakeTrendz.install()
        FakeTrendz.replies.clear()
        FakeTrendz.calls.clear()
        on("config", JSONObject().put("supabaseUrl", Backend.project).put("supabaseAnonKey", "test").toString())
        on("login_email_for", "\"kid@trendz.local\"")
        on("token", """{"access_token":"a","refresh_token":"r","user":{"id":"$ME"}}""")
        on("my_duels", """[{"id":"d1","other_name":"Aarav Shah","role":"opponent","status":"open","category_name":"Add and subtract","seconds":60,"other_done":true},
            {"id":"d2","other_name":"Meera Iyer","role":"challenger","status":"done","result":"won","my_done":true,"other_done":true,"my_correct":14,"my_total":15,"my_time":58,"other_correct":11,"other_total":15,"other_time":60,"category_name":"Multiplication","seconds":60}]""")
        on("avatar_store_state", SHOP)
        on("social_home", """{"ok":true,"level":"Level 1","enabled":{"friends":true},"friends":[{"id":"p1","name":"Aarav Shah","level":"Level 1"},{"id":"p2","name":"Meera Iyer","level":"Level 1"}],
            "requests":[{"id":"p3","name":"Kabir Rao","direction":"in","status":"pending_student"}],"classmates":[{"id":"p4","name":"Zoya Khan","level":"Level 1"}],"blocked":[]}""")
        on("my_store_extras", """{"enabled":true,"extras":{"pet":"fox","runner":"rocket"}}""")
        on("streak_for", """{"current_streak":5,"best_streak":12,"active_today":true,"shields":1}""")
        on("my_xp_summary", """{"level":7,"level_name":"Bead Runner","lifetime_xp":1840,"total_xp":1840,"week_xp":240,"season_xp":620,"today_xp":40,"level_floor":1500,"next_floor":2100,"tier":{"name":"Silver","icon":"🥈","floor":500,"next_floor":1000,"next_name":"Gold"}}""")
        on("arena_summary", """{"league":{"rank":4,"size":22,"tier":2,"name":"Silver","icon":"🥈","xp":240}}""")
        on("todo_for", """[{"task_id":"t1","task_title":"Add and subtract round","task_section":"basics","task_category_id":"c1","done":true,"required_count":1,"done_count":1},
            {"task_id":"t2","task_title":"Flash numbers","task_section":"flash","done":false,"required_count":2,"done_count":1},
            {"task_id":"t3","task_title":"Square roots","task_section":"memoriad","task_activity_key":"square_roots","done":false}]""")
        on("feature_allowed", "true")
        on("my_rush_bests", """[{"seconds":60,"variant":"classic","mix":"add_sub","best":23}]""")
        on("homework_assignments", """[{"id":"h1","title":"Workbook page 14","target_type":"all","activity_type":"paper","due_date":"2026-12-15","required_count":1,"instructions":"Show your working."}]""")
        on("homework_completions", "[]")
        on("my_live_duels", """{"enabled":true,"active":null,"sent":[],"invites":[],"rating":{"rating":1120,"won":9,"played":14}}""")
        on("get_student_effective_access", """{"ok":true,"main_round_eligible":true,"settings":{"basics":{"allowed":true,"all":true},"flash":{"allowed":true},
            "elements":{"allowed":true,"all":true},"memoriad":{"allowed":true,"all":true},"main_round":{"allowed":true,"eligible":true,"all":true}}}""")
        on("categories", """[{"id":"c1","name":"Add and subtract"},{"id":"c2","name":"Multiplication"}]""")
        val sums = List(40) { JSONObject().put("text", "${it + 12} + ${it * 3 + 7}") }
        on("drill:start", JSONObject().put("session_id", "s1").put("title", "Add and subtract").put("time_limit_seconds", 60).put("questions", JSONArray(
            listOf(JSONObject().put("rows", JSONArray(listOf(48, -17, 92, 35)))) + sums)).toString())
        on("drill:submit", """{"correct":1,"attempted":1,"total":1,"saved":true}""")
        on("flash_start", """{"session_id":"s2","numbers":[7,4,9,3,8],"settings":{"speed_ms":1000}}""")
        on("flash_submit", """{"correct":true,"expected":31,"saved":true}""")
    }

    private fun settle(millis: Long = 0) {
        repeat(12) {
            Thread.sleep(8)
            shadowOf(Looper.getMainLooper()).idle()
            rule.mainClock.advanceTimeBy(64)
        }
        var left = millis
        while (left > 0) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            rule.mainClock.advanceTimeBy(100)
            left -= 100
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> put(field: String, value: T) {
        val state = StagingModel::class.java.getDeclaredField("$field\$delegate").apply { isAccessible = true }.get(model)
        (state as androidx.compose.runtime.MutableState<T>).value = value
    }

    /** Signs in the way the app does, except for the Android keystore, which does not exist here. */
    private fun open(tall: Int? = null, signedIn: Boolean = true) {
        if (tall != null) {
            RuntimeEnvironment.setQualifiers("w411dp-h${tall}dp-xhdpi")
            rule.activityRule.scenario.recreate()
        }
        rule.mainClock.autoAdvance = false
        model = StagingModel(ApplicationProvider.getApplicationContext<Application>())
        settleLooper()
        if (signedIn) {
            val service = DuelService {}
            val worker = Thread { service.login("kid", "test") }.apply { start() }
            worker.join()
            StagingModel::class.java.getDeclaredField("service").apply { isAccessible = true }.set(model, service)
            put("signedIn", true)
            model.home()
        }
        rule.activity.setContentForTest(model)
        settle()
        if (signedIn) {
            CoroutineScope(Dispatchers.Main).launch { model.refreshDashboard(force = true) }
            settle()
            put("coins", 240)
            put("lobby", JSONObject(FakeTrendz.replies.getValue("my_live_duels")(JSONObject())))
            put("online", listOf(JSONObject("""{"id":"p1","display_name":"Aarav Shah","friend":true}""")))
            settle()
        }
    }

    private fun settleLooper() = repeat(5) { Thread.sleep(5); shadowOf(Looper.getMainLooper()).idle() }

    private fun ComponentActivity.setContentForTest(model: StagingModel) = rule.runOnUiThread {
        // Not StagingDuels: its root also joins the live lobby over a web socket, which must not happen in a test.
        setContent { TrendzTrackerTheme { GameTheme { GameShell(model) } } }
    }

    private fun shot(name: String) {
        assertEquals("", model.error)
        val folder = System.getenv("TRENDZ_SHOTS") ?: return
        val dialog = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }
        val base: View = rule.activity.window.decorView
        val picture = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        base.draw(canvas)
        dialog?.window?.decorView?.let {
            canvas.drawColor(0x66000000)
            canvas.translate((base.width - it.width) / 2f, (base.height - it.height) / 2f)
            it.draw(canvas)
        }
        File(folder).mkdirs()
        File(folder, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tap(text: String) {
        rule.onAllNodes(hasClickAction() and (hasText(text) or hasAnyDescendant(hasText(text)) or hasContentDescription(text))).onLast().performClick()
        settle()
    }
    /** Clicks through semantics, without moving or touching the screen. */
    private fun press(text: String) {
        rule.onAllNodes(hasClickAction() and (hasText(text) or hasAnyDescendant(hasText(text)))).onLast()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        settle()
    }
    private fun open3dots(name: String) {
        rule.onNodeWithContentDescription("More about $name").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        settle()
    }
    private fun sees(text: String) = assertTrue("\"$text\" is not on screen", rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty())

    private fun sent(key: String) = synchronized(FakeTrendz.calls) { FakeTrendz.calls.filter { it.first == key }.map { it.second } }
    private fun tagged(tag: String) = rule.onNodeWithTag(tag, true).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("")
    private fun type(answer: Long) = "$answer".forEach { press("$it") }
    private fun solve(question: String): Long {
        Regex("(\\d+) ([×÷]) (\\d+)").matchEntire(question)?.destructured?.let { (a, op, b) -> return if (op == "×") a.toLong() * b.toLong() else a.toLong() / b.toLong() }
        return Regex("[+−]?\\s*\\d+").findAll(question).sumOf { it.value.filterNot(Char::isWhitespace).replace('−', '-').toLong() }
    }

    @Test fun simplePracticeSavesARound() {
        on("simple_practice_results", """[{"id":"r1","activity_key":"table_7","source":"offline","correct":9,"total":10,"time_seconds":75,"practiced_on":"2026-12-13"}]""")
        on("simple_practice_log", "{}")
        on("skill_log", "1")
        open(2300)
        model.openArena(); settle()
        press("Simple")
        sees("My results"); shot("70-simple-setup")
        press("Start")
        type(solve(tagged("simple_question")))
        shot("71-simple-question")
        press("GO")
        press("Skip")
        press("Finish now")
        sees("1 / 2 correct"); sees("Saved to your results."); shot("72-simple-done")
        val saved = sent("simple_practice_log").single()
        assertEquals("online", saved.getString("p_source"))
        assertEquals(1, saved.getInt("p_correct"))
        assertEquals(2, saved.getInt("p_total"))
        assertEquals(2, sent("skill_log").single().getJSONArray("p_items").length())
    }

    @Test fun callingRoundMarksTheAnswer() {
        open(2300)
        model.openArena(); settle()
        press("Calling Rounds")
        sees("Pause between numbers"); shot("73-calling-setup")
        press("Start calling")
        press("Type my answer")
        press("1"); press("GO")
        sees("0 / 1 correct"); sees("Not this time"); shot("74-calling-marked")
        press("Next question")
        press("Type my answer")
        sees("Say it again")
    }

    @Test fun weakSpotDrillMovesBoxes() {
        on("skill_stats", """{"level":"Level 1","today":"2026-12-14","skills":[{"skill_key":"mul:1x1:7x8","attempts":6,"accuracy":0.5,"median_ms":5000}],"srs":[],"trend":[]}""")
        on("skill_log", "1")
        on("skill_drill_finish", """{"boxes":1,"xp":15}""")
        open(2300)
        model.playerPage(PlayerTab.WeakSpots); settle()
        sees("7 × 8 family"); shot("75-weak-spots")
        press("Start the drill")
        type(solve(tagged("drill_question")))
        press("GO")
        press("Finish now")
        sees("1 / 1 correct"); sees("+15 XP"); shot("76-weak-spots-done")
        val finish = sent("skill_drill_finish").single()
        assertEquals(1, finish.getInt("p_correct"))
        assertEquals("mul:1x1:7x8", finish.getJSONArray("p_boxes").getJSONObject(0).getString("k"))
    }

    @Test fun dailyChallengePlaysInTheApp() {
        on("drill:challenge_info", """{"available":true,"day":"2026-12-14","seconds":60,"category":{"id":"c1","name":"Add and subtract"},"attempt":null}""")
        on("daily_challenge_board", "[]")
        open(2300)
        press("Play today’s challenge")
        val start = sent("drill:start").single()
        assertTrue(start.getBoolean("challenge"))
        assertEquals("c1", start.getString("category_id"))
        settle(3500)
        sees("48"); shot("77-challenge-question")
        "158".forEach { tap("$it") }
        tap("GO")
        settle(61_000)
        sees("Round saved."); shot("78-challenge-result")
        assertTrue(rule.onAllNodesWithText("Play again").fetchSemanticsNodes().isEmpty())
        on("drill:challenge_info", """{"available":true,"day":"2026-12-14","seconds":60,"category":{"id":"c1","name":"Add and subtract"},"attempt":{"started_at":"2026-12-14T10:00:00Z","submitted_at":"2026-12-14T10:01:00Z","correct":1,"total":1}}""")
        press("Back to Home")
        assertNull(model.trainingRun)
        assertNull(model.arena)
        sees("you scored 1/1")
        assertTrue(rule.onAllNodesWithText("Play today’s challenge").fetchSemanticsNodes().isEmpty())
    }

    private fun at(millis: Long) = java.time.Instant.ofEpochMilli(1_800_000_000_000 + millis).toString().replace("Z", "+00:00")

    private fun openEvents() {
        open(2300)
        model.openArena(); settle()
        press("Battle royale and tournaments")
    }

    @Test fun ghostRaceStartsFromLiveEvents() {
        on("drill:ghost_options", """{"best":{"correct":14,"attempted":16},"topper":{"name":"Meera Iyer","correct":21,"attempted":22}}""")
        on("drill:live_ghost", """{"duel_id":"g1"}""")
        openEvents()
        sees("Beat my best"); sees("Meera Iyer"); shot("79-ghost-races")
        press("Race the topper")
        assertEquals("topper", sent("drill:live_ghost").single().getString("target"))
        assertEquals("g1", model.live?.id)
        assertNull(model.arena)
        rule.runOnUiThread { model.exitRace() }
        settle()
        assertEquals(PlayerTab.Events, model.playerTab)
    }

    @Test fun tournamentSignUpAndCheckIn() {
        val card = """"name":"Saturday Speed Cup","level":"Level 1","max_players":16,"signup_opens_at":"2020-01-01T00:00:00+00:00",
            "signup_closes_at":"2099-01-01T00:00:00+00:00","start_at":"2099-01-01T01:00:00+00:00""""
        on("my_tournaments", """{"titles":0,"tournaments":[{"id":"t1",$card,"status":"signup","joined":false,"count":5}]}""")
        on("tournament_join", """{"ok":true}""")
        openEvents()
        press("Tournaments")
        sees("Saturday Speed Cup"); shot("80-tournaments")
        on("my_tournaments", """{"titles":0,"tournaments":[{"id":"t1",$card,"status":"running","joined":true,"count":4,"my_match":{"status":"ready"}}]}""")
        FakeTrendz.replies["tournament_state"] = {
            val now = System.currentTimeMillis()
            fun time(millis: Long) = java.time.Instant.ofEpochMilli(millis).toString().replace("Z", "+00:00")
            """{"id":"t1",$card,"status":"running","rounds":2,"server_now":"${time(now)}",
            "entries":[{"id":"$ME","name":"Kid","me":true},{"id":"p1","name":"Aarav Shah","me":false},{"id":"p2","name":"Meera Iyer"},{"id":"p3","name":"Kabir Rao"}],
            "matches":[{"id":"m1","round":1,"a_id":"$ME","b_id":"p1","status":"ready","ready_at":"${time(now - 1000)}","checkin_until":"${time(now + 150_000)}","a_in":false,"b_in":false},
                {"id":"m2","round":1,"a_id":"p2","b_id":"p3","status":"done","winner_id":"p2","a_correct":20,"b_correct":17},
                {"id":"m3","round":2,"b_id":"p2","status":"pending"}]}"""
        }
        on("drill:tournament_check_in", """{"duel_id":"d9"}""")
        press("Sign up")
        assertEquals("t1", sent("tournament_join").single().getString("p_tournament"))
        sees("Semi-finals vs Aarav Shah"); shot("81-tournament-match")
        press("Check in")
        assertEquals("m1", sent("drill:tournament_check_in").single().getString("match_id"))
        assertEquals("d9", model.live?.id)
    }

    @Test fun battleRoyaleAnswersAndLeaves() {
        on("my_royale", """{"active":null,"level":"Level 1","wins":1,"recent":[{"place":1,"size":9,"xp":42,"category_name":"Add and subtract"}]}""")
        on("drill:royale_join", """{"game_id":"r1"}""")
        val begin = android.os.SystemClock.elapsedRealtime()
        FakeTrendz.replies["royale_state"] = {
            val now = android.os.SystemClock.elapsedRealtime()
            """{"id":"r1","status":"live","category_name":"Add and subtract","round":1,"round_seconds":30,"server_now":"${at(now)}",
            "round_start_at":"${at(begin - 2000)}","round_end_at":"${at(begin + 120_000)}",
            "questions":[{"type":"add_sub","rows":[48,-17,92],"text":"48 - 17 + 92"},{"type":"mul","text":"12 x 4"}],
            "me":{"alive":true,"place":null,"round_correct":0,"round_attempted":0},
            "players":[{"id":"$ME","me":true,"name":"Kid","alive":true},{"id":"p1","name":"Aarav Shah","alive":true},{"id":"p2","name":"Meera Iyer","alive":false,"place":3}]}"""
        }
        on("royale_answer", """{"ok":true,"correct":true,"round_correct":1,"round_attempted":1}""")
        openEvents()
        press("Royale")
        sees("Last one standing wins"); shot("82-royale-home")
        press("Join battle royale")
        settle(1500)
        sees("48"); shot("83-royale-question")
        "123".forEach { tap("$it") }
        tap("GO")
        settle(1500)
        val answer = sent("royale_answer").single()
        assertEquals(0, answer.getInt("p_index"))
        assertEquals("123", answer.getString("p_answer"))
        sees("12 × 4")
        tap("Leave")
        sees("Leave this game?")
        press("Leave")
        assertNull(model.royale)
        assertEquals(PlayerTab.Events, model.playerTab)
    }

    @Test fun buildsAndChecksAPracticeSet() {
        on("jmcwc:status", """{"assigned":true,"paper_available":true,"group_key":"junior1","categories":[{"key":"add","label":"Addition"}],"paper":{"sections":[{"category_key":"add"}]},"attempts":[]}""")
        on("jmcwc:custom_options", """{"max_per_sheet":20,"max_questions":150,"categories":[{"category_key":"add","official_questions":10}]}""")
        on("jmcwc:custom_create", """{"custom_set":{"token":"sealed","questions":[{"id":"q1","category_key":"add","prompt":"123 + 456 =","input":{"type":"integer","placeholder":"Enter integer"}}]}}""")
        on("jmcwc:custom_grade", """{"custom_result":{"score":{"marks":0,"max_marks":3,"wrong":1},"review":[{"id":"q1","category_key":"add","prompt":"123 + 456 =","student_answer":"578","verdict":"wrong","expected":"579","explanation":""}]}}""")
        open(2300)
        model.openArena(); settle(); model.openMain(); settle()
        press("Build a practice set")
        sees("Addition"); press("+"); shot("84-custom-builder")
        press("Start set")
        val request = sent("jmcwc:custom_create").single()
        assertEquals("easy", request.getString("difficulty"))
        assertEquals(6, request.getJSONArray("sheets").getJSONObject(0).getInt("count"))
        sees("123 + 456 ="); rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetText) { it(androidx.compose.ui.text.AnnotatedString("578")) }; settle(); shot("85-custom-question")
        press("Check my answers"); press("Check")
        assertEquals("578", sent("jmcwc:custom_grade").single().getJSONObject("answers").getString("q1"))
        sees("Answer: 579"); shot("86-custom-result")
    }

    @Test fun chartsResourcesAndCertificate() {
        val today = indiaDay(System.currentTimeMillis())
        val results = org.json.JSONArray().put(org.json.JSONObject().put("category_id", "c1").put("correct", 8).put("total", 10)
            .put("time_seconds", 60).put("entry_date", today).put("student_round_id", "r1"))
        FakeTrendz.replies["results"] = { results.toString() }
        on("attendance_summary", "[]"); on("category_series", "[]")
        on("round_series", """[{"id":"s1","name":"Series 1","is_current":true}]""")
        on("student_rounds", """[{"id":"r1","series_id":"s1","round_number":1,"round_date":"$today"}]""")
        on("categories", """[{"id":"c1","name":"Addition","active":true}]""")
        on("resources", """[{"title":"Rulebook","url":"https://example.test/rules","topic":"Competition"},{"title":"Bad","url":"javascript:alert(1)"}]""")
        val data = org.json.JSONObject("""{"profile":{"full_name":"Riya Patel","level":"Level 1"}}""")
        val badge = org.json.JSONObject("""{"name":"Silver rank","category":"rank","earned_at":"2026-11-02","description":"Reached Silver"}""")
        val made = certificate(data, badge)!!
        assertEquals(Certificate("Riya Patel", "Silver rank", "Reached Silver", "Level 1", "2 November 2026"), made)
        val page = android.graphics.Bitmap.createBitmap(2000, 1414, android.graphics.Bitmap.Config.ARGB_8888)
        drawCertificate(android.graphics.Canvas(page), made)
        java.io.File(System.getenv("TRENDZ_SHOTS") ?: "build/shots").apply { mkdirs() }.resolve("89-certificate.png")
            .outputStream().use { page.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        open(2600)
        model.playerPage(PlayerTab.Progress); settle()
        shot("87-progress-top")
        sees("Practice charts"); sees("Learning resources"); sees("Rulebook"); sees("This week"); shot("87-progress")
        tap("4 weeks"); shot("88-progress-weeks")
    }

    @Test fun signIn() { open(signedIn = false); sees("Student sign-in"); shot("01-signin") }

    @Test fun home() { open(); sees("Flash numbers"); shot("02-home") }
    @Test fun homeTall() { open(2300); sees("Workbook page 14"); shot("03-home-all") }
    @Test fun settings() { open(); tap("Settings"); opensPrivacyPolicy(); shot("04-settings") }
    @Test fun privacyPolicyBeforeSignIn() { open(signedIn = false); opensPrivacyPolicy() }

    private fun opensPrivacyPolicy() {
        tap("Privacy policy")
        assertEquals(PRIVACY_URL, shadowOf(rule.activity).nextStartedActivity?.dataString)
    }

    @Test fun arenaAndTimedRound() {
        open()
        model.openArena(); settle()
        sees("Practice Arena"); shot("05-arena")
        model.configureTraining(PracticeMode.Basics); settle()
        shot("06-training-setup")
        tap("Start round"); shot("07-countdown")
        settle(3500)
        sees("48"); shot("08-question")
        "158".forEach { tap("$it") }
        assertEquals("158", model.trainingRun?.input)
        shot("09-question-typed")
        tap("GO")
        assertEquals(listOf("158"), model.trainingRun?.answers?.toList())
        tap("Finish and save")
        sees("1 of 1"); shot("10-result")
        assertEquals("[\"158\"]", FakeTrendz.calls.last { it.first == "drill:submit" }.second.getJSONArray("answers").toString())
        val first = model.trainingRun
        tap("Play again")
        assertTrue(model.trainingRun !== first && model.trainingRun?.result == null)
        // Time runs out with nothing typed: leaving asks nothing, because nothing is lost.
        settle(64_000)
        sees("No answers this time")
        tap("Leave")
        assertNull(model.trainingRun)
    }

    @Test fun resultShowsWhatTheRoundAdded() {
        open()
        model.openArena(); settle()
        model.configureTraining(PracticeMode.Basics); settle()
        tap("Start round"); settle(3500)
        "158".forEach { tap("$it") }
        tap("GO")
        on("my_xp_summary", """{"lifetime_xp":1866,"total_xp":1866,"season_xp":646,"tier":{"name":"Silver","floor":500,"next_floor":1000}}""")
        tap("Finish and save"); settle()
        rule.onNodeWithContentDescription("26 XP earned").assertExists()
        rule.onNodeWithContentDescription("coins earned", substring = true).assertDoesNotExist()
        shot("10b-result-earned")
    }

    @Test fun missionLeadsToTheNextOne() {
        open()
        val missions = JSONArray("""[{"task_id":"m1","task_title":"First round","task_section":"basics","task_category_id":"c1","done":false},
            {"task_id":"m2","task_title":"Second round","task_section":"basics","task_category_id":"c2","done":false}]""").records()
        on("todo_for", JSONArray(missions).toString())
        model.startAssignment(Assignment(missions[0], false)); settle(3500)
        "158".forEach { tap("$it") }
        tap("GO")
        on("todo_for", JSONArray(listOf(JSONObject(missions[0].toString()).put("done", true), missions[1])).toString())
        tap("Finish and save"); settle()
        tap("Next: Second round")
        assertEquals("m2", model.trainingRun?.config?.assignment?.id)
    }

    @Test fun flashRound() {
        open()
        model.openArena(); settle()
        model.configureTraining(PracticeMode.Flash); settle()
        shot("11-flash-setup")
        tap("Start round"); settle(4000); shot("12-flash-number")
        settle(5000)
        "31".forEach { tap("$it") }
        shot("13-flash-answer")
        tap("GO")
        sees("Correct!"); shot("14-flash-result")
    }

    @Test fun duels() {
        open(1300)
        put("showInbox", true); settle(); sees("Aarav Shah challenged you!"); shot("15-duels")
        model.selected = model.inbox.first(); settle(); shot("16-duel-intro")
        model.selected = null
        model.viewResult(model.inbox.last()); settle(1500); sees("You won!"); shot("17-duel-result")
    }

    @Test fun unfriendBlockAndUnblock() {
        on("social_unfriend", """{"ok":true}""")
        on("social_block", """{"ok":true}""")
        on("social_unblock", """{"ok":true}""")
        on("social_home", """{"ok":true,"level":"Level 1","enabled":{"friends":true},"friends":[{"id":"p1","name":"Aarav Shah","level":"Level 1"}],
            "requests":[],"classmates":[],"blocked":[{"id":"p9","name":"Dev Patel"}]}""")
        open(); model.openFriends(); settle()
        open3dots("Aarav Shah"); shot("91-friend-options"); press("Unfriend")
        sees("Stop being friends?"); shot("90-unfriend")
        rule.onAllNodes(hasText("Unfriend") and hasClickAction()).onLast().performClick(); settle()
        assertEquals("p1", sent("social_unfriend").single().getString("p_other"))
        open3dots("Aarav Shah"); press("Block")
        rule.onAllNodes(hasText("Block") and hasClickAction()).onLast().performClick(); settle()
        assertEquals("p1", sent("social_block").single().getString("p_other"))
        press("Unblock")
        assertEquals("p9", sent("social_unblock").single().getString("p_other"))
    }

    @Test fun momentsPrivacyAndReporting() {
        for (name in listOf("social_set_auto_post", "social_hide_item", "social_report", "social_unblock")) on(name, """{"ok":true}""")
        on("social_home", """{"ok":true,"level":"Level 1","enabled":{"friends":true},"auto_post":true,
            "my_events":[{"id":7,"kind":"level_up","payload":{"level":"Level 2"},"created_at":"2026-12-13T10:00:00Z","hidden":false}],
            "friends":[{"id":"p1","name":"Aarav Shah","level":"Level 1"}],
            "requests":[{"id":"r1","other_id":"p3","name":"Kabir Rao","direction":"in","status":"pending_student"}],"classmates":[],"blocked":[]}""")
        open(); model.openFriends(); settle()
        press("News")
        sees("My moments"); shot("92-my-moments")
        rule.onNode(isToggleable()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); settle()
        assertEquals(false, sent("social_set_auto_post").single().getBoolean("p_on"))
        press("Hide")
        assertEquals(7L, sent("social_hide_item").single().getLong("p_id"))
        press("Friends"); open3dots("Aarav Shah"); press("Report"); press("Unkind")
        sees("Your teacher will look at it")
        press("Requests (1)"); press("Report this request"); press("Something else")
        assertEquals(listOf("student:p1", "friend_request:r1"),
            sent("social_report").map { "${it.getString("p_context")}:${it.getString("p_context_id")}" })
    }

    @Test fun unblockStaysWhenFriendsAreOff() {
        on("social_unblock", """{"ok":true}""")
        on("social_home", """{"ok":true,"enabled":{"friends":false},"friends":[],"requests":[],"classmates":[],"blocked":[{"id":"p9","name":"Dev Patel"}]}""")
        open(); model.openFriends(); settle()
        press("Unblock")
        assertEquals("p9", sent("social_unblock").single().getString("p_other"))
    }

    @Test fun photoIsShrunkUploadedAndRemoved() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val file = java.io.File(context.cacheDir, "drawn.jpg")
        val drawn = android.graphics.Bitmap.createBitmap(1600, 900, android.graphics.Bitmap.Config.ARGB_8888)
        drawn.eraseColor(android.graphics.Color.BLUE)
        file.outputStream().use { drawn.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        val jpeg = shrinkPhoto(context, android.net.Uri.fromFile(file))
        val small = android.graphics.BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
        assertEquals(256, small.width); assertEquals(256, small.height)

        on("photos", "{}")
        on("set_my_avatar", """{"old_path":"$ME/old.jpg"}""")
        on("clear_avatar", """{"old_path":"$ME/old.jpg"}""")
        open(); settle()
        kotlinx.coroutines.runBlocking { model.call { uploadPhoto(jpeg) } }
        val path = sent("set_my_avatar").single().getString("p_path")
        assertTrue(path, isPhotoPath(path) && path.startsWith("$ME/"))
        assertEquals("$ME/old.jpg", sent("photos").last().getJSONArray("prefixes").getString(0))
        kotlinx.coroutines.runBlocking { model.call { removePhoto() } }
        assertEquals(2, sent("set_my_avatar").size + sent("clear_avatar").size)
    }

    @Test fun choosingAPhotoReplacesTheShopAvatar() {
        on("photos", "{}"); on("set_my_avatar", "{}"); on("avatar_save", """{"ok":true}""")
        open(); settle()
        kotlinx.coroutines.runBlocking { model.call { uploadPhoto(byteArrayOf(1), lookShowing = true) } }
        assertEquals("photo", sent("avatar_save").single().getString("p_mode"))
    }

    @Test fun parentNoteInHindi() {
        val data = JSONObject("""{"profile":{"full_name":"Riya Sen"},"week":{"rounds":6,"practice_days":3,"total":40,"correct":30},"streak":{"current":4}}""")
        val note = parentSummaryHindi(data)
        assertTrue(note, "40 में से 30 सही (75%)" in note && "लगातार 4 दिन" in note && note.startsWith("Riya "))
        assertTrue("अभ्यास नहीं" in parentSummaryHindi(JSONObject("""{"profile":{"full_name":"Riya Sen"},"week":{"rounds":0}}""")))
    }

    @Test fun friends() { open(); model.openFriends(); settle(); sees("Meera Iyer"); shot("18-friends") }

    private fun classWeek() {
        val now = Instant.now()
        on("get_eligible_live_classes_for_student", """[{"id":"k1","title":"Speed class","teacher_name":"Ms Rao","status":"scheduled",
            "scheduled_start_time":"${now.plusSeconds(300)}","duration_minutes":45,"target_level":"1"}]""")
        on("my_weekly_tests", """[{"id":"w1","title":"Week 50 test","type":"online","state":"upcoming","test_date":"${indiaDay(now.toEpochMilli() + 172_800_000)}"}]""")
        on("social_feed", """{"ok":true,"enabled":true,"reactions_enabled":true,"items":[
            {"id":"9","student_id":"p1","name":"Aarav Shah","level":"Level 1","kind":"level_up","payload":{"level":"Level 2"},"created_at":"${now.minusSeconds(7200)}","reactions":{"counts":{"clap":3},"mine":["clap"]}},
            {"id":"10","student_id":"p2","name":"Meera Iyer","level":"Level 1","kind":"personal_best","payload":{"label":"Flash numbers"},"created_at":"${now.minusSeconds(90000)}","reactions":{"counts":{},"mine":[]}}]}""")
        on("social_react", """{"ok":true}""")
        on("social_report", """{"ok":true}""")
    }

    @Test fun homeShowsWhatIsNext() {
        classWeek(); open(2300)
        sees("Speed class"); sees("Join class"); sees("more coming up"); sees("My class")
        shot("40-next-up")
        tap(rule.onAllNodesWithText("more coming up", substring = true).fetchSemanticsNodes().first()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text].first().text)
        sees("Week 50 test"); sees("Workbook page 14")
        shot("41-next-up-open")
    }

    @Test fun classNewsReactsAndReports() {
        classWeek(); open(); model.openClass(); settle()
        sees("Aarav Shah reached Level 2!"); sees("Clap 3")
        shot("42-class-news")
        rule.onAllNodesWithText("Fire").onFirst().performScrollTo().performClick(); settle(400)
        val sent = FakeTrendz.calls.last { it.first == "social_react" }.second
        assertEquals("9", sent.getString("p_target"))
        assertEquals("fire", sent.getString("p_reaction"))
        rule.onAllNodesWithText("Report or block").onFirst().performScrollTo().performClick(); settle()
        sees("Tell your teacher"); shot("43-report")
        tap("Unkind"); settle(400)
        assertEquals("unkind", FakeTrendz.calls.last { it.first == "social_report" }.second.getString("p_reason"))
        sees("Your teacher will look at it")
    }

    @Test fun classStandings() {
        on("class_vs_class", """{"period":"week","from":"2026-12-14","to":"2026-12-20","classes":[
            {"rank":1,"level":"Level 2","is_mine":false,"avg_xp":412,"active":9,"students":11},
            {"rank":2,"level":"Level 1","is_mine":true,"avg_xp":305,"active":7,"students":12}]}""")
        open(); model.playerPage(PlayerTab.ClassRace); settle()
        sees("Level 1 (your class)"); sees("412 XP"); shot("44-class-race")
        tap("This month"); settle(400)
        assertEquals("month", FakeTrendz.calls.last { it.first == "class_vs_class" }.second.getString("p_period"))
    }

    @Test fun progressScoreSheet() {
        on("attendance_summary", """[{"present_count":11,"absent_count":1,"excused_count":1,"attendance_pct":91.7}]""")
        on("round_series", """[{"id":"s1","name":"Old simulator","sort_order":1,"is_current":false},{"id":"s2","name":"New simulator","sort_order":2,"is_current":true}]""")
        on("category_series", """[{"series_id":"s2","category_id":"c1","sort_order":1},{"series_id":"s2","category_id":"c2","sort_order":2}]""")
        on("categories", """[{"id":"c1","name":"Addition","sort_order":1,"active":true},{"id":"c2","name":"Multiplication","sort_order":2,"active":true}]""")
        on("student_rounds", (6 downTo 1).joinToString(",", "[", "]") {
            """{"id":"r$it","series_id":"s2","round_number":$it,"round_date":"2026-12-0$it"}"""
        })
        on("results", """[{"student_round_id":"r6","category_id":"c1","correct":18,"total":20},
            {"student_round_id":"r6","category_id":"c2","correct":15,"total":20}]""")
        open(); model.playerPage(PlayerTab.Progress); settle()
        sees("92%"); sees("Round 6"); sees("33/40"); sees("Show older rounds")
        shot("45-progress")
        // Clicked without scrolling to it: scrolling this long page never goes idle under Robolectric.
        rule.onAllNodesWithText("Show older rounds").onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        settle(400); sees("Round 1")
    }

    @Test fun aboutMeIsSaved() {
        on("set_my_profile", "{}")
        on("my_profile", """{"profile":{"id":"$ME","full_name":"Riya Patel","level":"Level 1","motto":"One bead at a time","favourite_practice":"flash"},"tier":{"name":"Silver"},"season_xp":620,"week_xp":240,
            "week":{"from":"2026-12-14","to":"2026-12-20","rounds":6,"practice_days":3,"correct":45,"total":50},
            "seasons":[{"season":"2026-11-01","tier":"Silver","xp":540,"level":"Level 1","level_rank":3,"level_size":12}]}""")
        open(2600); model.playerPage(PlayerTab.Profile); settle()
        sees("This week, for parents"); sees("Seasons")
        shot("47-profile-extras")
        rule.onAllNodesWithText("Edit my motto and favourite").onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        settle(); sees("Everyone in your class can see these.")
        // The favourite comes pre-filled: choosing one beside a text field in a dialog never goes idle under Robolectric.
        press("Save"); settle(400); sees("Riya Patel")
        assertEquals("flash", FakeTrendz.calls.last { it.first == "set_my_profile" }.second.getString("p_favourite"))
        assertEquals("One bead at a time", FakeTrendz.calls.last { it.first == "set_my_profile" }.second.getString("p_motto"))
    }

    @Test fun prizeShopAsksBeforeSpending() {
        on("reward_shop", """{"can_request":true,"earned":900,"spent":100,"balance":800,"coins":240,
            "items":[{"id":7,"name":"Sticker sheet","icon":"x","description":"A sheet of abacus stickers","cost":150,"stock":4,"currency":"coins"},
                {"id":8,"name":"Water bottle","icon":"x","description":"","cost":1200,"stock":null,"currency":"xp"}],
            "redemptions":[{"id":3,"name":"Pencil","cost":100,"currency":"xp","status":"requested","requested_at":"2026-12-10T10:00:00Z","note":null}]}""")
        on("reward_request", """{"id":4,"balance":90,"currency":"coins"}""")
        open(2000); model.playerPage(PlayerTab.Prizes); settle()
        sees("Sticker sheet"); sees("400 XP to go"); sees("Waiting: collect it from your trainer")
        shot("48-prize-shop")
        tap("Get it"); sees("This spends 150 coins.")
        assertTrue(FakeTrendz.calls.none { it.first == "reward_request" })
        tap("Get it"); settle(400)
        assertEquals(7L, FakeTrendz.calls.last { it.first == "reward_request" }.second.getLong("p_item"))
    }

    @Test fun liveRace() {
        open()
        fun state(status: String, mine: Int, start: Long) = JSONObject().put("status", status).put("result", if (status == "done") "won" else JSONObject.NULL)
            .put("category_name", "Add and subtract").put("server_now", Instant.ofEpochMilli(0).toString().replace("Z", "+00:00"))
            .put("start_at", Instant.ofEpochSecond(start).toString().replace("Z", "+00:00")).put("end_at", Instant.ofEpochSecond(start + 60).toString().replace("Z", "+00:00"))
            .put("me", JSONObject().put("attempted", mine).put("correct", mine).put("score", mine).put("xp", 30))
            .put("other", JSONObject().put("name", "Aarav Shah").put("attempted", 4).put("correct", 4).put("score", 4))
            .put("questions", JSONArray(List(30) { JSONObject().put("text", "${it + 21} + 34") })).put("rematch_id", JSONObject.NULL).toString()
        on("drill:live_queue", """{"duel_id":"r1"}""")
        on("live_duel_state", state("live", 6, -10))
        model.playNow(); settle(600)
        sees("27 + 34"); shot("19-race")
        on("live_duel_state", state("done", 12, -70))
        settle(2500); sees("You won the race!"); shot("20-race-won")
    }

    @Test fun rush() {
        on("rush_leaderboard", """[{"rank":1,"display_name":"Zoya Khan","best":31},{"rank":2,"display_name":"You","best":23,"is_me":true}]""")
        on("drill:rush_start", JSONObject().put("session_id", "r").put("seconds", 60).put("variant", "survival").put("prep_seconds", 3)
            .put("questions", JSONArray(List(50) { JSONObject().put("text", "${it + 4} + 5").put("answer", it + 9) })).toString())
        on("drill:rush_submit", """{"correct":12,"score":12,"attempted":13,"best":23,"is_best":false,"saved":true}""")
        open(1150)
        model.openRush(); settle(400); sees("Zoya Khan"); shot("21-rush-setup")
        tap("Start Rush"); settle(3300)
        val run = requireNotNull(model.rush)
        repeat(6) { run.enter("${it + 9}", android.os.SystemClock.elapsedRealtime()) }
        settle(); assertEquals(6, run.score); shot("22-rush")
        model.finishRush(); settle(1500); shot("23-rush-result")
    }

    @Test fun journey() {
        val paper = """{"session_id":"j","minutes":5,"pass_percent":80,"questions":[{"n":1,"type":"add","prompt":{"nums":["34","-12","58"]}},{"n":2,"type":"mul","prompt":{"a":"24","b":"6"}}]}"""
        on("my_world", """{"level":"Level 1","mascot":{"kind":"turtle"},"boss_attempts_today":1,"stages":[{"title":"Small friends","done":3,"rounds_needed":3,"min_accuracy":80},
            {"title":"Big friends","done":3,"rounds_needed":3,"min_accuracy":80},{"title":"Two digits","done":1,"rounds_needed":3,"min_accuracy":80},{"title":"Minus trail","done":0,"rounds_needed":3,"min_accuracy":80},{"title":"Mixed reef","done":0,"rounds_needed":3,"min_accuracy":80}]}""")
        on("drill:journey_start", paper)
        on("drill:journey_submit", """{"kind":"boss","passed":true,"correct":2,"total":2,"percent":100,"review":[]}""")
        open(1500)
        model.openPage(PlayerTab.Journey); model.journey(); settle(); sees("Abacus Atoll"); shot("24-journey")
        sees("Play 2 more with 80% or higher.")
        rule.onNodeWithText("4").performScrollTo().performClick(); settle()
        sees("Play 3 more with 80% or higher.")
        ShadowDialog.getLatestDialog().dismiss(); settle()
        model.startJourney("boss"); settle(); shot("25-journey-round")
        model.finishJourney(requireNotNull(model.expedition)); settle(1500); sees("Boss beaten!"); shot("26-journey-result")
        for ((percent, words) in listOf(10 to "Not this time", 60 to "So close!")) {
            on("drill:journey_submit", """{"kind":"oral","passed":false,"correct":${percent / 10},"total":10,"percent":$percent,"pass_percent":70,"review":[]}""")
            model.journey(); settle(); model.startJourney("oral"); settle()
            model.finishJourney(requireNotNull(model.expedition)); settle(1500); sees(words)
        }
    }

    @Test fun rewards() {
        val all = JSONObject(SHOP)
        JSONObject(REWARDS).let { extra -> extra.keys().forEach { all.put(it, extra.get(it)) } }
        on("avatar_store_state", all.toString())
        on("chest_claim", """{"coins":25,"balance":265,"card":{"name":"Aryabhata","rarity":"epic","fact":"He worked out the length of a year with great care."}}""")
        open(1150)
        model.openRewards(); settle()
        sees("Daily prize"); shot("27-rewards")
        tap("Open daily prize"); settle(2500); sees("+25 coins"); shot("28-chest")
        tap("Done"); tap("Cards 1/2"); sees("Aryabhata"); shot("29-cards")
    }

    @Test fun shop() {
        open(1150)
        model.openPage(PlayerTab.Store); settle(); sees("Spiky"); shot("30-shop")
        tap("Try on"); sees("Spend 80 coins?"); shot("31-shop-try")
    }

    @Test fun me() {
        on("my_profile", """{"profile":{"id":"$ME","full_name":"Riya Patel","level":"Level 1","student_code":"BAR_01","motto":"One bead at a time"},"tier":{"name":"Silver"},"season_xp":620,"week_xp":240,"lifetime_xp":1840,"rounds_total":86,
            "streak":{"current":5,"best":12},"bests":[{"label":"Rush, 1 min","day":"2026-12-10","score":"23"}],"badges":[{"name":"First round","icon":"🎯","description":"Finish one round","earned_at":"2026-11-02"},{"name":"Week warrior","icon":"🔥","description":"Practise 7 days in a row"},{"name":"Sharp eye","icon":"👁️","description":"Get 100% in a flash round"}]}""")
        val rows = """[{"rank":1,"display_name":"Zoya Khan","xp":410,"value":410,"zone":"up"},{"rank":2,"display_name":"Aarav Shah","xp":300,"value":300},{"rank":3,"display_name":"Meera Iyer","xp":280,"value":280},{"rank":4,"display_name":"Riya Patel","xp":240,"value":240,"is_me":true,"zone":"down"}]"""
        on("league_board", """{"tier":2,"tiers":[{"tier":1,"name":"Bronze","icon":"🥉"},{"tier":2,"name":"Silver","icon":"🥈"},{"tier":3,"name":"Gold","icon":"🥇"}],"rows":$rows}""")
        on("leaderboard", rows)
        open(1150)
        model.openPage(PlayerTab.Profile); settle(); sees("Riya Patel"); shot("32-me")
        tap("Badges"); sees("1 of 3 unlocked"); shot("33-badges")
        tap("League"); sees("Silver League"); shot("34-league")
        tap("Ranks"); sees("Leaderboard"); shot("35-ranks")
    }

    @Test fun weeklyTest() {
        on("my_weekly_tests", """[{"id":"w1","title":"Week 12 test","type":"online","state":"open","test_date":"2026-12-13","sections":[{"section_id":"a","name":"Basics","kind":"basics","seconds":60,"position":1},{"section_id":"b","name":"Flash","kind":"flash","question_count":3,"tries_started":1,"position":2}]}]""")
        on("weekly-test:start", """{"kind":"basics","category_id":"c1","session_id":"w","limits":{"concentration_seconds":3,"time_limit_seconds":60},"questions":[{"text":"12 + 9"},{"text":"40 - 13"}]}""")
        on("weekly-test:submit", """{"correct":1,"total":2,"done":true}""")
        open()
        model.loadWeekly(); settle(); sees("Week 12 test"); shot("36-weekly")
        tap("Start"); sees("This uses an official attempt."); shot("37-weekly-confirm")
        tap("Start now"); settle(3500); sees("Official test"); sees("12 + 9"); shot("38-weekly-question")
        "21".forEach { tap("$it") }; tap("GO"); tap("Finish and save")
        sees("Section submitted"); shot("39-weekly-result")
    }

    @Test fun report() {
        on("student_month_report", """{"month_start":"2026-12-01","days_elapsed":13,"practice":{"correct":312,"total":360,"practice_days":9,"entries":24,"accuracy":86.7,"qpm":14.2},"previous":{"practice_days":7,"entries":30,"accuracy":82.1,"qpm":12.9},
            "weeks":[{"week_start":"2026-12-01","entries":14,"accuracy":85},{"week_start":"2026-12-08","entries":10,"accuracy":89}],"categories":[{"name":"Addition","section":"basics","entries":12,"accuracy":93,"wrong":4},{"name":"Square roots","section":"memoriad","entries":5,"accuracy":71,"wrong":9}],
            "attendance":{"present":4,"absent":1,"excused":0,"percent":80},"targets":{"measured":3,"met":2},"streak":{"current":5,"best":12}}""")
        open(1700)
        model.openPage(PlayerTab.Report); settle(); sees("312 of 360 correct"); shot("40-report")
    }

    @Test fun notices() {
        on("my_notifications", """[{"ref":"ann:1","kind":"announcement","title":"No class on Friday","body":"Enjoy the holiday!","created_at":"2026-12-12"}]""")
        on("student_messages", """[{"id":"m1","title":"Great work this week","body":"Your flash rounds are getting faster.","created_at":"2026-12-12"}]""")
        open()
        model.openNotices(); settle(); sees("Great work this week"); shot("41-messages")
    }

    @Test fun worksheets() {
        fun sheet(mode: PracticeMode, config: TrainingConfig, questions: String, name: String) {
            put("trainingRun", TrainingRun(config, JSONObject("""{"session_id":"x","prep_seconds":0,"time_limit_seconds":300,"questions":$questions}"""), android.os.SystemClock.elapsedRealtime()))
            put("training", TrainingOptions(mode, emptyMap())); put("arena", emptyList<PracticeMode>())
            settle(300); shot(name)
        }
        open()
        sheet(PracticeMode.Memory, TrainingConfig(false, "calendar:25", memory = true), """[[1987,3,14],[2031,5,2]]""", "50-calendar")
        sheet(PracticeMode.Memory, TrainingConfig(false, "square_roots:10", memory = true), """[4829104756,1234567890]""", "51-root")
        sheet(PracticeMode.Elements, TrainingConfig(false, "ratio", elements = true), """["4 : 14","3 : 6"]""", "52-element")
    }

    @Test fun mainRound() {
        on("jmcwc:status", """{"assigned":true,"paper_available":true,"group_key":"junior1","categories":[{"key":"add","label":"Addition"}],"paper":{"sections":[{"category_key":"add"}]},"attempts":[{"id":"m1","mode":"category","category_key":"add","status":"paused","answered_count":4,"created_at":"2026-12-11"}]}""")
        open()
        model.openArena(); settle(); model.openMain(); settle(); sees("Full paper"); shot("53-main")
        put("mainRun", MainRun(JSONObject("""{"id":"m1","lease_id":"l","mode":"category","status":"running","active_ms":65000,"questions":[{"id":"q1","prompt":"48 + 17 + 92","text":"48 + 17 + 92","category_key":"add"},{"id":"q2","prompt":"9 + 8","text":"9 + 8","category_key":"add"}]}""")))
        settle(); shot("54-main-round")
    }

    @Test fun challengeAndCelebration() {
        on("duel_options", """{"daily_limit":5,"created_today":1,"opponents":[{"id":"p1","display_name":"Aarav Shah"},{"id":"p2","display_name":"Meera Iyer","busy":true}],"categories":[{"id":"c1","name":"Add and subtract"},{"id":"c2","name":"Multiplication"}]}""")
        open()
        model.chooseClassmate(); settle(); tap("Aarav Shah"); sees("Challenge Aarav Shah"); shot("55-challenge")
        model.home(); settle()
        on("streak_for", """{"current_streak":7,"best_streak":12,"active_today":true,"shields":1}""")
        CoroutineScope(Dispatchers.Main).launch { model.refreshDashboard(force = true) }
        settle(700); sees("7-day streak!"); shot("56-celebration")
    }

    @Test fun smallPhoneWithLargeText() {
        RuntimeEnvironment.setQualifiers("w320dp-h1400dp-port-xhdpi")
        RuntimeEnvironment.setFontScale(1.3f)
        rule.activityRule.scenario.recreate()
        open()
        shot("60-small-home")
        model.openArena(); settle(); shot("61-small-arena")
        model.openPage(PlayerTab.Store); settle(); shot("62-small-shop")
    }

    @Test fun roundFitsSmallPhoneAndLandscape() {
        open()
        model.openArena(); settle()
        model.configureTraining(PracticeMode.Basics); settle()
        tap("Start round"); settle(3500)
        for (size in listOf("w320dp-h568dp-port", "w780dp-h360dp-land")) {
            RuntimeEnvironment.setQualifiers("$size-xhdpi")
            rule.activityRule.scenario.recreate()
            rule.activity.setContentForTest(model); settle()
            for (key in listOf("1", "0", "GO")) rule.onAllNodes(hasClickAction() and (hasText(key) or hasContentDescription(key))).onLast().assertIsDisplayed()
            val slot = rule.onNodeWithTag("answer_slot").getUnclippedBoundsInRoot().top
            repeat(4) { i -> assertTrue("row $i is cut off at $size", rule.onNodeWithTag("question_row_$i", true).getUnclippedBoundsInRoot().bottom <= slot) }
            shot("42-round-${size.take(5)}")
        }
    }
}

private const val SHOP = """{"is_self":true,"extras_enabled":true,"coins":{"balance":240},"season_theme":"winter","style":{"mode":"avatar","look":null,"extras":{"pet":"fox"}},
    "items":[{"key":"hair.short","slot":"hair","name":"Short","owned":true,"price":0},{"key":"hair.spiky","slot":"hair","name":"Spiky","price":60},{"key":"hair.curly","slot":"hair","name":"Curly","price":400},
    {"key":"hair.bun","slot":"hair","name":"Bun","unlock":"streak_30","how":"Reach a 30-day streak","price":0},{"key":"hair.braids","slot":"hair","name":"Braids","price":80,"featured":true}]}"""

private const val REWARDS = """{"coins":{"balance":240},"odds":{"daily":{"card_chance":35,"item_chance":5},"weekly":{"card_chance":100,"item_chance":20},"levelup":{"card_chance":100,"item_chance":50}},
    "chests":{"daily":{"period":"2026-12-13","ready":true},"weekly":{"period":"2026-W50","ready":false,"quests":[{"label":"Play 10 rounds","goal":10,"done":7},{"label":"Practise on 4 days","goal":4,"done":4}]},
    "levelup":{"season_xp":620,"tier":{"next_floor":1000,"next_name":"Gold"}}},
    "cards":[{"number":1,"name":"Aryabhata","subtitle":"The sky counter","rarity":"epic","fact":"He worked out the length of a year with great care.","copies":2},{"number":2,"name":"Shakuntala Devi","subtitle":"The human computer","rarity":"legendary","fact":"…","copies":0}]}"""
