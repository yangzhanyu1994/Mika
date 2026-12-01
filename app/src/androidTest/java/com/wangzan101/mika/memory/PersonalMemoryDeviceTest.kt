package com.wangzan101.mika.memory

import androidx.test.platform.app.InstrumentationRegistry
import com.wangzan101.mika.core.memory.MemoryKind
import com.wangzan101.mika.core.memory.MemorySource
import com.wangzan101.mika.core.memory.MemoryStore
import com.wangzan101.mika.settings.KeystoreKeyCipher
import java.io.File
import java.security.KeyStore
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class PersonalMemoryDeviceTest {
    @Test
    fun legacyEncryptedPayloadCanBeReadAndDeletedWithRecaptureBlocked() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val keyAlias = "mika-memory-smoke-${UUID.randomUUID()}"
        val root = File(context.cacheDir, keyAlias)
        try {
            val cipher = KeystoreKeyCipher(keyAlias)
            val legacy = """[{"id":"legacy","kind":"fact","content":"用户住在北京","keywords":["北京"],"source":{"type":"manual","atMs":1},"status":"active","createdAt":1,"updatedAt":1}]"""
            File(root, "memory/memory.bin").apply {
                parentFile?.mkdirs()
                writeBytes(cipher.encrypt(legacy.encodeToByteArray()))
            }
            val file = EncryptedMemoryFile(root, cipher, System::currentTimeMillis)
            val store = MemoryStore(file, System::currentTimeMillis, { UUID.randomUUID().toString() })
            assertEquals("用户住在北京", store.items.value.single().content)
            assertNull(store.items.value.single().valueScore)
            assertTrue(store.forget("legacy").isSuccess)
            val reopened = MemoryStore(file, System::currentTimeMillis, { UUID.randomUUID().toString() })
            assertTrue(reopened.items.value.isEmpty())
            assertTrue(reopened.add(
                MemoryKind.fact, "用户住在北京。", listOf("北京"),
                MemorySource("user_said", "我住在北京", atMs = 2, channel = "Chat", eventId = "repeated"),
                valueScore = 70,
            ).isFailure)
        } finally {
            root.deleteRecursively()
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(keyAlias) }
        }
    }
}
