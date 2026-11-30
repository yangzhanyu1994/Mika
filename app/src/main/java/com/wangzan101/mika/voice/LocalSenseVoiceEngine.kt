package com.wangzan101.mika.voice

import android.content.Context
import android.os.Process
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import com.wangzan101.mika.core.model.ModelError
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext

private val SENSEVOICE_META_TAG_REGEX = Regex("""<\|[^|>]+\|>""")
private val MULTI_SPACE_REGEX = Regex("""[ \t]{2,}""")

/** 清理 SenseVoice 输出里附带的 `<|zh|>`, `<|NEUTRAL|>`, `<|Speech|>`, `<|withitn|>` 等控制标签。 */
internal fun cleanSenseVoiceText(raw: String): String =
    raw.replace(SENSEVOICE_META_TAG_REGEX, "")
        .replace(MULTI_SPACE_REGEX, " ")
        .trim()

/** 将 [AsrLanguage] 映射成 SenseVoice 识别配置使用的语言字符串。 */
internal fun mapSenseVoiceLanguage(language: AsrLanguage): String = when (language) {
    AsrLanguage.Auto -> "auto"
    AsrLanguage.Chinese -> "zh"
    AsrLanguage.English -> "en"
    AsrLanguage.Japanese -> "ja"
    AsrLanguage.Cantonese -> "yue"
    AsrLanguage.Korean -> "ko"
}

/**
 * 基于官方 `sherpa-onnx` 的手机本机离线语音识别引擎：
 * - `SenseVoice INT8` 负责中文/英文/日语/韩语/粤语识别及自动标点逆正则（ITN）；
 * - 若本地已有 `silero_vad.onnx` 且音频超过 1.5 秒，先做人声切段再解码，减少静音和底噪误识别。
 */
object LocalSenseVoiceEngine {
    private const val VAD_WINDOW_SIZE = 512
    private const val MAX_CHUNK_SAMPLES = Wav.RATE * 25
    private const val VAD_MIN_AUDIO_SAMPLES = Wav.RATE * 3 / 2

    private val lock = Any()
    private var cachedKey: String? = null
    private var recognizer: OfflineRecognizer? = null

    /** 专属低优先级单线程调度器：避免推理抢占 Compose 主渲染线程与 120Hz 动画核心。 */
    private val asrDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            runnable.run()
        }, "mika-local-asr").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    suspend fun recognizePcm16Suspend(
        context: Context,
        pcm16: ShortArray,
        sampleRate: Int = Wav.RATE,
        language: AsrLanguage = AsrLanguage.Auto,
    ): String = withContext(asrDispatcher) {
        recognizePcm16(context, pcm16, sampleRate, language)
    }

    fun recognizePcm16(
        context: Context,
        pcm16: ShortArray,
        sampleRate: Int = Wav.RATE,
        language: AsrLanguage = AsrLanguage.Auto,
    ): String {
        val dir = LocalSpeechModels.dir(context)
        if (!LocalSpeechModels.isReady(dir)) {
            throw ModelError.BadResponse("SenseVoice model is not downloaded")
        }
        val mono16k = LocalAudioDecoder.resampleMono16k(pcm16, sampleRate)
        if (mono16k.isEmpty()) return ""
        val samples = FloatArray(mono16k.size) { i -> mono16k[i] / 32768f }
        return try {
            val segments = segmentSpeech(dir, samples)
            val rec = getOrCreateRecognizer(dir, mapSenseVoiceLanguage(language))
            val parts = segments.mapNotNull { seg ->
                if (seg.isEmpty()) return@mapNotNull null
                val stream = rec.createStream()
                val text = try {
                    stream.acceptWaveform(seg, Wav.RATE)
                    rec.decode(stream)
                    cleanSenseVoiceText(rec.getResult(stream).text)
                } finally {
                    stream.release()
                }
                text.takeIf { it.isNotEmpty() }
            }
            joinAsr(parts)
        } catch (e: ModelError) {
            throw e
        } catch (t: Throwable) {
            throw ModelError.BadResponse(t.message ?: "Local speech recognition failed", t)
        }
    }

    fun release() {
        synchronized(lock) {
            runCatching { recognizer?.release() }
            recognizer = null
            cachedKey = null
        }
    }

    private fun getOrCreateRecognizer(dir: File, lang: String): OfflineRecognizer = synchronized(lock) {
        val modelFile = File(dir, LocalSpeechModels.MODEL_FILE)
        val tokensFile = File(dir, LocalSpeechModels.TOKENS_FILE)
        val key = "${dir.absolutePath}|$lang|${modelFile.lastModified()}|${tokensFile.lastModified()}"
        val current = recognizer
        if (current != null && cachedKey == key) return@synchronized current
        runCatching { current?.release() }
        val threads = 2
        val config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = Wav.RATE, featureDim = 80),
            modelConfig = OfflineModelConfig(
                senseVoice = OfflineSenseVoiceModelConfig(
                    model = modelFile.absolutePath,
                    language = lang,
                    useInverseTextNormalization = true,
                ),
                tokens = tokensFile.absolutePath,
                numThreads = threads,
                provider = "cpu",
                debug = false,
            ),
            decodingMethod = "greedy_search",
        )
        val created = OfflineRecognizer(assetManager = null, config = config)
        recognizer = created
        cachedKey = key
        created
    }

    private fun segmentSpeech(dir: File, samples: FloatArray): List<FloatArray> {
        val vadFile = File(dir, LocalSpeechModels.VAD_FILE)
        if (!LocalSpeechModels.validFile(vadFile, LocalSpeechModels.MIN_VAD_BYTES) || samples.size <= VAD_MIN_AUDIO_SAMPLES) {
            return chunkFixed(samples)
        }
        val vad = runCatching {
            Vad(
                assetManager = null,
                config = VadModelConfig(
                    sileroVadModelConfig = SileroVadModelConfig(
                        model = vadFile.absolutePath,
                        threshold = 0.5f,
                        minSilenceDuration = 0.35f,
                        minSpeechDuration = 0.2f,
                        windowSize = VAD_WINDOW_SIZE,
                        maxSpeechDuration = 25.0f,
                    ),
                    sampleRate = Wav.RATE,
                    numThreads = 1,
                    provider = "cpu",
                    debug = false,
                ),
            )
        }.getOrNull() ?: return chunkFixed(samples)

        return try {
            val segments = ArrayList<FloatArray>()
            var offset = 0
            while (offset < samples.size) {
                val end = minOf(offset + VAD_WINDOW_SIZE, samples.size)
                val len = end - offset
                val frame = if (len == VAD_WINDOW_SIZE) {
                    samples.copyOfRange(offset, end)
                } else {
                    FloatArray(VAD_WINDOW_SIZE).also { samples.copyInto(it, 0, offset, end) }
                }
                vad.acceptWaveform(frame)
                while (!vad.empty()) {
                    val seg = vad.front().samples
                    vad.pop()
                    if (seg.isNotEmpty()) segments.add(seg)
                }
                offset += VAD_WINDOW_SIZE
            }
            vad.flush()
            while (!vad.empty()) {
                val seg = vad.front().samples
                vad.pop()
                if (seg.isNotEmpty()) segments.add(seg)
            }
            // 若 VAD 未检出（极轻声/短句），兜底按固定窗切分让 SenseVoice 直接尝试
            if (segments.isEmpty()) chunkFixed(samples) else segments
        } finally {
            runCatching { vad.release() }
        }
    }

    private fun chunkFixed(samples: FloatArray): List<FloatArray> {
        if (samples.size <= MAX_CHUNK_SAMPLES) return listOf(samples)
        val out = ArrayList<FloatArray>((samples.size + MAX_CHUNK_SAMPLES - 1) / MAX_CHUNK_SAMPLES)
        var start = 0
        while (start < samples.size) {
            val end = minOf(start + MAX_CHUNK_SAMPLES, samples.size)
            out.add(samples.copyOfRange(start, end))
            start = end
        }
        return out
    }
}
