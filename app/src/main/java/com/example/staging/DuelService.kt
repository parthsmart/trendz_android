package com.example.staging

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

internal class DuelService(private val saveRefresh: (String) -> Unit) {
    var studentId = ""
        private set
    private val api = Backend.api
    private val project = Backend.project
    private var publicKey = ""
    @Volatile var raceStyle = RaceStyle()
        private set
    @Volatile private var token = ""
    private var refresh = ""

    private fun request(url: String, body: JSONObject? = null, headers: Map<String, String> = emptyMap()): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10000
            connection.readTimeout = 30000
            headers.forEach { (key, value) -> connection.setRequestProperty(key, value) }
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                val raw = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val data = runCatching { JSONObject(raw) }.getOrNull()
                val message = data?.optString("error_description").orEmpty().ifBlank {
                    data?.optString("message").orEmpty().ifBlank { data?.optString("error").orEmpty() }
                }
                throw ApiError(status, message.ifBlank { "Request failed (HTTP $status)" })
            }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private class ApiError(val status: Int, message: String) : IOException(message)

    /** The photo store takes and gives raw files, not JSON. */
    private fun storage(method: String, path: String, body: ByteArray? = null, type: String = "application/json"): ByteArray {
        fun send(): ByteArray {
            val connection = URL("$project/storage/v1/object/$path").openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 10000
                connection.readTimeout = 30000
                connection.requestMethod = method
                connection.setRequestProperty("Authorization", "Bearer $token")
                connection.setRequestProperty("apikey", publicKey)
                if (body != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", type)
                    connection.setRequestProperty("cache-control", "max-age=3600")
                    connection.outputStream.use { it.write(body) }
                }
                val status = connection.responseCode
                if (status !in 200..299) throw ApiError(status, "The photo store said no. Please try again.")
                return connection.inputStream.use { it.readBytes() }
            } finally { connection.disconnect() }
        }
        val used = token
        return try { send() } catch (e: ApiError) {
            if (e.status != 401) throw e
            synchronized(renewLock) { if (token == used) authenticate("refresh_token", JSONObject().put("refresh_token", refresh)) }
            send()
        }
    }

    fun photo(path: String): ByteArray {
        require(isPhotoPath(path))
        return storage("GET", "authenticated/avatars/$path")
    }

    /** Old pictures are tidied up; a failure here leaves a stray file, never a broken profile. */
    private fun forgetPhoto(path: String) {
        if (isPhotoPath(path)) runCatching {
            storage("DELETE", "avatars", JSONObject().put("prefixes", JSONArray().put(path)).toString().toByteArray())
        }
    }

    /** Same steps as the website: upload under the student's own folder, point the profile at it, drop the old one. */
    /** [lookShowing]: a shop avatar is on top, so choosing a photo also switches to it. */
    fun uploadPhoto(jpeg: ByteArray, lookShowing: Boolean = false) {
        val name = java.security.SecureRandom().let { random -> ByteArray(9).also(random::nextBytes) }
            .joinToString("") { "%02x".format(it) }
        val path = "$studentId/$name.jpg"
        storage("POST", "avatars/$path", jpeg, "image/jpeg")
        val reply = try {
            JSONObject(authorized("$project/rest/v1/rpc/set_my_avatar", JSONObject().put("p_path", path)))
        } catch (e: IOException) {
            forgetPhoto(path)
            throw e
        }
        val old = reply.field("old_path")
        if (old != path) forgetPhoto(old)
        if (lookShowing) shop("photo", "")
    }

    fun removePhoto() {
        val reply = JSONObject(authorized("$project/rest/v1/rpc/clear_avatar", JSONObject().put("p_student", JSONObject.NULL)))
        forgetPhoto(reply.field("old_path"))
    }

    private fun authenticate(grant: String, body: JSONObject) {
        val result = JSONObject(request("$project/auth/v1/token?grant_type=$grant", body, mapOf("apikey" to publicKey)))
        token = result.getString("access_token")
        refresh = result.getString("refresh_token")
        studentId = result.getJSONObject("user").getString("id")
        saveRefresh(refresh)
    }

    private fun configure() {
        val config = JSONObject(request("$api/api/config"))
        require(config.getString("supabaseUrl").trimEnd('/') == project) { "This app is set up for a different Trendz server. Please update the app." }
        publicKey = config.getString("supabaseAnonKey")
    }

    fun restore(refreshToken: String) {
        configure()
        authenticate("refresh_token", JSONObject().put("refresh_token", refreshToken))
    }

    fun login(id: String, password: String) {
        configure()
        authenticate("password", JSONObject().put("email", loginEmail(id)).put("password", password))
    }

    // Login IDs changed to BAR_01 style, but sign-in emails did not. The database maps an
    // old or new ID to the right email; if that lookup fails, fall back to the typed ID.
    private fun loginEmail(id: String): String {
        val typed = id.trim()
        val fallback = fallbackLoginEmail(typed)
        if ('@' in typed) return fallback
        val mapped = runCatching {
            request("$project/rest/v1/rpc/login_email_for", JSONObject().put("p_login", typed),
                mapOf("apikey" to publicKey, "Authorization" to "Bearer $publicKey"))
        }.getOrNull()
        return mappedLoginEmail(mapped) ?: fallback
    }

    private val renewLock = Any()

    private fun authorized(url: String, body: JSONObject?): String {
        fun send() = request(url, body, mapOf("Authorization" to "Bearer $token", "apikey" to publicKey))
        val used = token
        return try { send() } catch (e: ApiError) {
            if (e.status != 401) throw e
            // Reads run side by side: only the first one to see an expired token renews it, the rest reuse the new one.
            synchronized(renewLock) { if (token == used) authenticate("refresh_token", JSONObject().put("refresh_token", refresh)) }
            send()
        }
    }

    fun practiceAccess() = JSONObject(authorized("$project/rest/v1/rpc/get_student_effective_access",
        JSONObject().put("p_student_id", studentId)))

    fun world(kind: String?): JSONObject {
        val rpc = "$project/rest/v1/rpc/"
        if (kind != null) authorized(rpc + "set_my_mascot", JSONObject().put("p_kind", kind).put("p_equipped", JSONObject.NULL))
        return JSONObject(authorized(rpc + "my_world", JSONObject()))
    }

    fun journeyRound(body: JSONObject) = JSONObject(authorized("$api/api/drill", body))

    fun mainRound(body: JSONObject) = JSONObject(authorized("$api/api/jmcwc", body))

    fun mainMenu(): MainMenu {
        val access = practiceAccess()
        require(PracticeMode.Main in practiceModes(access)) { "Ask your teacher to enable Main Round." }
        return MainMenu(mainRound(JSONObject().put("action", "status")),
            access.getJSONObject("settings").getJSONObject("main_round"))
    }

    fun trainingOptions(mode: PracticeMode): TrainingOptions {
        val access = practiceAccess()
        require(mode in practiceModes(access)) { "Access changed. Refresh the Arena." }
        val rule = access.getJSONObject("settings").getJSONObject(mode.key)
        val categories = if (mode == PracticeMode.Basics) JSONArray(authorized(
            "$project/rest/v1/categories?select=id,name&active=eq.true&section=eq.basics&order=sort_order.asc", null))
            else JSONArray()
        return TrainingOptions(mode, trainingChoices(mode, rule, categories))
    }

    fun beginTraining(config: TrainingConfig): JSONObject {
        val body = config.payload()
        return JSONObject(if (config.flash) authorized("$project/rest/v1/rpc/flash_start", body)
            else authorized(if (config.memory) "$api/api/memoriad" else "$api/api/drill", body))
    }

    fun monthlyReport(month: String?) = JSONObject(authorized("$project/rest/v1/rpc/student_month_report",
        JSONObject().put("p_student", studentId).put("p_month", month ?: JSONObject.NULL)))

    fun notices(): List<JSONObject> {
        val feed = JSONArray(authorized("$project/rest/v1/rpc/my_notifications", JSONObject())).records()
        val fields = "id,title,body,needs_attention,attention_reason,linked_type,linked_id,read_at,created_at"
        val messages = JSONArray(authorized("$project/rest/v1/student_messages?select=$fields&student_id=eq.$studentId&dismissed_at=is.null&order=created_at.desc", null)).records()
        return mergeNotices(feed, messages)
    }

    fun acknowledge(row: JSONObject) {
        if (row.isMessage()) {
            val reply = authorized("$project/rest/v1/rpc/mark_student_message_read",
                JSONObject().put("p_msg_id", row.getString("ref").removePrefix("msg:")))
            check(reply.trim() == "true") { "Couldn’t mark this message as read. Refresh and try again." }
        } else {
            authorized("$project/rest/v1/rpc/dismiss_notification", JSONObject().put("p_ref", row.getString("ref")))
        }
    }

    fun linkedScore(row: JSONObject): String {
        val id = row.getString("linked_id")
        require(id.matches(Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")))
        if (row.field("linked_type") == "weekly_test") {
            val test = weeklyList().firstOrNull { it.field("id") == id } ?: error("Test unavailable")
            val scores = test.optJSONArray("scores")?.records().orEmpty()
            return (listOf(test.field("title"), test.field("test_date") + " · " + test.field("state")) +
                scores.map { it.field("category") + " · " + weeklyScore(it) }).joinToString("\n")
        }
        if (row.field("linked_type") == "score") {
            for ((table, fields) in listOf("results" to "correct,total,entry_date,categories(name)",
                "activity_results" to "correct,total,activity_name,created_at")) {
                val score = JSONArray(authorized("$project/rest/v1/$table?select=$fields&id=eq.$id&student_id=eq.$studentId", null))
                    .optJSONObject(0) ?: continue
                val label = score.optJSONObject("categories")?.field("name") ?: score.field("activity_name")
                return label + "\n" + weeklyScore(score)
            }
        }
        val attempt = mainRound(JSONObject().put("action","read").put("attempt_id",id)).getJSONObject("attempt")
        require(attempt.field("id") == id && attempt.field("status") == "submitted")
        val score = attempt.getJSONObject("score")
        return "Main Round · ${score.field("marks")} / ${score.field("max_marks")} marks"
    }

    fun weeklyList() = JSONArray(authorized("$project/rest/v1/rpc/my_weekly_tests", JSONObject())).records()
    fun weeklyHistory(id: String) = JSONObject(authorized("$project/rest/v1/rpc/my_weekly_test_practice",
        JSONObject().put("p_test", id)))
    fun weekly(body: JSONObject) = JSONObject(authorized("$api/api/weekly-test", body))

    fun saveTraining(run: TrainingRun): JSONObject {
        val id = run.data.getString("session_id")
        return if (run.config.flash) JSONObject(authorized("$project/rest/v1/rpc/flash_submit",
            JSONObject().put("p_session", id).put("p_answer", run.input.toLong())))
        else if (run.config.worksheet) JSONObject(authorized(if (run.config.memory) "$api/api/memoriad" else "$api/api/drill", JSONObject()
            .apply { if (run.config.memory) put("finished_by", if (run.timedOut) "time_up" else "finish") }
            .put("action", "submit").put("session_id", id).put("answers", run.worksheetPayload())
            .put("duration_seconds", run.used)))
        else submit(id, run.answers, run.used)
    }

    fun practiceSession(mode: PracticeMode): JSONObject {
        configure()
        require(mode in practiceModes(practiceAccess())) { "Practice access changed. Reopen the Arena." }
        return webSession()
    }

    /** A website session for pages the app shows in a WebView (live room, calling rounds and so on). */
    fun siteSession(): JSONObject {
        configure()
        return webSession()
    }

    private fun webSession(): JSONObject {
        val user = JSONObject(request("$project/auth/v1/user", null,
            mapOf("Authorization" to "Bearer $token", "apikey" to publicKey)))
        require(user.getString("id") == studentId)
        val payload = JSONObject(String(android.util.Base64.decode(token.split('.')[1], android.util.Base64.URL_SAFE)))
        val expiry = payload.getLong("exp")
        if (expiry < System.currentTimeMillis() / 1000 + 900) {
            authenticate("refresh_token", JSONObject().put("refresh_token", refresh))
        }
        return sessionForPractice(user)
    }

    private fun sessionForPractice(user: JSONObject): JSONObject {
        val payload = JSONObject(String(android.util.Base64.decode(token.split('.')[1], android.util.Base64.URL_SAFE)))
        require(payload.getString("sub") == user.getString("id"))
        return JSONObject().put("access_token", token).put("token_type", "bearer")
            // The web client requires a nonempty field. Only Android can renew this session.
            .put("user", user).put("expires_at", payload.getLong("exp")).put("refresh_token", "android-managed")
    }

    fun match(action: String) = JSONObject(authorized("$api/api/drill", JSONObject().put("action", action)))

    fun eventCall(name: String, args: JSONObject = JSONObject()) = authorized("$project/rest/v1/rpc/$name", args)

    private fun drill(body: JSONObject) = JSONObject(authorized("$api/api/drill", body))

    fun ghostOptions() = drill(JSONObject().put("action", "ghost_options"))

    fun ghostRace(target: String): String = drill(JSONObject().put("action", "live_ghost").put("target", target)).getString("duel_id")

    fun royaleJoin(): String = drill(JSONObject().put("action", "royale_join")).getString("game_id")

    fun tournamentCheckIn(match: String) = drill(JSONObject().put("action", "tournament_check_in").put("match_id", match))

    fun lobbyEvents(olderApps: Boolean) = lobbyEvents(project, publicKey, token, studentId, olderApps)

    fun lobby() = JSONObject(authorized("$project/rest/v1/rpc/my_live_duels", JSONObject()))

    fun rushBoard(config: RushConfig, period: String) = JSONArray(authorized("$project/rest/v1/rpc/rush_leaderboard",
        JSONObject().put("p_seconds", config.seconds).put("p_variant", config.variant)
            .put("p_mix", config.mix).put("p_period", period)))

    fun startRush(config: RushConfig) = JSONObject(authorized("$api/api/drill", JSONObject()
        .put("action", "rush_start").put("seconds", config.seconds).put("mix", config.mix).put("variant", config.variant)))

    fun submitRush(run: RushSprint) = JSONObject(authorized("$api/api/drill", JSONObject()
        .put("action", "rush_submit").put("session_id", run.session.getString("session_id"))
        .put("answers", run.answers).put("used_seconds", run.usedSeconds)))

    fun assignmentConfig(item: Assignment): TrainingConfig {
        require(!item.done && !item.pending && !item.paper)
        if (item.homework || item.mode != PracticeMode.Flash) return item.config()
        val id = java.util.UUID.fromString(item.id)
        val extra = JSONArray(authorized("$project/rest/v1/daily_tasks?id=eq.$id&select=flash_digits,flash_count,flash_speed_ms,flash_mode", null))
        return item.config(extra.getJSONObject(0))
    }

    fun creditHomework(payload: JSONObject) {
        val result = JSONObject(authorized("$project/rest/v1/rpc/submit_homework_completion", payload))
        require(result.optBoolean("success")) { "Could not confirm homework credit. Refresh your progress." }
    }

    private fun homework(level: String?): List<Assignment> {
        val fields = "id,title,instructions,target_type,target_student_id,target_level,activity_type,category_id,settings,duration_seconds,required_count,assigned_date,due_date"
        val rows = JSONArray(authorized("$project/rest/v1/homework_assignments?select=$fields&order=created_at.desc", null))
        val progress = JSONArray(authorized("$project/rest/v1/homework_completions?select=student_id,assignment_id,status,progress_count&student_id=eq.$studentId", null))
        return homeworkRows(rows, progress, studentId, level)
    }

    fun claimChest(kind: String, period: String) = JSONObject(authorized("$project/rest/v1/rpc/chest_claim",
        JSONObject().put("p_kind", kind).put("p_period", period)))

    fun shop(action: String, value: String): JSONObject {
        val rpc = "$project/rest/v1/rpc/"
        when (action) {
            "equip" -> authorized(rpc + "store_equip", JSONObject().put("p_slot", value.substringBefore('.'))
                .put("p_value", value.substringAfter('.')))
            "buy" -> authorized(rpc + "avatar_buy", JSONObject().put("p_item", value))
            "save" -> authorized(rpc + "avatar_save", JSONObject().put("p_look", JSONObject(value)).put("p_mode", "avatar"))
            "photo" -> authorized(rpc + "avatar_save", JSONObject().put("p_look", JSONObject.NULL).put("p_mode", "photo"))
            else -> require(action == "load")
        }
        return JSONObject(authorized(rpc + "avatar_store_state", JSONObject().put("p_student", studentId)))
            .also {
                require(it.getBoolean("is_self"))
                raceStyle = raceStyleFrom(it.optBoolean("extras_enabled"), it.optJSONObject("style")?.optJSONObject("extras"))
            }
    }

    fun playerData(tab: PlayerTab, board: String, period: String): JSONObject {
        val rpc = "$project/rest/v1/rpc/"
        return when (tab) {
            PlayerTab.Ranks -> if (board == "weekly_test") JSONObject().put("rows", JSONArray(weeklyBoard(rpc + "weekly_test_leaderboard",
                JSONObject().put("p_test", JSONObject.NULL).put("p_period", period).put("p_level", JSONObject.NULL)
                    .put("p_limit", 10).put("p_scope", "level"))).records().map { it.put("value", it.opt("points")) }.let(::JSONArray))
            else JSONObject().put("rows", JSONArray(authorized(rpc + "leaderboard",
                JSONObject().put("p_board", board).put("p_period", period).put("p_limit", 10)
                    .put("p_level", JSONObject.NULL).put("p_scope", "level"))))
            PlayerTab.League -> JSONObject(authorized(rpc + "league_board", JSONObject()))
            PlayerTab.ClassRace -> JSONObject(authorized(rpc + "class_vs_class",
                JSONObject().put("p_period", if (period == "month") "month" else "week")))
            else -> {
                val pool = java.util.concurrent.Executors.newFixedThreadPool(6)
                try {
                    fun <T> later(block: () -> T) = pool.submit(java.util.concurrent.Callable { block() })
                    val fees = later { featureAllowed("fees") && feesConfigured() }
                    val progress = later { featureAllowed("progress") }
                    val skills = later { featureAllowed("weak_spot_drills") }
                    val avatar = later { myAvatar() }
                    val hindi = later { featureAllowed("parents_sunday") }
                    JSONObject(authorized(rpc + "my_profile", JSONObject().put("p_student", studentId)))
                        .also { require(it.getJSONObject("profile").getString("id") == studentId) }
                        .put("fees_on", fees.get()).put("progress_on", progress.get()).put("skills_on", skills.get())
                        .put("parents_hindi", hindi.get())
                        .put("my_avatar", avatar.get() ?: JSONObject.NULL)
                } finally { pool.shutdown() }
            }
        }
    }

    fun prizeShop() = JSONObject(authorized("$project/rest/v1/rpc/reward_shop", JSONObject()))

    fun requestPrize(item: Long) {
        authorized("$project/rest/v1/rpc/reward_request", JSONObject().put("p_item", item))
    }

    fun skillStats() = JSONObject(authorized("$project/rest/v1/rpc/skill_stats",
        JSONObject().put("p_student", JSONObject.NULL).put("p_days", 56)))

    fun skillLog(source: String, rows: JSONArray) {
        authorized("$project/rest/v1/rpc/skill_log", JSONObject().put("p_source", source).put("p_items", rows))
    }

    fun skillFinish(boxes: JSONArray, correct: Int, total: Int, seconds: Int): Int = JSONObject(authorized("$project/rest/v1/rpc/skill_drill_finish",
        JSONObject().put("p_boxes", boxes).put("p_correct", correct).put("p_total", total).put("p_seconds", seconds))).optInt("xp")

    fun simpleRows() = JSONArray(authorized("$project/rest/v1/simple_practice_results" +
        "?select=id,activity_key,source,correct,total,time_seconds,practiced_on,created_at&student_id=eq.$studentId&order=created_at.desc&limit=200", null)).records()

    fun simpleSave(activity: String, source: String, correct: Int, total: Int, seconds: Int?, day: String) {
        authorized("$project/rest/v1/rpc/simple_practice_log", JSONObject().put("p_activity_key", activity).put("p_source", source)
            .put("p_correct", correct).put("p_total", total).put("p_time_seconds", seconds ?: JSONObject.NULL).put("p_practiced_on", day))
    }

    fun simpleDelete(id: String) {
        authorized("$project/rest/v1/rpc/simple_practice_delete", JSONObject().put("p_id", id))
    }

    fun cancelPrize(request: Long) {
        authorized("$project/rest/v1/rpc/reward_cancel", JSONObject().put("p_id", request))
    }

    fun saveAboutMe(motto: String, favourite: String) {
        authorized("$project/rest/v1/rpc/set_my_profile", JSONObject()
            .put("p_motto", motto.ifBlank { null } ?: JSONObject.NULL)
            .put("p_favourite", favourite.ifBlank { null } ?: JSONObject.NULL))
    }

    /** What the website's Progress page reads for its score sheet and attendance. */
    fun progress(): JSONObject {
        val rest = "$project/rest/v1/"
        fun rows(query: String) = JSONArray(authorized(rest + query, null))
        val today = indiaDay(System.currentTimeMillis())
        val from = indiaDay(System.currentTimeMillis() - 90L * 86_400_000)
        val attendance = authorized(rest + "rpc/attendance_summary",
            JSONObject().put("p_student", studentId).put("p_from", from).put("p_to", today)).trim()
        return JSONObject()
            .put("attendance", (if (attendance.startsWith("[")) JSONArray(attendance).optJSONObject(0)
                else attendance.takeIf { it.startsWith("{") }?.let(::JSONObject)) ?: JSONObject.NULL)
            .put("series", rows("round_series?select=id,name,sort_order,is_current&order=sort_order.asc"))
            .put("category_series", rows("category_series?select=series_id,category_id,sort_order&order=sort_order.asc"))
            .put("categories", rows("categories?select=id,name,sort_order,active&section=eq.round&order=sort_order.asc"))
            .put("rounds", rows("student_rounds?select=id,series_id,round_number,round_date,created_at" +
                "&student_id=eq.$studentId&order=round_number.desc&limit=200"))
            .put("results", rows("results?select=student_round_id,category_id,correct,total" +
                "&student_id=eq.$studentId&student_round_id=not.is.null&order=created_at.desc&limit=1000"))
            .put("today", today)
            // Charts and resources are extras: the score sheet still shows when one of these fails.
            .put("practice", runCatching { rows("results?select=category_id,correct,total,time_seconds,entry_date,created_at,practice_mode" +
                "&student_id=eq.$studentId&entry_date=gte.${daysBefore(today, 34)}&order=created_at.desc&limit=1000") }.getOrDefault(JSONArray()))
            .put("activities", runCatching { rows("categories?select=id,name") }.getOrDefault(JSONArray()))
            .put("resources", runCatching { rows("resources?select=title,url,topic,description&active=eq.true&order=sort_order.asc") }
                .getOrDefault(JSONArray()))
    }

    /** The student's own details (same fields as the website's Account page) and practice access. */
    fun account(): JSONObject {
        val rows = JSONArray(authorized("$project/rest/v1/profiles?id=eq.$studentId" +
            "&select=id,full_name,student_code,level,active,leaderboard_visible,created_at,avatar_path", null))
        val profile = rows.optJSONObject(0) ?: error("Your account details didn’t load. Try again.")
        require(profile.getString("id") == studentId)
        val access = runCatching { practiceAccess() }.getOrNull()
        return JSONObject().put("profile", profile).put("access", access ?: JSONObject.NULL).put("my_avatar", myAvatar() ?: JSONObject.NULL)
    }

    private fun weeklyBoard(url: String, body: JSONObject): String = try { authorized(url, body) } catch (e: ApiError) {
        throw IOException(if (e.status == 404) "Weekly test rankings aren’t ready on this server yet." else "Weekly test rankings didn’t load. Try again.")
    }

    /** The cartoon look this student wears, when they chose one in the shop over a photo. */
    fun myAvatar(): String? = runCatching {
        val style = JSONObject(authorized("$project/rest/v1/rpc/avatar_store_state", JSONObject().put("p_student", studentId)))
            .optJSONObject("style") ?: return@runCatching null
        style.field("token").takeIf { style.field("mode") == "avatar" && isLookToken(it) }
    }.getOrNull()

    /** True once the centre has a UPI payee set up (and the fee functions exist on this server). */
    private fun feesConfigured(): Boolean = runCatching { loadFees().getJSONObject("settings").opt("configured") == true }.getOrDefault(false)

    /** Fee settings for payers and this student's own payment claims. */
    fun fees(): JSONObject = try { loadFees() } catch (e: IOException) {
        // A missing fee function (an older server) or any other failure: say it plainly, never show the database text.
        throw IOException(if (e is ApiError && e.status == 404) "Fees aren’t set up for your centre yet." else "Your fees didn’t load. Check your internet and try again.")
    }

    private fun loadFees(): JSONObject {
        val rpc = "$project/rest/v1/rpc/"
        val raw = authorized(rpc + "fee_public_settings", JSONObject()).trim()
        val settings = if (raw.startsWith("[")) JSONArray(raw).optJSONObject(0) else JSONObject(raw)
        return JSONObject().put("settings", settings ?: JSONObject())
            .put("claims", JSONArray(authorized(rpc + "fee_my_claims", JSONObject())))
    }

    fun liveClasses() = JSONArray(authorized("$project/rest/v1/rpc/get_eligible_live_classes_for_student",
        JSONObject().put("p_student_id", studentId))).records()

    /** The student's XP and coins right now. */
    fun totals(): Totals {
        val xp = JSONObject(authorized("$project/rest/v1/rpc/my_xp_summary", JSONObject().put("p_student", studentId)))
        return Totals(xp.optInt("lifetime_xp", xp.optInt("total_xp")), shop("load", "").getJSONObject("coins").getInt("balance"))
    }

    /** Everything the home screen shows. The ~20 reads are independent, so they run side by side. */
    fun studentHome(early: (StudentHome) -> Unit = {}): StudentHome {
        val student = JSONObject().put("p_student", studentId)
        fun read(name: String, args: JSONObject = JSONObject()): String? = try {
            authorized("$project/rest/v1/rpc/$name", args)
        } catch (_: IOException) {
            null
        }
        val pool = java.util.concurrent.Executors.newFixedThreadPool(8)
        try {
            fun <T> later(block: () -> T): java.util.concurrent.Future<T> = pool.submit(java.util.concurrent.Callable { block() })
            val social = later { read("social_home") }
            val extras = later { read("my_store_extras") }
            val streakRaw = later { read("streak_for", student) }
            val xp = later { read("my_xp_summary", student) }
            val arena = later { read("arena_summary") }
            val todo = later { read("todo_for", student) }
            val rushOn = later { featureAllowed("rush_mode") }
            val rush = later { read("my_rush_bests") }
            val abacusOn = later { featureAllowed("virtual_abacus") }
            val challengeOn = later { featureAllowed("dash_daily_challenge") }
            val challenge = later { runCatching { JSONObject(authorized("$api/api/drill", JSONObject().put("action", "challenge_info"))) }.getOrNull() }
            val board = later { read("daily_challenge_board") }
            val classes = later { read("get_eligible_live_classes_for_student", student) }
            val tests = later { read("my_weekly_tests") }
            val feed = later { read("social_feed", classFeedArgs(1)) }
            val starsOn = later { featureAllowed("dash_stars") }
            val stars = later { read("star_of_month") }
            val streakEarly = runCatching { streakRaw.get()?.let { if (it.trimStart().startsWith("[")) JSONArray(it).optJSONObject(0) else JSONObject(it) } }.getOrNull()
            runCatching {
                early(StudentHome(xp.get()?.let { JSONObject(it) }, arena.get()?.let { JSONObject(it).optJSONObject("league") },
                    todo.get()?.let { JSONArray(it) }, null, null, streakEarly))
            }
            val level = social.get()?.let { runCatching { JSONObject(it).field("level") }.getOrNull() }
            val homework = later { try { homework(level) } catch (_: IOException) { null } }
            raceStyle = extras.get()?.let {
                val data = JSONObject(it)
                raceStyleFrom(data.optBoolean("enabled"), data.optJSONObject("extras"))
            } ?: RaceStyle()
            val streak = streakRaw.get()?.let {
                if (it.trimStart().startsWith("[")) JSONArray(it).optJSONObject(0) else JSONObject(it)
            }
            return StudentHome(
                xp.get()?.let { JSONObject(it) },
                arena.get()?.let { JSONObject(it).optJSONObject("league") },
                todo.get()?.let { JSONArray(it) },
                if (rushOn.get()) rush.get()?.let { JSONArray(it) } else null,
                level, streak, homework.get(),
                abacus = abacusOn.get(),
                challenge = if (challengeOn.get()) challenge.get() else null,
                challengeBoard = board.get()?.let { runCatching { JSONArray(it) }.getOrNull() },
                stars = if (starsOn.get()) stars.get()?.let { runCatching { JSONObject(it) }.getOrNull() }
                    ?.takeIf { (it.optJSONObject("month")?.optJSONArray("winners")?.length() ?: 0) +
                        (it.optJSONObject("week")?.optJSONArray("winners")?.length() ?: 0) > 0 } else null,
                classes = classes.get()?.let { runCatching { JSONArray(it).records() }.getOrNull() }.orEmpty(),
                tests = tests.get()?.let { runCatching { JSONArray(it).records() }.getOrNull() }.orEmpty(),
                myClass = myClassOn(feed.get(), social.get()),
                friendRequests = friendRequests(social.get())
            )
        } catch (e: java.util.concurrent.ExecutionException) {
            throw e.cause ?: e
        } finally {
            pool.shutdown()
        }
    }

    /** Owner's feature switches; if the check can't run, the feature stays on (same as the website). */
    fun featureAllowed(key: String): Boolean = try {
        authorized("$project/rest/v1/rpc/feature_allowed", JSONObject().put("p_key", key)).trim() != "false"
    } catch (_: IOException) { true }

    private fun classFeedArgs(limit: Int) =
        JSONObject().put("p_scope", "level").put("p_before", JSONObject.NULL).put("p_limit", limit)

    fun classFeed(): JSONObject = JSONObject(authorized("$project/rest/v1/rpc/social_feed", classFeedArgs(20)))
        .also { check(it.optBoolean("ok")) { "Class news is unavailable for this account." } }

    private fun social(name: String, args: JSONObject) {
        val reply = JSONObject(authorized("$project/rest/v1/rpc/$name", args))
        check(reply.optBoolean("ok")) {
            when (reply.optString("code")) {
                "SLOW_DOWN" -> "Slow down a little and try again soon."
                "DISABLED" -> "Your centre has switched this off."
                "UNAVAILABLE" -> "That classmate is not available."
                else -> "That didn’t go through. Try again."
            }
        }
    }

    fun react(item: String, reaction: String) =
        social("social_react", JSONObject().put("p_kind", "feed").put("p_target", item).put("p_reaction", reaction))

    fun report(classmate: String, item: String, reason: String, context: String = "feed_item") = social("social_report", JSONObject()
        .put("p_target", classmate).put("p_context", context).put("p_context_id", item).put("p_reason", reason))

    fun shareMoments(on: Boolean) = social("social_set_auto_post", JSONObject().put("p_on", on))

    fun hideMoment(id: Long, hidden: Boolean) = social("social_hide_item", JSONObject().put("p_id", id).put("p_hidden", hidden))

    fun block(classmate: String) = social("social_block", JSONObject().put("p_other", classmate))

    fun unblock(classmate: String) = social("social_unblock", JSONObject().put("p_other", classmate))

    fun unfriend(friend: String) = social("social_unfriend", JSONObject().put("p_other", friend))

    fun friends(): JSONObject {
        val home = JSONObject(authorized("$project/rest/v1/rpc/social_home", JSONObject()))
        check(home.optBoolean("ok")) { "Friends are unavailable for this account." }
        return home
    }

    fun changeFriendRequest(action: FriendAction, id: String) {
        val args = JSONObject().put(if (action == FriendAction.ADD) "p_to" else "p_id", id)
        if (action == FriendAction.ACCEPT || action == FriendAction.DECLINE) {
            args.put("p_accept", action == FriendAction.ACCEPT)
        }
        val reply = JSONObject(authorized("$project/rest/v1/rpc/${action.rpc}", args))
        check(reply.optBoolean("ok")) {
            when (reply.optString("code")) {
                "TOO_SOON", "SLOW_DOWN" -> "Please wait before sending another request."
                "TOO_MANY_PENDING" -> "You have too many pending requests."
                "DISABLED" -> "Your centre has turned off friend requests."
                else -> "Request unavailable. Reopen Friends to update the list."
            }
        }
    }

    /** This device's name in "Online now", so that a second phone keeps the student online. */
    private val device = "app-" + Integer.toHexString("${android.os.Build.MODEL}/${android.os.Build.ID}".hashCode())

    /** Says "I am here", at least every 45 seconds. Returns whether students on older apps still use the shared channel. */
    fun here(): Boolean = JSONObject(authorized("$project/rest/v1/rpc/duel_here",
        JSONObject().put("p_client", device).put("p_state", "here"))).optBoolean("old_app_lobby", true)

    fun left() { authorized("$project/rest/v1/rpc/duel_here", JSONObject().put("p_client", device).put("p_state", "left")) }

    fun onlinePage(skip: Int) = JSONObject(authorized("$project/rest/v1/rpc/duel_online",
        JSONObject().put("p_skip", skip).put("p_limit", 100)))

    fun onlineStatus(ids: Collection<String>) = JSONObject(authorized("$project/rest/v1/rpc/duel_online",
        JSONObject().put("p_ids", JSONArray(ids))))

    fun onlineCards(ids: Set<String>): List<JSONObject> = ids.chunked(300).flatMap { part ->
        val rows = JSONArray(authorized("$project/rest/v1/rpc/live_duel_online_players", JSONObject().put("p_ids", JSONArray(part))))
        List(rows.length()) { rows.getJSONObject(it) }
    }

    /** Friends and blocked students, by id. */
    fun circle(): Pair<Set<String>, Set<String>> {
        val social = try {
            JSONObject(authorized("$project/rest/v1/rpc/social_home", JSONObject()))
        } catch (e: ApiError) {
            // Older staging projects have the live lobby before the social module.
            if (e.status != 404 || e.message?.contains("social_home") != true) throw e
            JSONObject()
        }
        return social.optJSONArray("friends").playerIds() to social.optJSONArray("blocked").playerIds()
    }

    fun invite(opponent: String) = JSONObject(authorized("$api/api/drill",
        JSONObject().put("action", "live_invite").put("opponent_id", opponent)))

    fun respond(id: String, accept: Boolean?) {
        val action = if (accept == null) "live_duel_cancel" else "live_duel_respond"
        val args = JSONObject().put("p_duel", id).put("p_accept", accept)
        val reply = JSONObject(authorized("$project/rest/v1/rpc/$action", args))
        check(reply.optBoolean("ok")) { reply.optString("error", "This challenge has ended.") }
    }

    fun rematch(id: String) = JSONObject(authorized("$api/api/drill",
        JSONObject().put("action", "live_rematch").put("duel_id", id)))

    fun leaveQueue() {
        authorized("$project/rest/v1/rpc/live_duel_leave_queue", JSONObject())
    }

    fun liveState(id: String) = JSONObject(authorized("$project/rest/v1/rpc/live_duel_state",
        JSONObject().put("p_duel", id)))

    fun liveAnswer(id: String, index: Int, answer: String) = JSONObject(authorized(
        "$project/rest/v1/rpc/live_duel_answer",
        JSONObject().put("p_duel", id).put("p_index", index).put("p_answer", answer)))

    fun inbox(): List<JSONObject> {
        val rows = JSONArray(authorized("$project/rest/v1/rpc/my_duels", JSONObject()))
        return List(rows.length()) { rows.getJSONObject(it) }
    }

    fun challengeOptions() = JSONObject(authorized("$project/rest/v1/rpc/duel_options", JSONObject()))

    fun createChallenge(opponent: String, category: String, seconds: Int): String {
        val body = JSONObject().put("action", "duel_create").put("opponent_id", opponent)
            .put("category_id", category).put("seconds", seconds)
        return JSONObject(authorized("$api/api/drill", body)).getString("duel_id")
    }

    fun start(id: String) = JSONObject(authorized("$api/api/drill",
        JSONObject().put("action", "start").put("kind", "basics").put("duel_id", id)))

    fun submit(id: String, answers: List<String>, seconds: Int) = JSONObject(authorized("$api/api/drill",
        JSONObject().put("action", "submit").put("session_id", id)
            .put("answers", JSONArray(answers)).put("duration_seconds", seconds)))
}

internal fun fallbackLoginEmail(typed: String): String =
    typed.trim().lowercase().let { if ('@' in it) it else "$it@trendz.local" }

/** Reads login_email_for's JSON string reply; only accepts a @trendz.local address. */
internal fun mappedLoginEmail(raw: String?): String? {
    val text = raw?.trim().orEmpty()
    if (text.length < 2 || !text.startsWith('"')) return null
    val email = runCatching { org.json.JSONArray("[$text]").getString(0) }.getOrNull()?.lowercase() ?: return null
    return email.takeIf { it.endsWith("@trendz.local") && it.length > "@trendz.local".length }
}

/** Shown when either half is on, as on the website. */
internal fun myClassOn(feed: String?, home: String?): Boolean {
    fun read(raw: String?) = raw?.let { runCatching { JSONObject(it) }.getOrNull() }?.takeIf { it.optBoolean("ok") }
    return read(feed)?.optBoolean("enabled") == true || read(home)?.optJSONObject("enabled")?.optBoolean("friends") == true
}

/** Requests waiting for this student's answer. */
internal fun friendRequests(home: String?): Int =
    home?.let { runCatching { JSONObject(it).optJSONArray("requests")?.records() }.getOrNull() }.orEmpty()
        .count { FriendAction.ACCEPT in it.friendActions() }
