package com.example.staging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class DrillRulesTest {
    @Test fun beginnerSumsNeverNeedAFormula() {
        val random = Random(7)
        repeat(500) {
            var total = 0L
            directSum(2, 4, random).forEach { number ->
                for (place in listOf(1L, 10L)) {
                    val rod = (total / place % 10).toInt()
                    val moved = (Math.abs(number) / place % 10).toInt()
                    if (number > 0) assertTrue(rod % 5 + moved % 5 <= 4 && rod / 5 + moved / 5 <= 1)
                    else assertTrue(rod % 5 >= moved % 5 && rod / 5 >= moved / 5)
                }
                total += number
                assertTrue(total in 0..99)
            }
        }
    }

    @Test fun everyStarterSkillMakesItsOwnQuestions() {
        for (level in listOf("KA-1", "Level 1", "Level 3", "Graduate")) {
            val skills = pickDrillSkills(emptyList(), emptyList(), "2026-12-14", level)
            assertEquals(4, skills.size)
            val queue = buildDrillQueue(skills, 40, Random(3))
            assertEquals(40, queue.size)
            assertEquals(skills.toSet(), queue.map { it.key }.toSet())
        }
    }

    @Test fun dueReviewsComeFirstAndWaitingOnesStayOut() {
        val boxes = listOf(SkillBox("mul:2dx1d", 1, "2026-12-10"), SkillBox("sqrt:4d", 2, "2026-12-20"), SkillBox("div:3d/1d", 4, "2026-12-01"))
        val picked = pickDrillSkills(emptyList(), boxes, "2026-12-14", "Level 3")
        assertEquals("mul:2dx1d", picked.first())
        assertTrue("sqrt:4d" !in picked && "div:3d/1d" !in picked)
    }

    @Test fun boxesMoveAsOnTheWebsite() {
        val quick = SkillOutcome("mul:1x1:7x8", 3, 3, 2000)
        assertEquals(SkillBox("mul:1x1:7x8", 2, "2026-12-17", 1), nextReview(SkillBox("mul:1x1:7x8", 1, "2026-12-14"), quick, "2026-12-14", "Level 3"))
        assertEquals(0, nextReview(SkillBox("mul:1x1:7x8", 3, "2026-12-14"), quick.copy(correct = 1), "2026-12-14", "Level 3").box)
        assertEquals(1, nextReview(SkillBox("mul:1x1:7x8", 1, "2026-12-14"), quick.copy(medianMs = 9000), "2026-12-14", "Level 3").box)
    }

    @Test fun sumsAreNamedByTheirShape() {
        assertEquals("add:2d:carry", sumKey(listOf(48L, 37L)))
        assertEquals("sub:2d:simple", sumKey(listOf(48L, -17L)))
        assertEquals("addsub:2d:4r", sumKey(listOf(48L, -17L, 92L, 35L)))
        assertNull(sumKey(listOf(4L)))
    }
}
