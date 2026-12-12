package com.example.staging

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveRaceTest {
    @Test fun serverClockHandlesUtcOffsetsAndFractionalSeconds() {
        assertEquals(123L, serverTime("1970-01-01T00:00:00.123456+00:00"))
        assertEquals(100L, serverTime("1970-01-01T05:30:00.1+05:30"))
        assertEquals(0L, serverTime("1970-01-01T00:00:00Z"))
    }
}
