package com.example.staging

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.theme.TrendzTrackerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

class StagingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TrendzTrackerTheme { StagingDuels() } }
    }
}

class StagingModel : ViewModel() {
    private var service = DuelService()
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
    val answers = mutableStateListOf<String>()
    var remaining by mutableIntStateOf(0)
        private set
    private var playFrom = 0L
    private var finalSeconds: Int? = null

    private fun task(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = ""
        viewModelScope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "Could not reach staging. Please try again." }
            finally { busy = false }
        }
    }

    fun login(id: String, password: String) = task {
        withContext(Dispatchers.IO) { service.login(id, password) }
        signedIn = true
        loadInbox()
    }

    private suspend fun loadInbox() {
        inbox = withContext(Dispatchers.IO) { service.inbox() }
    }
    fun home() = task { selected = null; result = ""; loadInbox() }
    fun signOut() {
        service = DuelService()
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
        round = started
    }

    fun tick() {
        val active = round ?: return
        val deadline = playFrom + active.getInt("time_limit_seconds") * 1000L
        remaining = ((deadline - SystemClock.elapsedRealtime() + 999) / 1000).toInt().coerceAtLeast(0)
        if (remaining == 0 && finalSeconds == null) finish()
    }
    fun ready() = SystemClock.elapsedRealtime() >= playFrom && remaining > 0 && finalSeconds == null
    fun finished() = finalSeconds != null
    fun next() {
        val active = round ?: return
        tick()
        if (!ready() || busy || input.toLongOrNull() == null) return
        answers.add(input)
        input = ""
        if (answers.size == active.getJSONArray("questions").length()) finish()
    }
    fun finish() = task {
        val active = requireNotNull(round)
        if (finalSeconds == null) {
            finalSeconds = ((SystemClock.elapsedRealtime() - playFrom) / 1000).toInt()
                .coerceIn(1, active.getInt("time_limit_seconds"))
        }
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
            result = "$outcome\n${saved.getInt("correct")} correct of ${saved.getInt("attempted")} attempted"
        }
        round = null
        selected = null
    }

    fun checkSubmission() = task {
        loadInbox()
        val row = inbox.firstOrNull { it.optString("id") == selected?.optString("id") }
        if (row?.optBoolean("my_done") == true) {
            result = describe(row)
            round = null
            selected = null
        } else error = "No completed duel is visible yet. You can retry the saved answers."
    }

    fun describe(row: JSONObject): String {
        val status = row.optString("result").takeIf { it in listOf("won", "lost", "draw") }
            ?: if (row.optBoolean("my_done")) "Waiting for opponent" else row.optString("status")
        return "$status · ${row.optInt("my_correct")} correct"
    }
}

@Composable
private fun StagingDuels(model: StagingModel = viewModel()) {
    var id by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val active = model.round
    var ready by remember(active) { mutableStateOf(false) }
    LaunchedEffect(active) {
        while (active != null && model.round === active) {
            model.tick()
            ready = model.ready()
            delay(200)
        }
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Trendz · Staging Duels", style = MaterialTheme.typography.headlineMedium)
            when {
                !model.signedIn -> {
                    OutlinedTextField(id, { id = it }, label = { Text("Student ID or email") }, singleLine = true)
                    OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                    Button({ model.login(id, password); password = "" }, enabled = !model.busy && id.isNotBlank() && password.isNotEmpty()) { Text("Sign in") }
                }
                active != null -> {
                    Text(active.getString("title"))
                    Text("Time left · ${model.remaining}s")
                    val question = active.getJSONArray("questions").optJSONObject(model.answers.size)
                    if (question != null && !model.finished()) {
                        Text(if (ready) question.getString("text") else "Get ready", style = MaterialTheme.typography.headlineLarge)
                        OutlinedTextField(model.input, { if (it.length <= 16) model.input = it }, enabled = ready && !model.busy,
                            singleLine = true, label = { Text("Your answer") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        Button(model::next, enabled = ready && !model.busy && model.input.toLongOrNull() != null) { Text("Submit answer") }
                    }
                    if (model.answers.isNotEmpty()) Button(model::finish, enabled = !model.busy) {
                        Text(if (model.finished()) "Retry submission" else "Finish round")
                    }
                    if (model.finished() && model.error.isNotBlank()) OutlinedButton(model::checkSubmission, enabled = !model.busy) { Text("Check saved result") }
                }
                model.result.isNotBlank() -> {
                    Text(model.result, style = MaterialTheme.typography.headlineSmall)
                    Button(model::home, enabled = !model.busy) { Text("Back to Duels") }
                }
                model.selected != null -> {
                    val row = requireNotNull(model.selected)
                    Text("Play ${row.getString("other_name")}", style = MaterialTheme.typography.headlineSmall)
                    Text("${row.getString("category_name")} · ${row.getInt("seconds")} seconds")
                    Button(model::start, enabled = !model.busy) { Text("Start duel") }
                    TextButton(model::home, enabled = !model.busy) { Text("Back to Duels") }
                }
                else -> {
                    Text("Your duels", style = MaterialTheme.typography.titleLarge)
                    if (model.inbox.isEmpty() && !model.busy && model.error.isBlank()) Text("No challenges yet. Send one from the staging website.")
                    model.inbox.forEach { row ->
                        Text("${row.getString("other_name")} · ${row.getString("category_name")}")
                        if (row.optString("status") == "open" && !row.optBoolean("my_started"))
                            Button({ model.selected = row }, enabled = !model.busy) { Text("Open challenge") }
                        else Text(if (row.optBoolean("my_done")) model.describe(row) else row.optString("status"))
                    }
                    OutlinedButton(model::home, enabled = !model.busy) { Text("Refresh") }
                    TextButton(model::signOut, enabled = !model.busy) { Text("Sign out") }
                }
            }
            if (model.busy) LinearProgressIndicator()
            if (model.error.isNotBlank()) Text(model.error, color = MaterialTheme.colorScheme.error)
        }
    }
}
