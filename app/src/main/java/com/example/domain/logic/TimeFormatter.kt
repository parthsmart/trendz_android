package com.example.domain.logic

import java.util.Locale

object TimeFormatter {
    /**
     * Formats running stopwatch time during active play as MM:SS.t (e.g. 00:14.3).
     */
    fun formatStopwatch(millis: Long): String {
        val safeMillis = millis.coerceAtLeast(0L)
        val totalTenths = safeMillis / 100L
        val tenths = totalTenths % 10L
        val totalSeconds = totalTenths / 10L
        val seconds = totalSeconds % 60L
        val minutes = totalSeconds / 60L
        return String.format(Locale.US, "%02d:%02d.%d", minutes, seconds, tenths)
    }

    /**
     * Formats completion time on scorecards (e.g. 18.60s or 1m 04.25s).
     * Uses hundredths of a second so close time tie-breakers remain transparent.
     */
    fun formatScorecardTime(millis: Long): String {
        val safeMillis = millis.coerceAtLeast(0L)
        val totalSeconds = safeMillis / 1000.0
        return if (totalSeconds < 60.0) {
            String.format(Locale.US, "%.2fs", totalSeconds)
        } else {
            val minutes = (safeMillis / 60_000L)
            val remainingSeconds = (safeMillis % 60_000L) / 1000.0
            String.format(Locale.US, "%dm %05.2fs", minutes, remainingSeconds)
        }
    }

    /**
     * Formats a small time gap for tie-break explanations (e.g. 1.45s or 0.08s).
     */
    fun formatTimeDelta(deltaMillis: Long): String {
        val safeMillis = deltaMillis.coerceAtLeast(0L)
        return when {
            safeMillis < 100L && safeMillis > 0L -> "${safeMillis}ms"
            else -> String.format(Locale.US, "%.2fs", safeMillis / 1000.0)
        }
    }
}
