package com.example.staging

import android.app.Application
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ui.theme.TrendzTrackerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject

class StagingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Every page is dark, so the clock and battery are always light.
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        GameSounds.warmUp(this)
        setContent { TrendzTrackerTheme { StagingDuels() } }
    }
}

class StagingModel(app: Application) : AndroidViewModel(app) {
    private val checkpoint = DuelCheckpoint(app)
    private var service = DuelService(checkpoint::saveSession)
    var resultRow by mutableStateOf<JSONObject?>(null)
        private set
    private val bootCount = Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, -1)
    private var playFromWall = 0L
    var signedIn by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf("")
        private set
    var inbox by mutableStateOf(emptyList<JSONObject>())
        private set
    var selected by mutableStateOf<JSONObject?>(null)
    var round by mutableStateOf<JSONObject?>(null)
        private set
    var result by mutableStateOf("")
        private set
    var input by mutableStateOf("")
        private set
    val answers = mutableStateListOf<String>()
    var remaining by mutableIntStateOf(0)
        private set
    private var playFrom = 0L
    private var finalSeconds: Int? = null

    // Serialize session refreshes and sign-out with foreground actions.
    private val requests = Mutex()
    private fun task(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = ""
        viewModelScope.launch {
            try { requests.withLock { block() } }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = friendlyError(e) }
            finally {
                busy = false
                // A tab tapped while this was running opens now: the latest tap wins.
                pendingTab?.let { pendingTab = null; switchTab(it) }
            }
        }
    }

    init {
        task {
            val refresh = checkpoint.refreshToken() ?: return@task
            withContext(Dispatchers.IO) { service.restore(refresh) }
            enterInbox()
        }
    }

    private fun saveRound() {
        val active = round ?: return
        checkpoint.save(service.studentId, JSONObject()
            .put("round", active).put("invitation", selected)
            .put("answers", JSONArray(answers)).put("input", input)
            .put("bootCount", bootCount).put("playFrom", playFrom)
            .put("playFromWall", playFromWall).put("finalSeconds", finalSeconds))
    }

    private suspend fun enterInbox() {
        signedIn = true
        val saved = checkpoint.read(service.studentId)
        if (saved != null) {
            selected = saved.getJSONObject("invitation")
            val recorded = saved.getJSONArray("answers")
            answers.clear()
            repeat(recorded.length()) { answers.add(recorded.getString(it)) }
            input = saved.getString("input")
            playFromWall = saved.getLong("playFromWall")
            playFrom = if (bootCount >= 0 && saved.optInt("bootCount", -1) == bootCount) {
                saved.getLong("playFrom")
            } else {
                SystemClock.elapsedRealtime() + (playFromWall - System.currentTimeMillis())
            }
            finalSeconds = if (saved.has("finalSeconds")) saved.getInt("finalSeconds") else null
            round = saved.getJSONObject("round")
        }
        loadInbox()
        loadCoins()
        val row = inbox.firstOrNull { it.optString("id") == selected?.optString("id") }
        if (saved != null && row != null) {
            if (row.optBoolean("my_done")) complete(describe(row), row)
            else if (row.optString("status") != "open") complete("This duel has ended.", row)
        }
        if (round != null && SystemClock.elapsedRealtime() - playFrom >
            (requireNotNull(round).getInt("time_limit_seconds") + 30L) * 1000L) {
            complete("The submission window has closed. Check your Duel inbox for the final status.", row)
        }
    }

    fun typeAnswer(value: String) {
        if (ready() && !busy && value.length <= 16) {
            input = value
            saveRound()
        }
    }

    fun viewResult(row: JSONObject) {
        resultRow = row
        result = describe(row)
    }

    private fun complete(message: String, row: JSONObject?) {
        checkpoint.clear(service.studentId)
        resultRow = row
        result = message
        selected = null
        round = null
    }

    fun login(id: String, password: String) = task {
        withContext(Dispatchers.IO) { service.login(id, password) }
        enterInbox()
    }

    private suspend fun loadInbox() {
        inbox = withContext(Dispatchers.IO) { service.inbox() }
    }

    internal var live by mutableStateOf<LiveRace?>(null)
        private set
    internal var dashboard by mutableStateOf<StudentHome?>(null)
        private set
    internal var playerTab by mutableStateOf<PlayerTab?>(null)
        private set

    internal var island by mutableStateOf<JSONObject?>(null)
        private set
    internal var expedition by mutableStateOf<JourneyRun?>(null)
        private set
    internal var journeyResult by mutableStateOf<JSONObject?>(null)
        private set

    internal fun journey(kind: String? = null) = task {
        val data = withContext(Dispatchers.IO) { service.world(kind) }
        island = data
        expedition = null
        journeyResult = null
        playerPage(PlayerTab.Journey)
    }

    internal fun startJourney(kind: String) = task {
        if (expedition != null) return@task
        val body = JSONObject().put("action", "journey_start").put("kind", kind)
        expedition = JourneyRun(withContext(Dispatchers.IO) { service.journeyRound(body) }.put("kind", kind))
        openPurse()
    }

    internal fun finishJourney(run: JourneyRun) = task {
        if (expedition !== run) return@task
        val body = run.submission()
        journeyResult = withContext(Dispatchers.IO) { service.journeyRound(body) }
        expedition = null
        countPurse()
    }

    internal fun leaveJourney() {
        if (busy) return
        expedition = null
        journeyResult = null
        island = null
        playerPage(null)
    }

    /** A level-up or streak moment waiting to be shown over the home screen. */
    internal var celebration by mutableStateOf<Celebration?>(null)
        private set

    internal fun dismissCelebration() { celebration = null }

    private var homeLoadedAt = 0L
    private var homeLoading: kotlinx.coroutines.Deferred<Unit>? = null

    private fun showDashboard(next: StudentHome) {
        celebration = celebrationFor(dashboard, next) ?: celebration
        dashboard = next
        homeLoadedAt = SystemClock.elapsedRealtime()
    }

    /** Latest coin balance seen from the store or rewards; shown on the Play banner. */
    internal var coins by mutableStateOf<Int?>(null)
        private set

    internal fun noteCoins(state: JSONObject?) {
        state?.optJSONObject("coins")?.let { if (it.has("balance")) coins = it.optInt("balance") }
        state?.let { if (it.has("balance") && !it.has("coins")) coins = it.optInt("balance") }
    }

    private suspend fun loadCoins() {
        val state = runCatching { withContext(Dispatchers.IO) { service.shop("load", "") } }.getOrNull()
        noteCoins(state)
    }

    /** Bottom-bar navigation between the five top-level places. */
    private var pendingTab: GameTab? = null

    internal fun switchTab(tab: GameTab) {
        if (busy) { pendingTab = tab; return }
        error = ""
        showInbox = false
        mainHomework = null
        arena = null
        training = null
        mainMenu = null
        expedition = null
        journeyResult = null
        island = null
        playerPage(null)
        when (tab) {
            GameTab.Play -> task { loadCoins() }
            GameTab.Arena -> openArena()
            GameTab.Journey -> journey()
            GameTab.Rewards -> openRewards()
            GameTab.Me -> playerPage(PlayerTab.Profile)
        }
    }

    /** Jumps to a page from the top bar, leaving whichever tab was open. */
    internal fun openPage(tab: PlayerTab) {
        if (busy) return
        showInbox = false
        mainHomework = null
        arena = null
        training = null
        mainMenu = null
        island = null
        playerPage(tab)
    }

    internal fun playerPage(tab: PlayerTab?) {
        error = ""
        playerTab = tab
    }

    internal var rewards by mutableStateOf<JSONObject?>(null)
        private set
    internal var reveal by mutableStateOf<JSONObject?>(null)
        private set

    internal fun openRewards() = task {
        rewards = withContext(Dispatchers.IO) { service.shop("load", "") }
        noteCoins(rewards)
        playerPage(PlayerTab.Rewards)
    }

    internal fun claimChest(kind: String) = task {
        val chest = rewards?.getJSONObject("chests")?.getJSONObject(kind) ?: return@task
        val period = chest.claimPeriod() ?: return@task
        if (reveal != null) return@task
        reveal = withContext(Dispatchers.IO) { service.claimChest(kind, period) }
        rewards = null
        rewards = withContext(Dispatchers.IO) { service.shop("load", "") }
        noteCoins(rewards)
    }

    internal fun dismissReward() { reveal = null }

    internal suspend fun report(month: String?) = requests.withLock {
        withContext(Dispatchers.IO) { service.monthlyReport(month) }
    }

    internal suspend fun shop(action: String, value: String = "") = requests.withLock {
        withContext(Dispatchers.IO) { service.shop(action, value) }.also { noteCoins(it) }
    }

    internal suspend fun account() = requests.withLock { withContext(Dispatchers.IO) { service.account() } }
    internal suspend fun fees() = requests.withLock { withContext(Dispatchers.IO) { service.fees() } }
    internal suspend fun liveClasses() = requests.withLock { withContext(Dispatchers.IO) { service.liveClasses() } }

    /** A website page shown inside the app with this student's session (live class room and so on). */
    internal var site by mutableStateOf<SiteVisit?>(null)
        private set

    internal fun openSite(title: String, path: String) = task {
        site = SiteVisit(title, path, withContext(Dispatchers.IO) { service.siteSession() })
    }

    internal fun closeSite() {
        site = null
        // A daily challenge or a game played on the page may have changed XP and missions.
        viewModelScope.launch { runCatching { refreshDashboard(force = true) } }
    }

    internal suspend fun saveAboutMe(motto: String, favourite: String) =
        requests.withLock { withContext(Dispatchers.IO) { service.saveAboutMe(motto, favourite) } }

    internal suspend fun prizeShop() = requests.withLock { withContext(Dispatchers.IO) { service.prizeShop() } }

    /** Asks or cancels, then reads the shop again so balances and stock are the server's own. */
    internal suspend fun requestPrize(item: Long) =
        requests.withLock { withContext(Dispatchers.IO) { service.requestPrize(item); service.prizeShop() } }

    internal suspend fun cancelPrize(request: Long) =
        requests.withLock { withContext(Dispatchers.IO) { service.cancelPrize(request); service.prizeShop() } }

    internal suspend fun progress() = requests.withLock { withContext(Dispatchers.IO) { service.progress() } }

    internal suspend fun playerData(tab: PlayerTab, board: String, period: String) = requests.withLock {
        withContext(Dispatchers.IO) { service.playerData(tab, board, period) }
    }

    var showInbox by mutableStateOf(false)
    internal var rush by mutableStateOf<RushSprint?>(null)
        private set

    internal var arena by mutableStateOf<List<PracticeMode>?>(null)
        private set
    internal var practice by mutableStateOf<Pair<PracticeMode, JSONObject>?>(null)
        private set

    internal var arenaSite by mutableStateOf<List<SiteGame>>(emptyList())
        private set

    /** The teacher's practice rules, read with the Arena; the native games offer only what they allow. */
    internal var practiceRules by mutableStateOf<JSONObject?>(null)
        private set

    /** True while a timed game on a page is running, so the bottom bar stays out of the way. */
    internal var drilling by mutableStateOf(false)

    internal suspend fun <T> call(work: DuelService.() -> T): T = requests.withLock { withContext(Dispatchers.IO) { service.work() } }

    /** Every answered sum feeds the weak-spot drill; a lost log never interrupts practice. */
    internal fun logSkills(source: String, answers: List<SkillAnswer>) {
        if (answers.isEmpty()) return
        val rows = org.json.JSONArray()
        answers.take(300).forEach { rows.put(JSONObject().put("k", it.key).put("c", it.correct).put("ms", it.ms ?: JSONObject.NULL)) }
        viewModelScope.launch { runCatching { call { skillLog(source, rows) } } }
    }

    fun openArena() = task {
        val access = withContext(Dispatchers.IO) { service.practiceAccess() }
        practiceRules = access.optJSONObject("settings")
        arenaSite = withContext(Dispatchers.IO) {
            val events = LiveEvent.entries.filter { service.featureAllowed(it.flag) }
            liveEvents = events
            siteGames(access, service.featureAllowed("oral_rounds"), events.isNotEmpty(), service.featureAllowed("leagues"))
        }
        arena = practiceModes(access)
    }

    internal fun practice(mode: PracticeMode) = task {
        practice = mode to withContext(Dispatchers.IO) { service.practiceSession(mode) }
    }

    internal var mainMenu by mutableStateOf<MainMenu?>(null)
        private set
    internal var mainRun by mutableStateOf<MainRun?>(null)
        private set

    fun openMain() = task {
        mainMenu = withContext(Dispatchers.IO) { service.mainMenu() }
        mainRun = null
    }

    fun closeMain() {
        if (busy || mainRun?.running == true) return
        if (arena?.isEmpty() == true) arena = null
        mainMenu = null
        mainRun = null
        error = ""
    }

    internal fun beginMain(key: String?, existing: String? = null) = task {
        val menu = mainMenu ?: return@task
        val id = existing ?: withContext(Dispatchers.IO) {
            service.mainRound(menu.create(key)).getJSONObject("attempt").getString("id")
        }
        menu.pendingId = id
        val row = withContext(Dispatchers.IO) {
            service.mainRound(JSONObject().put("action", "resume").put("attempt_id", id)
                .put("confirm_takeover", false)).getJSONObject("attempt")
        }
        mainRun = MainRun(row)
        menu.pendingId = null
        menu.requestId = java.util.UUID.randomUUID().toString()
    }

    internal fun updateMain(action: String) {
        val run = mainRun ?: return
        if (!run.running || run.sending) return
        run.sending = true
        if (action == "pause" || action == "submit") run.hidden = true
        val body = run.request(action)
        viewModelScope.launch {
            try {
                val response = requests.withLock { withContext(Dispatchers.IO) { service.mainRound(body) } }
                if (mainRun !== run) return@launch
                run.receive(response.getJSONObject("attempt"), body)
                error = ""
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                run.hidden = true
                run.failed = action
                error = friendlyError(e)
            } finally {
                run.sending = false
                if (mainRun === run && run.running && run.hidden && run.failed == null) updateMain("pause")
            }
        }
    }

    internal var training by mutableStateOf<TrainingOptions?>(null)
        private set
    internal var trainingRun by mutableStateOf<TrainingRun?>(null)
        private set

    internal var mainHomework by mutableStateOf<String?>(null)
        private set

    internal fun startAssignment(item: Assignment) = task {
        val mode = requireNotNull(item.mode)
        if (mode == PracticeMode.Main) {
            if (item.homework) {
                val session = withContext(Dispatchers.IO) { service.practiceSession(mode) }
                mainHomework = java.util.UUID.fromString(item.id).toString()
                practice = mode to session
            } else {
                mainMenu = withContext(Dispatchers.IO) { service.mainMenu() }
                arena = emptyList()
            }
            return@task
        }
        val config = withContext(Dispatchers.IO) { service.assignmentConfig(item) }
        val data = withContext(Dispatchers.IO) { service.beginTraining(config) }
        trainingRun = TrainingRun(config, data, SystemClock.elapsedRealtime())
        training = TrainingOptions(mode, emptyMap())
        arena = emptyList()
        openPurse()
    }

    /** Goes from a finished mission straight to the next one. */
    internal fun startNext(item: Assignment) {
        if (busy) return
        backTraining()
        startAssignment(item)
    }

    internal fun submitPaper(item: Assignment) = task {
        require(item.paper)
        withContext(Dispatchers.IO) { service.creditHomework(item.credit()) }
        showDashboard(withContext(Dispatchers.IO) { service.studentHome() })
    }

    /** From a Journey stage straight to the game it needs, with the Arena underneath for Back. */
    internal fun playStage(kind: String) {
        if (busy) return
        if (kind == "oral") { startJourney("oral"); return }
        switchTab(GameTab.Arena)
        val mode = when (kind) {
            "basics" -> PracticeMode.Basics
            "flash" -> PracticeMode.Flash
            "memoriad" -> PracticeMode.Memory
            "rounds", "excel" -> PracticeMode.Main
            else -> null
        } ?: return
        viewModelScope.launch {
            snapshotFlow { busy }.first { !it }
            if (arena?.contains(mode) == true) { if (mode == PracticeMode.Main) openMain() else configureTraining(mode) }
        }
    }

    internal fun configureTraining(mode: PracticeMode) = task {
        training = withContext(Dispatchers.IO) { service.trainingOptions(mode) }
    }

    internal fun startTraining(config: TrainingConfig) = task {
        if (trainingRun != null || training?.choices?.containsKey(config.key) != true) return@task
        val data = withContext(Dispatchers.IO) { service.beginTraining(config) }
        trainingRun = TrainingRun(config, data, SystemClock.elapsedRealtime())
        openPurse()
    }

    /** The one-try daily challenge: an ordinary timed round the server marks as today's challenge. */
    internal fun startChallenge(categoryId: String) = task {
        if (trainingRun != null) return@task
        val config = TrainingConfig(flash = false, key = categoryId, seconds = 60, challenge = true)
        val data = withContext(Dispatchers.IO) { service.beginTraining(config) }
        trainingRun = TrainingRun(config, data, SystemClock.elapsedRealtime())
        training = TrainingOptions(PracticeMode.Basics, emptyMap())
        arena = emptyList()
        openPurse()
    }

    /** Starts a fresh round with the same settings. */
    internal fun replayTraining() = task {
        val old = trainingRun ?: return@task
        val data = withContext(Dispatchers.IO) { service.beginTraining(old.config) }
        trainingRun = TrainingRun(old.config, data, SystemClock.elapsedRealtime())
        openPurse()
    }

    internal var tests by mutableStateOf(emptyList<JSONObject>())
        private set
    internal var weeklyHistory by mutableStateOf<JSONObject?>(null)
        private set

    internal fun loadWeekly(id: String? = null, newPractice: Boolean = false) = task {
        val rows = withContext(Dispatchers.IO) {
            if (newPractice) service.weekly(JSONObject().put("action", "practice_begin").put("test_id", requireNotNull(id)))
            service.weeklyList()
        }
        val history = if (id == null) null else withContext(Dispatchers.IO) { service.weeklyHistory(id) }
        tests = rows
        weeklyHistory = history
        trainingRun = null
        playerPage(PlayerTab.Weekly)
    }

    internal fun startWeekly(body: JSONObject) = task {
        if (trainingRun != null) return@task
        val data = withContext(Dispatchers.IO) { service.weekly(body) }
        trainingRun = weeklyRun(data, SystemClock.elapsedRealtime())
    }

    fun finishTraining() = task {
        val run = trainingRun ?: return@task
        if (run.result != null || !run.freeze(SystemClock.elapsedRealtime())) return@task
        if (playerTab == PlayerTab.Weekly) {
            run.result = withContext(Dispatchers.IO) { service.weekly(run.weeklyAnswers()) }
            return@task
        }
        run.result = withContext(Dispatchers.IO) { service.saveTraining(run) }
        try { creditRun(run) } finally { countPurse() }
    }

    private suspend fun creditRun(run: TrainingRun) {
        val item = run.config.assignment ?: return
        val result = run.result ?: return
        if (!item.homework || run.credited || result.opt("saved") == false) return
        val payload = item.credit(run.data.getString("session_id"), result.field("result_id").ifBlank { null })
        withContext(Dispatchers.IO) { service.creditHomework(payload) }
        run.credited = true
    }

    fun retryCredit() = task {
        trainingRun?.let { creditRun(it) }
    }

    fun backTraining() {
        if (busy) return
        error = ""
        if (trainingRun?.config?.challenge == true) {
            trainingRun = null
            training = null
            arena = null
            // Home shows today's score and no second try.
            task { showDashboard(withContext(Dispatchers.IO) { service.studentHome() }) }
            return
        }
        if (trainingRun?.config?.assignment != null) {
            training = null
            arena = null
        }
        if (trainingRun != null) trainingRun = null else training = null
    }

    fun closePractice() {
        if (busy) return
        error = ""
        mainHomework = null
        if (practice != null) practice = null else arena = null
    }

    var showRushSetup by mutableStateOf(false)
        private set

    fun openRush() { showRushSetup = true }

    internal suspend fun rushBoard(config: RushConfig, period: String) = requests.withLock {
        withContext(Dispatchers.IO) { service.rushBoard(config, period) }
    }

    internal fun startRush(config: RushConfig) = task {
        if (rush != null) return@task
        val start = withContext(Dispatchers.IO) { service.startRush(config) }
        rush = RushSprint(start, SystemClock.elapsedRealtime())
        openPurse()
    }

    fun finishRush() = task {
        val run = rush ?: return@task
        if (run.result != null) return@task
        run.ended = true
        run.result = withContext(Dispatchers.IO) { service.submitRush(run) }
        countPurse()
    }

    fun leaveRush() {
        if (busy) return
        rush = null
        showRushSetup = false
        error = ""
    }

    internal var notices by mutableStateOf(emptyList<JSONObject>())
        private set
    internal var noticeError by mutableStateOf(false)
        private set
    internal var linkedDetail by mutableStateOf<String?>(null)
    private suspend fun syncNotices() {
        try {
            notices = withContext(Dispatchers.IO) { service.notices() }
            noticeError = false
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { noticeError = true }
    }

    internal fun openNotices() = task {
        linkedDetail = null
        playerPage(PlayerTab.Notices)
        syncNotices()
    }

    internal fun acknowledge(row: JSONObject) = task {
        withContext(Dispatchers.IO) { service.acknowledge(row) }
        notices = notices.mapNotNull {
            if (it !== row) it else if (row.isMessage()) JSONObject(row.toString()).put("read_at", "read") else null
        }
    }

    internal fun showLinked(row: JSONObject) = task {
        linkedDetail = try { withContext(Dispatchers.IO) { service.linkedScore(row) } }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { "Couldn’t open this record. Refresh the inbox and try again." }
    }

    /** What the last round really added, read back from the server. Null until it is known. */
    internal var gain by mutableStateOf<RoundGain?>(null)
        private set
    /** True while the totals are being read after a round. */
    internal var counting by mutableStateOf(false)
        private set
    private var purse: Purse? = null

    /** Notes the student's XP and coins while a round counts down. */
    private fun openPurse() {
        val account = service
        val mine = Purse()
        purse = mine
        gain = null
        counting = false
        viewModelScope.launch {
            requests.withLock {
                if (purse === mine && account === service) mine.before = withContext(Dispatchers.IO) { readTotals(account) }
            }
        }
    }

    /** Reads the totals again after a saved round. It never holds up the result page. */
    private fun countPurse() {
        val account = service
        val mine = purse ?: return
        counting = true
        viewModelScope.launch {
            try { requests.withLock {
                if (purse !== mine || account !== service) return@withLock
                val before = mine.before
                val (next, after) = withContext(Dispatchers.IO) {
                    runCatching { account.studentHome() }.getOrNull() to readTotals(account)
                }
                if (purse !== mine || account !== service) return@withLock
                if (before != null && after != null) gain = RoundGain((after.xp - before.xp).coerceAtLeast(0), (after.coins - before.coins).coerceAtLeast(0))
                after?.let { coins = it.coins }
                next?.let { showDashboard(it) }
            } } finally { if (purse === mine) counting = false }
        }
    }

    private fun readTotals(account: DuelService): Totals? = runCatching { account.totals() }.getOrNull()

    /**
     * Reloads the home data. It runs in the model's own scope, so leaving the Play tab mid-load keeps the result,
     * and outside the request lock, so tabs and games don't wait for it. A load that just finished, or one already
     * running, is reused instead of starting another.
     */
    internal suspend fun refreshDashboard(force: Boolean = false) {
        if (!force && SystemClock.elapsedRealtime() - homeLoadedAt < 15_000 && dashboard != null) return
        val running = homeLoading?.takeIf { it.isActive }
        if (running != null) { running.await(); return }
        val account = service
        if (!watchDuels || social != null || showInbox) return
        val load = viewModelScope.async {
            try {
                // On the very first load, XP and missions show as soon as they arrive; the rest fills in after.
                val updated = withContext(Dispatchers.IO) {
                    account.studentHome { early ->
                        viewModelScope.launch { if (dashboard == null && account === service && signedIn) dashboard = early.copy(partial = true) }
                    }
                }
                if (account === service && signedIn) showDashboard(updated)
                requests.withLock { if (account === service) syncNotices() }
            } finally { homeLoading = null }
        }
        homeLoading = load
        load.await()
    }
    var lobby by mutableStateOf<JSONObject?>(null)
        private set
    var online by mutableStateOf(emptyList<JSONObject>())
        private set
    var presenceReady by mutableStateOf(false)
        private set
    var lobbyOffline by mutableStateOf(false)
        private set
    var social by mutableStateOf<JSONObject?>(null)
        private set
    var presentIds by mutableStateOf(emptySet<String>())
        private set

    private suspend fun loadFriends(refresh: Boolean = false) {
        val latest = withContext(Dispatchers.IO) { service.friends() }
        if (refresh && (social == null || busy)) return
        social = latest
        val friendIds = latest.optJSONArray("friends").playerIds()
        val blocked = latest.optJSONArray("blocked").playerIds()
        online = online.filterNot { it.getString("id") in blocked }.map {
            JSONObject(it.toString()).put("friend", it.getString("id") in friendIds)
        }
    }

    /** True when Friends was opened from "My class", which starts on the class news. */
    var classFirst by mutableStateOf(false)
        private set

    fun openFriends() = task { classFirst = false; loadFriends() }
    fun openClass() = task { classFirst = true; loadFriends() }

    internal suspend fun classFeed() = requests.withLock { withContext(Dispatchers.IO) { service.classFeed() } }
    internal suspend fun react(item: String, reaction: String) =
        requests.withLock { withContext(Dispatchers.IO) { service.react(item, reaction) } }
    internal suspend fun reportClassmate(classmate: String, item: String, reason: String) =
        requests.withLock { withContext(Dispatchers.IO) { service.report(classmate, item, reason) } }
    internal suspend fun blockClassmate(classmate: String) =
        requests.withLock { withContext(Dispatchers.IO) { service.block(classmate) }; loadFriends() }
    fun closeFriends() {
        if (busy) return
        social = null
        error = ""
    }

    fun unfriend(id: String) = task {
        withContext(Dispatchers.IO) { service.unfriend(id) }
        loadFriends()
    }

    fun block(id: String) = task {
        withContext(Dispatchers.IO) { service.block(id) }
        loadFriends()
    }

    fun unblock(id: String) = task {
        withContext(Dispatchers.IO) { service.unblock(id) }
        loadFriends()
    }

    /** A classmate's or your own uploaded photo. Reads run side by side, so a list of faces doesn't queue. */
    internal suspend fun photo(path: String): ByteArray = withContext(Dispatchers.IO) { service.photo(path) }

    fun shareMoments(on: Boolean) = task {
        withContext(Dispatchers.IO) { service.shareMoments(on) }
        loadFriends()
    }

    fun hideMoment(id: Long, hidden: Boolean) = task {
        withContext(Dispatchers.IO) { service.hideMoment(id, hidden) }
        loadFriends()
    }

    fun friendAction(action: FriendAction, id: String) = task {
        withContext(Dispatchers.IO) { service.changeFriendRequest(action, id) }
        loadFriends()
    }

    var onlineCount by mutableStateOf(0)
        private set
    var moreOnline by mutableStateOf(false)
        private set
    /** Challenges reach the app by message while this is on, so the lobby needs few checks. */
    internal var lobbyLive = false
        private set
    private var onlineNow: OnlinePlayers? = null
    private var circle = emptySet<String>() to emptySet<String>()

    private fun showOnline(from: OnlinePlayers) {
        val (friends, blocked) = circle
        online = from.list().filterNot { it.getString("id") in blocked }
            .map { JSONObject(it.toString()).put("friend", it.getString("id") in friends) }
            .sortedByDescending { it.optBoolean("friend") }
        onlineCount = maxOf(online.size, from.count() - from.ids().count { it in blocked })
        moreOnline = from.more
    }

    fun showMoreOnline() = task {
        val from = onlineNow ?: return@task
        val page = withContext(Dispatchers.IO) { service.onlinePage(from.shown) }
        if (from !== onlineNow) return@task
        from.load(page, next = true)
        showOnline(from)
    }

    /** Keeps this student in "Online now" and the list fresh, for as long as a duel screen is open. */
    internal suspend fun trackPlayers() {
        val account = service
        try {
            while (account === service && signedIn) {
                try { followLobby(account) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { /* Rejoin with the current sign-in after the lobby reconnects. */ }
                finally {
                    lobbyLive = false
                    if (account === service) {
                        onlineNow = null
                        presentIds = emptySet()
                        online = emptyList()
                        onlineCount = 0
                        moreOnline = false
                        presenceReady = false
                    }
                }
                delay(5000)
            }
        } finally {
            // Leaving the duel screens, or the app, shows at once.
            withContext(NonCancellable + Dispatchers.IO) { runCatching { account.left() } }
        }
    }

    private suspend fun followLobby(account: DuelService) = coroutineScope {
        val olderApps = withContext(Dispatchers.IO) { account.here() }
        val list = OnlinePlayers(account.studentId)
        var older = emptySet<String>()
        var friendsHere = emptySet<String>()
        suspend fun <T> ask(read: DuelService.() -> T) = withContext(Dispatchers.IO) { account.read() }
        fun show() {
            if (account !== service || !presenceReady) return
            presentIds = friendsHere + list.ids() + older
            showOnline(list)
        }
        suspend fun readAll() {
            val known = ask { circle() }
            val page = ask { onlinePage(0) }
            val status = if (known.first.isEmpty()) JSONObject() else ask { onlineStatus(known.first) }
            if (account !== service) return
            circle = known
            friendsHere = status.optJSONArray("online_ids").ids().toSet()
            list.load(page)
            val further = friendsHere - list.ids()
            if (further.isNotEmpty()) list.add(ask { onlineCards(further) })
            onlineNow = list
            presenceReady = true
            show()
        }
        val beat = launch {
            while (true) {
                delay(20_000)
                try {
                    ask { here() }
                    if (!presenceReady) continue
                    val friends = circle.first
                    val asked = (friends + list.ids()).take(500)
                    val status = ask { onlineStatus(asked) }
                    friendsHere = friends intersect status.optJSONArray("online_ids").ids().toSet()
                    list.check(asked, status)
                    show()
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { /* The next beat tries again; the server waits 75 seconds. */ }
            }
        }
        account.lobbyEvents(olderApps).collect { event ->
            when (event) {
                LobbyEvent.Ready -> { lobbyLive = true; readAll() }
                LobbyEvent.Challenge -> launch { updateLobby() }
                is LobbyEvent.OlderApps -> {
                    older = event.ids
                    val missing = list.missingOlder(event.ids)
                    list.older(event.ids, if (missing.isEmpty()) emptyList() else ask { onlineCards(missing) })
                    show()
                }
                is LobbyEvent.Online -> if (presenceReady) {
                    friendsHere = friendsHere + (circle.first intersect event.message.optJSONArray("on").ids().toSet()) -
                        event.message.optJSONArray("off").ids().toSet()
                    val fresh = list.update(event.message)
                    if (fresh == null) {
                        // A rush: not every phone asks at the same moment.
                        delay(Random.nextLong(500, 5000))
                        readAll()
                    } else {
                        val wanted = fresh + (friendsHere - list.ids())
                        if (wanted.isNotEmpty()) list.add(ask { onlineCards(wanted) })
                        show()
                    }
                }
            }
        }
        beat.cancel()
    }

    internal suspend fun updateLobby() {
        if (busy || !watchDuels) return
        requests.withLock {
            if (busy || !watchDuels) return
            val next = try {
                withContext(Dispatchers.IO) { service.lobby() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                lobbyOffline = true
                return
            }
            if (busy || !watchDuels) return
            lobbyOffline = false
            val pending = lobby?.optJSONArray("sent")?.optJSONObject(0)?.optString("id")
            lobby = next
            if (pending != null && pending == next.optString("active")) enterLive(pending)
        }
    }

    internal var liveEvents by mutableStateOf<List<LiveEvent>>(emptyList())
    internal var eventTab by mutableStateOf<LiveEvent?>(null)
    internal var openTournament by mutableStateOf<String?>(null)
    internal var royale by mutableStateOf<RoyaleGame?>(null)
        private set
    internal var autoOpened = ""
    internal val enteredDuels = mutableSetOf<String>()
    internal val leftRoyales = mutableSetOf<String>()

    /** Where Back goes after a race that was started from a page. */
    private var raceReturn: PlayerTab? = null

    private fun raceFromEvents(id: String) {
        raceReturn = PlayerTab.Events
        showInbox = false
        arena = null
        training = null
        mainMenu = null
        playerTab = null
        enterLive(id)
    }

    internal fun raceGhost(target: String) = task {
        raceFromEvents(withContext(Dispatchers.IO) { service.ghostRace(target) })
    }

    internal fun enterTournamentDuel(id: String) {
        if (id.isBlank() || live != null) return
        enteredDuels += id
        raceFromEvents(id)
    }

    internal fun openRoyale(id: String) {
        leftRoyales -= id
        royale = RoyaleGame(id, this)
    }

    internal fun joinRoyale(again: Boolean = false) = task {
        if (again) royale?.let { leftRoyales += it.id }
        openRoyale(withContext(Dispatchers.IO) { service.royaleJoin() })
    }

    internal fun closeRoyale() {
        royale?.let { leftRoyales += it.id }
        royale = null
    }

    private fun enterLive(id: String) {
        lobby = null
        live = LiveRace(service, requests, id)
    }

    fun invite(player: JSONObject) = task {
        val sent = withContext(Dispatchers.IO) { service.invite(player.getString("id")) }
        val id = sent.getString("duel_id")
        if (sent.optBoolean("invited")) {
            lobby = JSONObject().put("sent", JSONArray().put(JSONObject()
                .put("id", id).put("to_name", player.getString("display_name"))))
        } else enterLive(id)
    }

    fun respond(id: String, accept: Boolean?) = task {
        withContext(Dispatchers.IO) { service.respond(id, accept) }
        if (accept == true) enterLive(id) else lobby = null
    }

    fun playNow() {
        if (!busy && live == null) live = LiveRace(service, requests)
    }

    fun exitRace() {
        val race = live ?: return
        live = null
        raceReturn?.let { playerPage(it) }
        raceReturn = null
        if (race.id == null) task { withContext(Dispatchers.IO) { service.leaveQueue() } }
    }

    internal val watchDuels: Boolean
        get() = signedIn && playerTab == null && practice == null && arena == null && !showRushSetup && rush == null && live == null && round == null && selected == null && challengeOptions == null &&
            (result.isBlank() || resultRow?.duelSection() == DuelSection.WAITING)

    internal suspend fun refreshVisibleDuels() {
        if (busy || !watchDuels) return
        requests.withLock {
            if (busy || !watchDuels) return
            if (social != null) {
                try {
                    loadFriends(refresh = true)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Preserve the last successful list until the next refresh.
                }
                return
            }
            val rows = try {
                withContext(Dispatchers.IO) { service.inbox() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep the last scorecard visible during a temporary connection failure.
                return
            }
            if (busy || !watchDuels) return
            inbox = rows
            val waiting = resultRow ?: return
            val updated = rows.firstOrNull { it.getString("id") == waiting.getString("id") }
            if (updated?.duelSection() == DuelSection.HISTORY) viewResult(updated)
        }
    }
    var challengeOptions by mutableStateOf<JSONObject?>(null)
        private set
    var sentMessage by mutableStateOf("")
        private set

    /** A classmate to pick first on the challenge form (from Friends). */
    internal var challengeTarget by mutableStateOf<String?>(null)
        private set

    fun chooseClassmate(target: String? = null) = task {
        challengeTarget = target
        sentMessage = ""
        challengeOptions = withContext(Dispatchers.IO) { service.challengeOptions() }
    }

    fun sendChallenge(opponent: JSONObject, categoryId: String, seconds: Int) = task {
        if (challengeOptions == null) return@task
        withContext(Dispatchers.IO) { service.createChallenge(opponent.getString("id"), categoryId, seconds) }
        challengeOptions = null
        sentMessage = "Challenge sent to ${opponent.getString("display_name")}"
        loadInbox()
    }

    fun home() = task { challengeOptions = null; sentMessage = ""; selected = null; resultRow = null; result = ""; loadInbox() }
    fun signOut() = task {
        royale = null
        openTournament = null
        eventTab = null
        raceReturn = null
        autoOpened = ""
        enteredDuels.clear()
        leftRoyales.clear()
        notices = emptyList()
        noticeError = false
        linkedDetail = null
        tests = emptyList()
        weeklyHistory = null
        rewards = null
        reveal = null
        island = null
        expedition = null
        journeyResult = null
        playerTab = null
        site = null
        dashboard = null
        coins = null
        celebration = null
        purse = null
        gain = null
        counting = false
        arena = null
        if (arena?.isEmpty() == true) arena = null
        mainMenu = null
        mainRun = null
        training = null
        trainingRun = null
        practice = null
        showInbox = false
        social = null
        presentIds = emptySet()
        lobby = null
        lobbyOffline = false
        online = emptyList()
        onlineCount = 0
        moreOnline = false
        onlineNow = null
        presenceReady = false
        resultRow = null
        challengeOptions = null
        sentMessage = ""
        checkpoint.forgetSession()
        service = DuelService(checkpoint::saveSession)
        signedIn = false
        inbox = emptyList()
        round = null
        selected = null
        answers.clear()
        input = ""
        result = ""
        error = ""
    }

    fun start() = task {
        val id = requireNotNull(selected).getString("id")
        val started = withContext(Dispatchers.IO) { service.start(id) }
        require(started.getJSONArray("questions").length() > 0)
        answers.clear()
        input = ""
        finalSeconds = null
        remaining = started.getInt("time_limit_seconds")
        playFrom = SystemClock.elapsedRealtime() + started.optInt("prep_seconds") * 1000L
        playFromWall = System.currentTimeMillis() + started.optInt("prep_seconds") * 1000L
        round = started
        saveRound()
    }

    fun tick() {
        val active = round ?: return
        val deadline = playFrom + active.getInt("time_limit_seconds") * 1000L
        remaining = ((deadline - SystemClock.elapsedRealtime() + 999) / 1000).toInt().coerceAtLeast(0)
        if (!busy && SystemClock.elapsedRealtime() - playFrom > (active.getInt("time_limit_seconds") + 30L) * 1000L) {
            complete("The submission window has closed.", null)
        } else if (remaining == 0 && finalSeconds == null) finish()
    }
    fun ready() = SystemClock.elapsedRealtime() >= playFrom && remaining > 0 && finalSeconds == null
    fun finished() = finalSeconds != null
    fun next() {
        val active = round ?: return
        tick()
        if (!ready() || busy || input.toLongOrNull() == null) return
        answers.add(input)
        input = ""
        saveRound()
        if (answers.size == active.getJSONArray("questions").length()) finish()
    }
    fun finish() = task {
        val active = requireNotNull(round)
        if (finalSeconds == null) {
            finalSeconds = ((SystemClock.elapsedRealtime() - playFrom) / 1000).toInt()
                .coerceIn(1, active.getInt("time_limit_seconds"))
        }
        saveRound()
        var row: JSONObject? = null
        if (answers.isEmpty()) {
            result = "Time is up. No answers were submitted."
        } else {
            val saved = withContext(Dispatchers.IO) {
                service.submit(active.getString("session_id"), answers.toList(), requireNotNull(finalSeconds))
            }
            val outcome = when (saved.optJSONObject("duel")?.optString("result")) {
                "won" -> "You won!"
                "lost" -> "Your opponent won"
                "draw" -> "Draw"
                "waiting" -> "Waiting for your opponent"
                else -> "Practice saved. Check the Duel inbox for the outcome."
            }
            row = try {
                loadInbox()
                inbox.firstOrNull { it.optString("id") == selected?.optString("id") }
            } catch (e: java.io.IOException) {
                null // The submission succeeded; the scorecard can be opened from the inbox later.
            }
            result = "$outcome\n${saved.getInt("correct")} correct of ${saved.getInt("attempted")} attempted"
        }
        complete(result, row)
    }

    fun checkSubmission() = task {
        loadInbox()
        val row = inbox.firstOrNull { it.optString("id") == selected?.optString("id") }
        if (row?.optBoolean("my_done") == true) {
            complete(describe(row), row)
        } else error = "No completed duel is visible yet. You can retry the saved answers."
    }

    fun describe(row: JSONObject): String {
        return "${row.outcomeLabel()} · ${row.optInt("my_correct")} correct"
    }
}
