package com.example.staging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LoginEmailTest {
    @Test fun newIdUsesTheMappedEmail() {
        assertEquals("stu101@trendz.local", mappedLoginEmail("\"STU101@trendz.local\""))
    }

    @Test fun unknownOrForeignRepliesFallBack() {
        assertNull(mappedLoginEmail("null"))
        assertNull(mappedLoginEmail(null))
        assertNull(mappedLoginEmail("\"someone@gmail.com\""))
        assertNull(mappedLoginEmail("\"@trendz.local\""))
        assertEquals("bar_01@trendz.local", fallbackLoginEmail(" BAR_01 "))
        assertEquals("a@b.com", fallbackLoginEmail("A@B.com"))
    }
}
