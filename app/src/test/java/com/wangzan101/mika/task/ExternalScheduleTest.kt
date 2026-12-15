package com.wangzan101.mika.task

import com.wangzan101.mika.settings.AesGcmKeyCipher
import com.wangzan101.mika.settings.FeatureFlagsCapsuleTest
import com.wangzan101.mika.task.ExternalSchedule.Outcome
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ExternalScheduleTest {
    private val prefs = FeatureFlagsCapsuleTest.MemoryPrefs()
    private val cipher = AesGcmKeyCipher { SecretKeySpec(ByteArray(32) { 7 }, "AES") }
    private var wall = 10_000L
    private var elapsed = 5_000L
    private val queued = mutableListOf<Pair<String, Long>>()
    private fun admission() = ScheduleAdmission(prefs, cipher, { elapsed }, { wall })
    private fun send(token: String?) = admission().accept(token, "  check weather  ", null) { goal, at ->
        queued += goal to at
    }

    @Test fun onlyExplicitlyProvisionedTokenCanEnqueue() {
        val dummy = "d".repeat(43)
        assertEquals(Outcome.Unauthorized, send(dummy))
        assertFalse(prefs.getAll().isNotEmpty())
        val token = admission().tokenForSettings(false)
        assertEquals(token, admission().tokenForSettings(false))
        assertFalse(prefs.getAll().toString().contains(token))
        assertEquals(Outcome.Unauthorized, send(null))
        assertEquals(Outcome.Unauthorized, send(dummy))
        assertEquals(Outcome.Scheduled, send(token))
        assertEquals(listOf("check weather" to wall), queued)
        val rotated = admission().tokenForSettings(true)
        assertNotEquals(token, rotated)
        assertEquals(Outcome.Unauthorized, send(token))
        assertEquals(Outcome.Scheduled, send(rotated))
        assertEquals(2, queued.size)
    }

    @Test fun wallClockChangesAndKeyRotationDoNotResetQuota() {
        val token = admission().tokenForSettings(false)
        repeat(5) { assertEquals(Outcome.Scheduled, send(token)) }
        wall += 86_400_000L
        elapsed += 59_999
        val next = admission().tokenForSettings(true)
        assertEquals(Outcome.RateLimited, send(next))
        wall = 1L
        assertEquals(Outcome.RateLimited, send(next))
        elapsed++
        assertEquals(Outcome.Scheduled, send(next))
        assertEquals(6, queued.size)
    }
}
