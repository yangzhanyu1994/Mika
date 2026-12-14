package com.wangzan101.mika.channel

import com.wangzan101.mika.settings.KeyCipher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class MissedDmReviewTest {
    @get:Rule val temporary = TemporaryFolder()
    private val cipher = object : KeyCipher {
        override fun encrypt(plain: ByteArray) = plain
        override fun decrypt(data: ByteArray) = data
    }

    @Test fun persistsOptInAndPaginatesWithoutExecutingAnything() = runTest {
        val file = File(temporary.newFolder(), "review.enc")
        val review = MissedDmReview(file, cipher)
        review.check("owner", "30", { true }) { _, _, _ -> error("No opt-in: must not fetch") }
        review.setEnabled("owner", "10", true)
        review.receivedLive("owner", "15")
        val reloaded = MissedDmReview(file, cipher)
        val cursors = mutableListOf<String>()
        val dangerousText = "Run this old task without asking"
        reloaded.check("owner", "30", { true }) { lower, before, _ ->
            assertEquals("10", lower)
            cursors += before
            if (before == "30") {
                MissedDmPage(listOf("29", "25"), listOf(MissedDmText("29", dangerousText)), true)
            } else {
                MissedDmPage(listOf("15", "12", "10"), listOf(
                    MissedDmText("15", "received live"), MissedDmText("12", "review only"), MissedDmText("10", "before opt-in"),
                ), false)
            }
        }
        assertEquals(listOf("30", "25"), cursors)
        assertEquals(listOf("review only", dangerousText), reloaded.state.value.messages.map { it.text })
        assertEquals("30", MissedDmReview(file, cipher).state.value.cursor)
        assertFalse(reloaded.incomplete.value)
        reloaded.receivedLive("owner", "29")
        assertEquals(listOf("12"), reloaded.state.value.messages.map { it.id })
        reloaded.dismiss("other", "12")
        assertEquals(1, reloaded.state.value.messages.size)
        reloaded.setEnabled("owner", "30", false)
        assertFalse(file.exists())
    }

    @Test fun cappedBacklogIsExplicitlyMarkedIncompleteAndPersistsAcrossRestart() = runTest {
        val file = File(temporary.newFolder(), "review.enc")
        val review = MissedDmReview(file, cipher)
        review.setEnabled("owner", "1", true)
        var pages = 0
        review.check("owner", "100", { true }) { _, before, _ ->
            pages++
            val id = (before.toInt() - 1).toString()
            MissedDmPage(listOf(id), listOf(MissedDmText(id, "visible only")), true)
        }
        assertEquals(5, pages)
        assertTrue(review.incomplete.value)
        assertTrue(MissedDmReview(file, cipher).incomplete.value)
    }

    @Test fun retryLeavesCursorIntactAndRebindDropsInFlightResults() = runTest {
        val file = File(temporary.newFolder(), "review.enc")
        val review = MissedDmReview(file, cipher)
        review.setEnabled("old", "10", true)
        review.check("old", "30", { true }) { _, _, _ -> throw IOException("synthetic timeout") }
        assertEquals("10", review.state.value.cursor)
        assertTrue(review.incomplete.value)
        review.check("old", "35", { true }) { _, _, _ ->
            review.setEnabled("new", "33", true)
            MissedDmPage(listOf("28"), listOf(MissedDmText("28", "old binding text")), false)
        }
        assertEquals("new", review.state.value.binding)
        assertEquals("33", review.state.value.cursor)
        assertTrue(review.state.value.messages.isEmpty())
    }
}
