package com.example.staging

import org.junit.Assert.assertEquals
import org.junit.Test

class SorobanTest {
    @Test fun everyDigitIsShownByItsBeads() {
        for (d in 0..9) { val (five, ones) = rodBeads(d); assertEquals(d, (if (five) 5 else 0) + ones) }
        assertEquals(RodBeads(true, 4), rodBeads(9))
    }
    @Test fun aNumberKeepsEveryDigit() {
        assertEquals(listOf(0, 4, 7, 2), rodDigits(472))
        assertEquals(listOf(1, 2, 3, 4, 5, 6), rodDigits(123456))
    }
    @Test fun pushingABeadTakesItsNeighboursAlong() {
        assertEquals(3, pushBead(0, 3))
        assertEquals(1, pushBead(4, 2))
        assertEquals(7, pushBead(2, 0))
        assertEquals(2, pushBead(7, 0))
        assertEquals(9, pushBead(5, 4))
    }
    @Test fun datesReadLikeDates() {
        assertEquals("15 Dec 2026", shortDay("2026-12-15T10:00:00Z"))
        assertEquals("soon", shortDay("soon"))
        assertEquals("", shortDay(""))
    }
    @Test fun aRodExplainsItself() {
        assertEquals("Tens rod: 5 + 2 = 7, worth 70.", rodLesson(listOf(4, 7, 2), 1))
        assertEquals("Ones rod: 2.", rodLesson(listOf(4, 7, 2), 2))
    }
}
