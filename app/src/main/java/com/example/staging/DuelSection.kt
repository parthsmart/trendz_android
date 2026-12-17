package com.example.staging

import org.json.JSONObject

internal enum class DuelSection(val title: String) {
    YOUR_TURN("Your turn"),
    WAITING("Waiting for your opponent"),
    HISTORY("Past duels")
}

internal fun JSONObject.duelSection(): DuelSection = when {
    optString("status") != "open" || optBoolean("other_done") && optBoolean("my_done") -> DuelSection.HISTORY
    optBoolean("my_done") -> DuelSection.WAITING
    else -> DuelSection.YOUR_TURN
}

internal fun JSONObject.outcomeLabel(): String = when (optString("result")) {
    "won" -> "You won"
    "lost" -> "Your opponent won"
    "draw" -> "Draw"
    else -> when (duelSection()) {
        DuelSection.WAITING -> "Waiting for your opponent"
        DuelSection.YOUR_TURN -> if (optBoolean("my_started")) "Attempt started" else "Ready to play"
        DuelSection.HISTORY -> optString("status").replaceFirstChar { it.uppercase() }
    }
}
