package com.wangzan101.mika.core.memory

import com.wangzan101.mika.core.agent.FakeModel
import com.wangzan101.mika.core.model.ModelReply
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.model.StopReason
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class MemoryCapturePolicyTest {
    @Test fun sensitiveAndExcludedBatchesNeverReachTheModel() = runBlocking {
        val model = FakeModel()
        val changes = MemoryExtractor(model).extract(
            listOf("我喜欢白菜", "验证码 1 2 3 4", "这段别记"), emptyList(), memStore(),
            automatic = true,
        ) { error("Excluded batch has no origin") }
        assertTrue(changes.isEmpty())
        assertTrue(model.requests.isEmpty())
    }

    @Test fun repeatedPreferencePromotesWithSeparateEvidence() = runBlocking {
        val store = memStore()
        val response = """{"ops":[{"op":"add","kind":"preference","content":"用户喜欢白菜","quote":"我喜欢白菜"}]}"""
        suspend fun capture(event: String, at: Long) = MemoryExtractor(
            FakeModel(ModelReply(listOf(Part.Text(response)), StopReason.EndTurn, null)),
        ).extract(listOf("我喜欢白菜"), emptyList(), store, automatic = true) { quote ->
            MemorySource("user_said", quote, "chat-id", at, "Chat", event)
        }
        capture("first", 1)
        assertEquals(MemoryStatus.pending, store.items.value.single().status)
        capture("first", 1)
        assertEquals(MemoryStatus.pending, store.items.value.single().status)
        capture("second", 2)
        val item = store.items.value.single()
        assertEquals(MemoryStatus.active, item.status)
        assertEquals(75, item.valueScore)
        assertEquals("first", item.evidence.single().eventId)
    }

    @Test fun dreamExpiresOnlyUnusedInferredCandidates() {
        val store = memStore()
        val source = MemorySource("user_said", "我喜欢白菜", "chat-id", 1, "Chat", "first")
        val candidate = store.add(MemoryKind.preference, "用户喜欢白菜", emptyList(), source, valueScore = 65, candidate = true).getOrThrow().item
        val approved = store.add(MemoryKind.fact, "用户住在北京", emptyList(), source, valueScore = 70).getOrThrow().item
        assertEquals(setOf(candidate.id), store.dream(candidate.updatedAt + 31L * 24 * 60 * 60 * 1000))
        assertEquals(listOf(approved), store.items.value)
    }

    @Test fun oldSerializedMemoryHasSafeDefaults() {
        val item = Json.decodeFromString(
            MemoryItem.serializer(),
            """{"id":"old","kind":"fact","content":"用户住在北京","keywords":[],"source":{"type":"manual","atMs":1},"status":"active","createdAt":1,"updatedAt":1}""",
        )
        assertNull(item.valueScore)
        assertNull(item.source.eventId)
        assertTrue(item.evidence.isEmpty())
    }
}
