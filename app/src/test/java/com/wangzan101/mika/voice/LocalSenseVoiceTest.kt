package com.wangzan101.mika.voice

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalSenseVoiceTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun cleansSenseVoiceMetaTagsAndSpaces() {
        assertEquals(
            "今天天气不错",
            cleanSenseVoiceText("<|zh|><|NEUTRAL|><|Speech|><|withitn|>今天天气不错"),
        )
        assertEquals(
            "Hello world",
            cleanSenseVoiceText("<|en|><|HAPPY|>  Hello   world  "),
        )
        assertEquals("", cleanSenseVoiceText("<|nospeech|><|BGM|>"))
    }

    @Test
    fun mapsAllAsrLanguagesToSenseVoiceCodes() {
        assertEquals("auto", mapSenseVoiceLanguage(AsrLanguage.Auto))
        assertEquals("zh", mapSenseVoiceLanguage(AsrLanguage.Chinese))
        assertEquals("en", mapSenseVoiceLanguage(AsrLanguage.English))
        assertEquals("ja", mapSenseVoiceLanguage(AsrLanguage.Japanese))
        assertEquals("yue", mapSenseVoiceLanguage(AsrLanguage.Cantonese))
        assertEquals("ko", mapSenseVoiceLanguage(AsrLanguage.Korean))
    }

    @Test
    fun modelReadinessChecksSizeThresholdAndCleanup() {
        val dir = tempFolder.newFolder("sense-voice")
        assertFalse(LocalSpeechModels.isReady(dir))
        assertFalse(LocalSpeechModels.hasVad(dir))

        // 小文件 / 错误页不能算就绪
        File(dir, LocalSpeechModels.TOKENS_FILE).writeText("tiny")
        File(dir, LocalSpeechModels.MODEL_FILE).writeText("bad")
        assertFalse(LocalSpeechModels.isReady(dir))

        // 使用稀疏/固定大小测试文件验证阈值判断，无需真占磁盘 I/O
        allocateSparseFile(File(dir, LocalSpeechModels.TOKENS_FILE), LocalSpeechModels.MIN_TOKENS_BYTES)
        allocateSparseFile(File(dir, LocalSpeechModels.MODEL_FILE), LocalSpeechModels.MIN_MODEL_BYTES)
        assertTrue(LocalSpeechModels.isReady(dir))
        assertFalse(LocalSpeechModels.hasVad(dir))

        allocateSparseFile(File(dir, LocalSpeechModels.VAD_FILE), LocalSpeechModels.MIN_VAD_BYTES)
        assertTrue(LocalSpeechModels.hasVad(dir))

        File(dir, "model.int8.onnx.part").writeText("partial")
        assertTrue(LocalSpeechModels.installedBytes(dir) > LocalSpeechModels.MIN_MODEL_BYTES)

        assertTrue(LocalSpeechModels.deleteAll(dir))
        assertFalse(LocalSpeechModels.isReady(dir))
        assertFalse(LocalSpeechModels.hasVad(dir))
        assertFalse(dir.exists())
    }

    @Test
    fun wavDecodeRoundTripAndInvalidHeaders() {
        val mono = shortArrayOf(0, 1200, -1200, 30000, -30000)
        val encoded = Wav.encode(mono, 16_000)
        val decoded = Wav.decodePcm16(encoded)
        assertNotNull(decoded)
        assertEquals(16_000, decoded!!.second)
        assertArrayEquals(mono, decoded.first)

        // 构造含额外 LIST chunk 的双声道 48kHz WAV（L=1000, R=3000 -> mean=2000）
        val listPayload = ByteArray(4) { 0x41 } // "AAAA"
        val pcmFrames = 2
        val dataBytes = pcmFrames * 2 * 2
        val total = 12 + (8 + 16) + (8 + listPayload.size) + (8 + dataBytes)
        val buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(total - 8)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16)
        buf.putShort(1) // PCM
        buf.putShort(2) // stereo
        buf.putInt(48_000)
        buf.putInt(48_000 * 4)
        buf.putShort(4)
        buf.putShort(16)
        buf.put("LIST".toByteArray(Charsets.US_ASCII))
        buf.putInt(listPayload.size)
        buf.put(listPayload)
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataBytes)
        buf.putShort(1000).putShort(3000)
        buf.putShort(-4000).putShort(-2000)

        val stereo = Wav.decodePcm16(buf.array())
        assertNotNull(stereo)
        assertEquals(48_000, stereo!!.second)
        assertArrayEquals(shortArrayOf(2000, -3000), stereo.first)

        assertNull(Wav.decodePcm16(ByteArray(10)))
        assertNull(Wav.decodePcm16("NOT_RIFF_WAV_DATA_INVALID_HEADER_PADDING_1234".toByteArray()))
    }

    @Test
    fun resampleMono16kPreserves16kAndScalesRates() {
        val src = shortArrayOf(10, 20, 30, 40)
        assertArrayEquals(src, LocalAudioDecoder.resampleMono16k(src, 16_000))
        assertEquals(0, LocalAudioDecoder.resampleMono16k(src, 0).size)

        // 48kHz -> 16kHz 长度缩为约 1/3
        val rate48k = ShortArray(480) { i -> (i * 10).toShort() }
        val resampled = LocalAudioDecoder.resampleMono16k(rate48k, 48_000)
        assertEquals(160, resampled.size)
        assertEquals(0, resampled.first().toInt())
    }

    private fun allocateSparseFile(file: File, size: Long) {
        RandomAccessFile(file, "rw").use { it.setLength(size) }
    }
}
