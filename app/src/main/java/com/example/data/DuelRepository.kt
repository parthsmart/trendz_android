package com.example.data

import com.example.domain.model.DuelChallenge
import com.example.domain.model.DuelResult
import com.example.domain.model.HomeSnapshot
import kotlinx.coroutines.flow.StateFlow

/**
 * Data boundary between the Trendz Tracker UI/ViewModel and the underlying data source.
 *
 * For the Android handoff, replace [LocalSampleDuelRepository] with an API-backed implementation
 * wired to Trendz's existing student, homework, personal-record, and Duel endpoints without
 * modifying the Compose screens.
 */
interface DuelRepository {
    val homeSnapshot: StateFlow<HomeSnapshot>

    fun getFeaturedChallenge(): DuelChallenge

    fun createFreshReplayChallenge(): DuelChallenge

    fun recordDuelResult(result: DuelResult)
}
