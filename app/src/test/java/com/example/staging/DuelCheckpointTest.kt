package com.example.staging

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DuelCheckpointTest {
    @Test
    fun reopenedDraftPreservesPendingInputAndIsIsolatedByStudent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val owner = UUID.randomUUID().toString()
        val classmate = UUID.randomUUID().toString()
        val original = DuelCheckpoint(context)
        val data = JSONObject("""{"session_id":"attempt-1","answers":["11"],"input":"7","playFrom":1000}""")
        original.save(owner, data)

        val reopened = DuelCheckpoint(context)
        assertEquals(data.toString(), reopened.read(owner).toString())
        assertNull(reopened.read(classmate))
        reopened.clear(classmate)
        assertEquals("attempt-1", reopened.read(owner)?.getString("session_id"))
        reopened.clear(owner)
        assertNull(original.read(owner))
    }
}
