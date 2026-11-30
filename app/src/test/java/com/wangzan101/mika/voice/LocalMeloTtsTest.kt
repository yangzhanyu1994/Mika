package com.wangzan101.mika.voice

import android.app.Notification
import com.wangzan101.mika.core.model.TtsCapabilities
import com.wangzan101.mika.core.model.TtsModel
import com.wangzan101.mika.core.model.TtsRequest
import com.wangzan101.mika.core.model.TtsResponse
import com.wangzan101.mika.core.proactive.NoticeRecord
import com.wangzan101.mika.media.readAloud
import com.wangzan101.mika.proactive.NoticeReadoutFormatter
import com.wangzan101.mika.settings.FeatureFlagsCapsuleTest.MemoryPrefs
import com.wangzan101.mika.settings.VoiceSettings
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalMeloTtsTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun cleansMarkdownAndUrlsForLocalTts() {
        val raw = "## 标题\n- 查看 [Mika 文档](https://example.com) 和 `README.md`\n**重要**提示\nhttps://foo.bar/a/b"
        val cleaned = cleanTextForLocalTts(raw)
        assertFalse(cleaned.contains("**"))
        assertFalse(cleaned.contains("##"))
        assertFalse(cleaned.contains("https://"))
        assertTrue(cleaned.contains("Mika 文档"))
        assertTrue(cleaned.contains("README.md"))
        assertTrue(cleaned.contains("重要提示"))
    }

    @Test
    fun ttsModelDirectoryReadinessFstsAndCleanup() {
        val dir = tempFolder.newFolder("melo-zh-en")
        assertFalse(LocalTtsModels.isReady(dir))
        assertEquals("", LocalTtsModels.ruleFstPaths(dir))

        allocateSparse(File(dir, LocalTtsModels.TOKENS_FILE), LocalTtsModels.MIN_TOKENS_BYTES)
        allocateSparse(File(dir, LocalTtsModels.LEXICON_FILE), LocalTtsModels.MIN_LEXICON_BYTES)
        assertFalse(LocalTtsModels.isReady(dir))

        allocateSparse(File(dir, LocalTtsModels.MODEL_FILE), LocalTtsModels.MIN_MODEL_BYTES)
        assertTrue(LocalTtsModels.isReady(dir))

        allocateSparse(File(dir, "phone.fst"), LocalTtsModels.MIN_FST_BYTES)
        allocateSparse(File(dir, "date.fst"), LocalTtsModels.MIN_FST_BYTES)
        val fsts = LocalTtsModels.ruleFstPaths(dir)
        assertTrue(fsts.contains("phone.fst"))
        assertTrue(fsts.contains("date.fst"))

        File(dir, "model.int8.onnx.part").writeText("partial")
        assertTrue(LocalTtsModels.deleteAll(dir))
        assertFalse(LocalTtsModels.isReady(dir))
        assertFalse(dir.exists())
    }

    @Test
    fun noticeReadoutFormatterFiltersNoiseAndProtectsPrivacy() {
        val base = NoticeRecord(
            key = "k1",
            packageName = "com.tencent.mm",
            postedAtMs = 1L,
            title = "张三",
            text = "下午三点开会",
            messages = emptyList(),
            conversation = true,
            ongoing = false,
            groupSummary = false,
            foregroundService = false,
            clearable = true,
            category = Notification.CATEGORY_MESSAGE,
            group = false,
            conversationTitle = null,
            silent = false,
        )
        assertFalse(NoticeReadoutFormatter.shouldSkip("com.wangzan101.mika", base))
        assertTrue(NoticeReadoutFormatter.shouldSkip("com.wangzan101.mika", base.copy(packageName = "com.wangzan101.mika")))
        assertTrue(NoticeReadoutFormatter.shouldSkip("com.wangzan101.mika", base.copy(ongoing = true)))
        assertTrue(NoticeReadoutFormatter.shouldSkip("com.wangzan101.mika", base.copy(silent = true)))
        assertTrue(NoticeReadoutFormatter.shouldSkip("com.wangzan101.mika", base.copy(category = Notification.CATEGORY_PROGRESS)))

        val normal = NoticeReadoutFormatter.formatSpeech("微信", "张三", "下午三点开会")
        assertEquals("微信：张三，下午三点开会", normal)

        // 验证码与密码通知自动脱敏，不念出具体数字
        val otp = NoticeReadoutFormatter.formatSpeech("短信", "银行", "您的登录验证码为 884215，切勿泄露")
        assertEquals("收到来自短信的一条隐私通知", otp)
        assertNotNull(otp)

        assertNull(NoticeReadoutFormatter.formatSpeech("微信", "", ""))
    }

    @Test
    fun readAloudRoutesToLocalTtsWhenEnabled() = runBlocking {
        val settings = VoiceSettings(MemoryPrefs()).apply { setUseLocalTts(true) }
        var playedBytes: ByteArray? = null
        var calledLocal = false
        readAloud(
            text = "你好 Mika",
            settings = settings,
            model = { _, _ -> error("online provider should not be called") },
            doubao = { error("doubao should not be called") },
            local = { caps ->
                object : TtsModel {
                    override val name = "local-melotts"
                    override val capabilities = caps
                    override suspend fun synthesize(request: TtsRequest): TtsResponse {
                        calledLocal = true
                        return TtsResponse(Wav.silence(100), "audio/wav")
                    }
                }
            },
            play = { playedBytes = it.bytes },
        )
        assertTrue(calledLocal)
        assertNotNull(playedBytes)
    }

    @Test
    fun splitIntoTtsChunksMakesShortFirstChunkAndRespectsPunctuation() {
        assertTrue(splitIntoTtsChunks("   ").isEmpty())
        val text = "今天天气很好！我们顺便去看看下午三点的会议安排，然后把结果整理成清单发送出去。"
        val chunks = splitIntoTtsChunks(text, firstMaxChars = 24, maxChars = 42)
        assertTrue(chunks.size >= 2)
        assertTrue(chunks.first().length <= 24)
        assertEquals("今天天气很好！", chunks.first())
        assertTrue(chunks.all { it.length <= 42 })
    }

    @Test
    fun kokoroReadinessAndFstsStayIsolatedFromMelo() {
        val kokoroDir = tempFolder.newFolder("kokoro-v11")
        val meloDir = tempFolder.newFolder("melo-zh-en")
        assertFalse(LocalTtsModels.isReady(kokoroDir, LocalTtsModelId.KokoroV11))

        allocateSparse(File(kokoroDir, LocalTtsModels.TOKENS_FILE), LocalTtsModels.MIN_TOKENS_BYTES)
        allocateSparse(File(kokoroDir, LocalTtsModels.KOKORO_LEXICON_ZH), LocalTtsModels.KOKORO_MIN_LEX_ZH_BYTES)
        allocateSparse(File(kokoroDir, LocalTtsModels.KOKORO_LEXICON_US_EN), LocalTtsModels.KOKORO_MIN_LEX_EN_BYTES)
        allocateSparse(File(kokoroDir, LocalTtsModels.KOKORO_VOICES_FILE), LocalTtsModels.KOKORO_MIN_VOICES_BYTES)
        assertFalse(LocalTtsModels.isReady(kokoroDir, LocalTtsModelId.KokoroV11))

        allocateSparse(File(kokoroDir, LocalTtsModels.MODEL_FILE), LocalTtsModels.KOKORO_MIN_MODEL_BYTES)
        assertTrue(LocalTtsModels.isReady(kokoroDir, LocalTtsModelId.KokoroV11))
        assertFalse(LocalTtsModels.isReady(meloDir, LocalTtsModelId.MeloZhEn))

        allocateSparse(File(kokoroDir, "phone-zh.fst"), LocalTtsModels.MIN_FST_BYTES)
        assertTrue(LocalTtsModels.ruleFstPaths(kokoroDir, LocalTtsModelId.KokoroV11).contains("phone-zh.fst"))

        assertTrue(LocalTtsModels.deleteAll(kokoroDir, LocalTtsModelId.KokoroV11))
        assertFalse(LocalTtsModels.isReady(kokoroDir, LocalTtsModelId.KokoroV11))
    }

    private fun allocateSparse(file: File, size: Long) {
        RandomAccessFile(file, "rw").use { it.setLength(size) }
    }
}
