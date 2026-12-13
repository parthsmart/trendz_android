package com.example.staging

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GameHomeTest {
    @Test fun messageLinksSurviveMergingWithoutDoubleCounting() {
        val announcement = JSONObject("""{"ref":"ann:a","kind":"announcement"}""")
        val copy = JSONObject("""{"ref":"msg:m","kind":"private_message"}""")
        val message = JSONObject("""{"id":"m","linked_type":"score","linked_id":"r","needs_attention":true}""")
        val rows = mergeNotices(listOf(announcement,copy), listOf(message))
        assertEquals(2, rows.size)
        assertEquals("r", rows.first().field("linked_id"))
        assertEquals(2, rows.count { it.activeNotice() })
        rows.first().put("read_at", "read")
        assertEquals(1, rows.count { it.activeNotice() })
    }

    @Test fun onlyIncomingUnstartedDuelsNotify() {
        val duel = JSONObject("""{"id":"1","status":"open","role":"opponent"}""")
        assertEquals(true, duel.duelNotice())
        assertEquals(false, duel.put("my_started",true).duelNotice())
        assertEquals(false, duel.put("my_started",false).put("role","challenger").duelNotice())
    }
    @Test fun monthNavigationCrossesYearsInIndia() {
        assertEquals("2025-12-01", reportMonth("2026-01-01", -1))
        assertEquals("2027-01-01", reportMonth("2026-12-01", 1))
        assertEquals("Feb 2024", reportMonth("2024-02-29", 0, "MMM yyyy"))
    }

    @Test fun reportsTreatMissingAccuracyDifferentlyFromZero() {
        val baseline = JSONObject().put("accuracy", 78.8)
        val current = JSONObject().put("accuracy", 11.1)
        assertEquals("-67.7 pts", reportDelta(current, baseline, "accuracy"))
        assertEquals("—", reportDelta(current, JSONObject(), "accuracy"))
        assertEquals("+11.1 pts", reportDelta(current, JSONObject().put("accuracy", 0), "accuracy"))
    }

    @Test fun categoryComparisonsExcludeEmptyResults() {
        val data = listOf(0, 80, 100).map { JSONObject().put("entries", 1).put("accuracy", it) }
        val rows = data + JSONObject().put("entries", 0).put("accuracy", 95) + JSONObject().put("entries", 1)
        assertEquals(listOf(100, 80, 0), measuredCategories(rows).map { it.optInt("accuracy") })
    }
    @Test fun weeklyFlashAllowsRemainingTriesOnlyWhileOpen() {
        val row = JSONObject("""{"kind":"flash","question_count":2,"attempt":"started","tries_started":1}""")
        assertEquals(false, weeklyPlayable(row,row,false))
        assertEquals(true, weeklyPlayable(row,row,true))
        assertEquals(false, weeklyPlayable(row,row.put("tries_started",2),true))
        assertEquals(false, weeklyPlayable(row,row.put("attempt","submitted"),true))
    }

    @Test fun weeklyTimerAndSubmissionUseSessionContract() {
        val run = weeklyRun(JSONObject("""{"kind":"basics","seconds":30,"session_id":"a","questions":[{"text":"2+2"}]}"""),100L)
        assertEquals(30100L,run.end)
        run.edit("4",2000L)
        run.next(3000L)
        assertEquals("4",run.weeklyAnswers().getJSONArray("answers").getString(0))
        assertEquals("50 / 56 correct · 89%",weeklyScore(JSONObject("""{"correct":50,"total":56}""")))
    }
    @Test fun duelEffectsRespectStoreSwitchAndRecognizedItems() {
        val items = JSONObject("""{"pet":"cat","runner":"rocket","victory":"crown","entrance":"portal","sound_pack":"arcade"}""")
        assertEquals(RaceStyle(), raceStyleFrom(false, items))
        assertEquals(RaceStyle("cat","rocket","portal","crown","arcade"), raceStyleFrom(true, items))
        assertEquals(RaceStyle(), raceStyleFrom(true, JSONObject("""{"runner":"cat","sound_pack":"other"}""")))
    }
    @Test fun onlyReadyUnclaimedChestsHaveAPeriodForSubmission() {
        val chest = JSONObject().put("ready", true).put("period", JSONObject.NULL)
        assertEquals(null, chest.claimPeriod())
        chest.put("period", "day:2026-12-06")
        assertEquals("day:2026-12-06", chest.claimPeriod())
        assertEquals(null, chest.put("claimed", true).claimPeriod())
        assertEquals(null, chest.put("claimed", false).put("ready", false).claimPeriod())
    }

    @Test fun duplicateBonusIsIncludedOnce() {
        val prize = JSONObject().put("coins", 20)
        assertEquals(20, prize.rewardCoins())
        assertEquals(25, prize.put("duplicate_coins", 5).rewardCoins())
    }
    @Test fun bossNeedsFiveCompletedStagesAndANonemptyIsland() {
        val stages = List(6) { JSONObject().put("done", 1).put("rounds_needed", 2) }
        assertEquals(false, emptyList<JSONObject>().bossReady())
        stages.take(4).forEach { it.put("done", 2) }
        assertEquals(false, stages.bossReady())
        stages[4].put("done", 3)
        assertEquals(true, stages.bossReady())
        assertEquals("Abacus Atoll", islands["Level 1"])
    }

    @Test fun journeyHandsInAnswersInOrderWithoutClientScores() {
        val run = JourneyRun(JSONObject("""{"session_id":"s","minutes":10,"questions":[{},{}]}"""))
        run.answers[0] = "12"
        val body = run.submission()
        assertEquals("""["12",""]""", body.getJSONArray("answers").toString())
        assertEquals("s", body.getString("session_id"))
        assertEquals(false, body.has("passed"))
    }
    @Test fun extraShelvesRequireServerAccess() {
        assertEquals(shelves, storeShelves(JSONObject()))
        assertEquals(shelves, storeShelves(JSONObject().put("extras_enabled", false)))
        val expanded = storeShelves(JSONObject().put("extras_enabled", true))
        assertEquals(7, (expanded - shelves.toSet()).size)
        assertEquals(true, "pet" in expanded)
    }
    @Test fun previewKeepsSavedLookAndLimitsAccessories() {
        val original = defaultAvatar()
        val preview = listOf("hair.bob", "accessory.star", "accessory.glasses", "accessory.pencil")
            .fold(original, ::tryOn)
        assertEquals("short", original.getString("hair"))
        assertEquals("bob", preview.getString("hair"))
        assertEquals("""["glasses","pencil"]""", preview.getJSONArray("accessories").toString())
        assertEquals("""["pencil"]""", tryOn(preview, "accessory.glasses").getJSONArray("accessories").toString())
    }

    @Test fun storeUsesServerDiscountOrBasePrice() {
        val item = JSONObject().put("cost", 50)
        assertEquals(50, item.shopPrice())
        assertEquals(40, item.put("price", 40).shopPrice())
    }
    @Test fun rankLabelsRespectLevelAndGroupSize() {
        assertEquals("Unranked", rankText(0, 40, "Senior"))
        assertEquals("Top 3", rankText(3, 40, "KA 1"))
        assertEquals("Top 10%", rankText(4, 40, "ka-2"))
        assertEquals("Top 25%", rankText(10, 40, "KA3"))
        assertEquals("Top half", rankText(20, 40, null))
        assertEquals("Growing", rankText(21, 40, "KA1"))
        assertEquals("#21 of 40", rankText(21, 40, "Senior"))
        assertEquals("#4", rankText(4, 0, "Junior 1"))
    }
    @Test fun dailyAndHomeworkUseDifferentServerBindings() {
        val mission = Assignment(JSONObject("""{"task_id":"t","task_title":"Flash","task_section":"flash"}"""), false)
        val settings = mission.config(JSONObject("""{"flash_count":20,"flash_digits":2}""")).payload().getJSONObject("p_settings")
        assertEquals("t", settings.getString("todo_task_id"))
        assertEquals(20, settings.getInt("count"))
        assertEquals(false, settings.has("homework_id"))
        val homework = Assignment(JSONObject("""{"id":"h","title":"Practice","activity_type":"basics","category_id":"c"}"""), true)
        val body = homework.config().payload()
        assertEquals("h", body.getString("homework_id"))
        assertEquals(false, body.has("todo_task_id"))
        assertEquals(true, runCatching { homework.credit() }.isFailure)
        assertEquals("score", homework.credit("session", "score").getString("p_result_id"))
    }

    @Test fun homeworkFiltersRecipientsAndKeepsHistoryWithoutAllowingRepeatSubmissions() {
        val rows = org.json.JSONArray("""[{"id":"a","title":"Paper","activity_type":"paper","target_type":"level","target_level":"B1"},{"id":"b","title":"Other","activity_type":"paper","target_type":"student","target_student_id":"other"},{"id":"c","title":"Past","activity_type":"custom","target_type":"level","target_level":"B2"}]""")
        val progress = org.json.JSONArray("""[{"student_id":"me","assignment_id":"c","status":"completed"},{"student_id":"other","assignment_id":"b","status":"completed"}]""")
        val items = homeworkRows(rows, progress, "me", "B1")
        assertEquals(listOf("a", "c"), items.map { it.id })
        assertEquals(true, items.first().credit().isNull("p_session_id"))
        assertEquals(true, items.last().done)
        assertEquals(true, runCatching { items.last().credit() }.isFailure)
        val pending = items.first().copy(completion = JSONObject("""{"status":"pending_review"}"""))
        assertEquals(true, runCatching { pending.credit() }.isFailure)
    }

    @Test fun mainRoundHonoursAllSectionsAndReusesRequestOnRetry() {
        val data = JSONObject("""{"assigned":true,"paper_available":true,"paper":{"sections":[{"key":"addition"},{"key":"division"}]}}""")
        val menu = MainMenu(data, JSONObject("""{"categories":["addition"]}"""))
        assertEquals(false, menu.canStartFull)
        assertEquals(listOf("addition"), menu.choices)
        assertEquals(menu.create("addition").getString("request_id"), menu.create("addition").getString("request_id"))
        val all = JSONObject("""{"all":true}""")
        assertEquals(true, MainMenu(data, all).canStartFull)
        assertEquals(false, MainMenu(data.put("unfinished_flat_count", 3), all).canStartFull)
    }

    @Test fun mainRoundRetryDoesNotLoseEditsDuringSave() {
        val row = JSONObject("""{"id":"x","lease_id":"a","status":"running","questions":[{"id":"q"}]}""")
        val run = MainRun(row)
        run.edit("q", "1")
        val first = run.request("save")
        run.edit("q", "12")
        assertEquals("1", run.request("save").getJSONObject("answers").getString("q"))
        run.receive(JSONObject(row.toString()).put("save_seq", 0), first)
        assertEquals("12", run.dirty["q"])
        val pause = run.request("pause")
        assertEquals(1, pause.getInt("save_seq"))
        assertEquals("12", pause.getJSONObject("answers").getString("q"))
        run.hidden = true
        run.edit("q", "999")
        assertEquals("12", run.answers["q"])
    }

    @Test fun memoryAccessHonoursBothRuleFormats() {
        val map = JSONObject("""{"modules":{"calendar":{"variants":[25]},"division":{"allowed":false}}}""")
        val list = JSONObject("""{"modules":["calendar"],"calendar_variants":[25]}""")
        assertEquals(setOf("calendar:25"), memoryChoices(map).keys)
        assertEquals(memoryChoices(list), memoryChoices(map))
        val full = memoryChoices(JSONObject("""{"all":true}"""))
        assertEquals(5, full.keys.map { it.substringBefore(':') }.distinct().size)
        full.keys.forEach { assertEquals(it.substringBefore(':'), memoryStart(it).getString("module")) }
        assertEquals(5, memoryStart("division:10:5").getJSONObject("settings").getInt("divisor_digits"))
    }

    @Test fun calendarKeepsMondayZeroAndBlanksSeparate() {
        val run = TrainingRun(TrainingConfig(false, "calendar:25", memory = true),
            JSONObject("""{"questions":[[2026,12,7],[2026,12,8]],"time_limit_seconds":60}"""), 0)
        assertEquals("7 Dec 2026", run.prompt())
        run.write("0", 3000)
        assertEquals(0, run.worksheetPayload().get(0))
        assertEquals(true, run.worksheetPayload().isNull(1))
        assertEquals(true, run.freeze(63000))
        assertEquals(true, run.timedOut)
    }

    @Test fun memoryPreservesRootSlotsAndLargeProducts() {
        val root = TrainingRun(TrainingConfig(false, "square_roots:5", memory = true),
            JSONObject("""{"questions":[12345],"time_limit_seconds":60}"""), 0)
        root.write("11110", 3200)
        assertEquals("11110___", root.worksheetPayload().getString(0))
        val product = TrainingRun(TrainingConfig(false, "multiplications:10", memory = true),
            JSONObject("""{"questions":[["9999999999","9999999999"]],"time_limit_seconds":720}"""), 0)
        product.write("99999999980000000001", 3300)
        assertEquals("99999999980000000001", product.worksheetPayload().getString(0))
    }

    @Test fun worksheetPreservesBlankSlotsAndLocksAtDeadline() {
        val config = TrainingConfig(false, "ratio", elements = true)
        assertEquals("ratio", config.payload().getString("drill"))
        val run = TrainingRun(config, JSONObject("""{"questions":["a","b","c"],"time_limit_seconds":30}"""), 0)
        assertEquals(false, run.freeze(3100))
        run.write("4/7", 3200)
        run.move(1, 3300)
        run.move(1, 3400)
        run.write("1/2", 3500)
        run.move(-2, 3600)
        run.write("2/7", 3700)
        run.write("9", 33000)
        assertEquals(true, run.freeze(33000))
        assertEquals("2/7", run.worksheetPayload().getString(0))
        assertEquals(true, run.worksheetPayload().isNull(1))
        assertEquals("1/2", run.worksheetPayload().getString(2))
    }

    @Test fun elementsOnlyListsEnabledAndPermittedDrills() {
        val rule = JSONObject("""{"drills":["Day Codes","modulo","unknown"]}""")
        assertEquals(setOf("day_codes"), trainingChoices(PracticeMode.Elements, rule, org.json.JSONArray()).keys)
        assertEquals(23, elementCatalogue.size)
    }

    @Test fun nativeOptionsRespectCategoryNamesAndRestrictedFlashModes() {
        val categories = org.json.JSONArray("""[{"id":"a","name":"1D 4R"},{"id":"b","name":"2D 4R"}]""")
        val rule = JSONObject("""{"categories":["1d4r"],"modes":["add_sub"]}""")
        assertEquals(setOf("a"), trainingChoices(PracticeMode.Basics, rule, categories).keys)
        assertEquals(setOf("add_sub"), trainingChoices(PracticeMode.Flash, rule, categories).keys)
    }

    @Test fun basicsRejectsLateAnswersAndFreezesRetryDuration() {
        val run = TrainingRun(TrainingConfig(false, "a"),
            JSONObject("""{"questions":[{},{}],"time_limit_seconds":30}"""), 1000)
        run.edit("4", 3999)
        assertEquals("", run.input)
        run.edit("7", 5000)
        run.next(5100)
        run.next(5101)
        run.edit("3", 34000)
        assertEquals(listOf("7"), run.answers.toList())
        assertEquals("", run.input)
        assertEquals(true, run.freeze(35000))
        run.freeze(40000)
        assertEquals(30, run.used)
    }

    @Test fun flashLocksAnswerUntilSequenceEndsAndOnSubmission() {
        val run = TrainingRun(TrainingConfig(true, "add_sub"),
            JSONObject("""{"numbers":[3,-1],"settings":{"speed_ms":300}}"""), 0)
        run.edit("1", 3599)
        assertEquals(false, run.freeze(3599))
        run.edit("2", 3600)
        assertEquals(true, run.freeze(3700))
        run.edit("3", 3800)
        assertEquals("2", run.input)
    }

    @Test fun arenaHonoursEligibilityAndOverrides() {
        val access = JSONObject("""{"ok":true,"main_round_eligible":false,"settings":{"main_round":{"all":true},"flash":{"allowed":false},"basics":{"categories":["1d4r"]},"elements":{"topics":{"a":{"allowed":true,"drills":["x"]}}},"memoriad":{"modules":[]}}}""")
        assertEquals(listOf(PracticeMode.Basics, PracticeMode.Elements), practiceModes(access))
        access.put("main_round_eligible", true)
        assertEquals(PracticeMode.Main, practiceModes(access).last())
        assertEquals(emptyList<PracticeMode>(), practiceModes(JSONObject("""{"ok":true,"settings":{}}""")))
    }

    @Test fun practiceNavigationIsScopedToTheChosenModeAndStagingOrigin() {
        val base = "http://127.0.0.1:3107/pages/"
        fun allowed(url: String) = permittedPracticePage(android.net.Uri.parse(url), PracticeMode.Basics)
        assertEquals(true, allowed(base + "basics-practice.html?category=1d4r"))
        assertEquals(false, allowed(base + "flash.html"))
        assertEquals(false, allowed(base.replace("3107", "3108") + "basics.html"))
        assertEquals(false, allowed(base + "../pages/basics.html"))
    }

    @Test fun survivalStopsOnThirdMistakeAndFreezesElapsedTime() {
        for (mode in listOf("classic", "survival")) {
            val run = RushSprint(JSONObject("""{"variant":"$mode","seconds":180,"prep_seconds":3,"questions":[{"answer":1},{"answer":1},{"answer":1},{"answer":1},{"answer":1}]}"""), 0)
            run.advance(true, 3100)
            repeat(3) {
                run.enter("0", 4000L + it * 1000)
                run.advance(false, 4100L + it * 1000)
            }
            run.enter("1", 8000)
            assertEquals(3, run.wrong)
            assertEquals(mode == "survival", run.struckOut)
            assertEquals(if (mode == "survival") 4 else 5, run.answers.length())
            assertEquals(if (mode == "survival") 3.1 else 180.0, run.usedSeconds, 0.001)
        }
    }

    @Test fun recordsAreSpecificToAllThreeSettings() {
        val rows = org.json.JSONArray("""[{"variant":"survival","seconds":120,"mix":"mixed","best":12}]""")
        val config = RushConfig(120, "survival", "mixed")
        assertEquals(12, config.best(rows))
        assertEquals(null, config.copy(seconds = 60).best(rows))
        assertEquals(null, config.copy(variant = "classic").best(rows))
        assertEquals(null, config.copy(mix = "add_sub").best(rows))
    }

    @Test fun repeatedDigitsAdvanceOnlyAfterTheWholeAnswer() {
        val run = RushSprint(JSONObject("""{"seconds":60,"prep_seconds":3,"questions":[{"answer":22}]}"""), 0)
        run.enter("2", 56000)
        assertEquals(0, run.index)
        run.enter(run.input + "2", 56100)
        assertEquals(1, run.index)
        assertEquals(1, run.score)
        assertEquals("22", run.answers.getJSONObject(0).getString("a"))
    }

    @Test fun xpProgressUsesTheCurrentTierRange() {
        assertEquals(0.5f, tierFraction(450, 300, 600))
        assertEquals(1f, tierFraction(900, 800, 0))
        assertEquals(0f, tierFraction(10, 300, 600))
    }

    @Test fun rushHonoursCountdownAndDeadlineAndRecordsAnswersInOrder() {
        val run = RushSprint(JSONObject("""{"seconds":60,"prep_seconds":3,"questions":[{"answer":12},{"answer":7},{"answer":1}]}"""), 0)
        run.enter("12", 2999)
        assertEquals(0, run.index)
        run.enter("1", 3100)
        run.enter("12", 3500)
        run.advance(true, 4600)
        run.enter("1", 63000)
        assertEquals(1, run.score)
        assertEquals(2, run.index)
        assertEquals("12", run.answers.getJSONObject(0).getString("a"))
        assertEquals(true, run.answers.getJSONObject(1).getBoolean("skip"))
    }
}
