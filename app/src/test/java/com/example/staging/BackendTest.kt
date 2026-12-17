package com.example.staging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackendTest {
    @Test fun storageKeyUsesTheProjectRef() {
        assertEquals("sb-xhgzbbkvwojwfbexvcmh-auth-token", authStorageKey("https://xhgzbbkvwojwfbexvcmh.supabase.co"))
        assertEquals("sb-kgzivhavpsvitwrscrrj-auth-token", authStorageKey("https://kgzivhavpsvitwrscrrj.supabase.co"))
    }

    @Test fun practicePagesMustStayOnTheWebsite() {
        assertTrue(sameOrigin("https", "www.trendzabacus.com", "https://www.trendzabacus.com"))
        assertTrue(sameOrigin("http", "127.0.0.1:3107", "http://127.0.0.1:3107"))
        assertFalse(sameOrigin("http", "www.trendzabacus.com", "https://www.trendzabacus.com"))
        assertFalse(sameOrigin("https", "evil.com", "https://www.trendzabacus.com"))
        assertFalse(sameOrigin("https", "www.trendzabacus.com.evil.com", "https://www.trendzabacus.com"))
    }

    @Test fun testBuildsUseStaging() {
        assertEquals("https://xhgzbbkvwojwfbexvcmh.supabase.co", Backend.project)
        assertEquals("Staging", Backend.label)
    }
}
