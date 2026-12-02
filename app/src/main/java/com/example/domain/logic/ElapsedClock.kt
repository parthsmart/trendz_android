package com.example.domain.logic

import android.os.SystemClock

/**
 * Monotonic clock abstraction used by the duel timer and duplicate-submission guards.
 * Keeping time behind an interface makes timer and tie-break tests completely deterministic.
 */
interface ElapsedClock {
    fun elapsedRealtimeMillis(): Long
}

class SystemElapsedClock : ElapsedClock {
    override fun elapsedRealtimeMillis(): Long = SystemClock.elapsedRealtime()
}
