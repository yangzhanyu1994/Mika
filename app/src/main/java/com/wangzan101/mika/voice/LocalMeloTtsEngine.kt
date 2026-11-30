package com.wangzan101.mika.voice

import android.content.Context
import android.os.Process
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import com.wangzan101.mika.core.model.ModelError
import com.wangzan101.mika.core.model.TtsCapabilities
import com.wangzan101.mika.core.model.TtsModel
import com.wangzan101.mika.core.model.TtsRequest
import com.wangzan101.mika.core.model.TtsResponse
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.roundToInt
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private val MD_LINK_REGEX = Regex("""\[([^\]]+)]\([^)]+\)""")
private val URL_REGEX = Regex("""https?://\S+""")
private val CODE_FENCE_REGEX = Regex("""```[\s\S]*?```""")
private val INLINE_CODE_REGEX = Regex("""`([^`]+)`""")
private val HEADING_BULLET_REGEX = Regex("""(?m)^\s*(?:#{1,6}\s+|[-*+]\s+|\d+\.\s+)""")
private val MD_EMPHASIS_REGEX = Regex("""[*_~]{1,3}""")
private val MULTI_NL_OR_SPACE_REGEX = Regex("""\s+""")

private val STRONG_SENTENCE_END = setOf('。', '！', '？', '；', '!', '?', ';', '\n')
private val SOFT_PAUSE = setOf('，', '、', ',', '：', ':')

/** 清理 Markdown 与网页链接，让本机离线 TTS 读起来自然不念符号。 */
internal fun cleanTextForLocalTts(raw: String): String = raw
    .replace(CODE_FENCE_REGEX, " 代码段 ")
    .replace(MD_LINK_REGEX, "$1")
    .replace(URL_REGEX, " ")
    .replace(INLINE_CODE_REGEX, "$1")
    .replace(HEADING_BULLET_REGEX, "")
    .replace(MD_EMPHASIS_REGEX, "")
    .replace(MULTI_NL_OR_SPACE_REGEX, " ")
    .trim()

/**
 * 将长文本切分为流式短句（首句不超过 [firstMaxChars]，其余不超过 [maxChars]），
 * 让首句能在极短时间内先开口发声，同时保留句末停顿自然。
 */
internal fun splitIntoTtsChunks(
    raw: String,
    firstMaxChars: Int = 24,
    maxChars: Int = 42,
): List<String> {
    val text = raw.trim()
    if (text.isEmpty()) return emptyList()
    val chunks = ArrayList<String>()
    var start = 0
    while (start < text.length) {
        while (start < text.length && text[start].isWhitespace()) start++
        if (start >= text.length) break
        val cap = if (chunks.isEmpty()) firstMaxChars.coerceAtLeast(8) else maxChars.coerceAtLeast(12)
        val remaining = text.length - start
        if (remaining <= cap) {
            chunks += text.substring(start).trim()
            break
        }
        val windowEnd = start + cap
        var cut = -1
        val strongFloor = start + minOf(4, cap / 3)
        for (i in windowEnd - 1 downTo strongFloor) {
            if (text[i] in STRONG_SENTENCE_END) {
                cut = i + 1
                break
            }
        }
        if (cut < 0) {
            for (i in windowEnd - 1 downTo start + (cap / 3)) {
                if (text[i] in SOFT_PAUSE) {
                    cut = i + 1
                    break
                }
            }
        }
        if (cut < 0) {
            for (i in windowEnd - 1 downTo start + (cap / 2)) {
                if (text[i].isWhitespace()) {
                    cut = i + 1
                    break
                }
            }
        }
        if (cut <= start) cut = windowEnd
        val part = text.substring(start, cut).trim()
        if (part.isNotEmpty()) chunks += part
        start = cut
    }
    return chunks
}

/**
 * 基于官方 `sherpa-onnx` 的手机本机离线中英混读语音合成引擎（支持 Kokoro v1.1 与 MeloTTS INT8）：
 * - 全程运行在低优先级单线程后台调度器（[Process.THREAD_PRIORITY_BACKGROUND]，2 线程推理），不抢占 UI 动画线程；
 * - 支持按短句边合成边喂给 [VoicePlayer.playPcmStream] 实时播放，首句极速开口、停止瞬间打断。
 */
object LocalMeloTtsEngine {
    private val lock = Any()
    private var cachedKey: String? = null
    private var tts: OfflineTts? = null

    private val ttsDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            runnable.run()
        }, "mika-local-tts").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    /** 流式边算边播：在低优先级后台逐句合成并实时写入 AudioTrack。 */
    suspend fun streamSpeech(
        context: Context,
        text: String,
        preferredModel: LocalTtsModelId = LocalTtsModelId.KokoroV11,
        speakerId: Int = LocalTtsModels.DEFAULT_KOKORO_SPEAKER_ID,
        speed: Float = 1.0f,
        player: VoicePlayer,
    ): Boolean {
        val app = context.applicationContext
        val modelId = LocalTtsModels.resolveReadyModel(app, preferredModel)
            ?: throw ModelError.BadResponse("Local TTS model is not downloaded")
        val cleaned = cleanTextForLocalTts(text)
        if (cleaned.isEmpty()) return false
        val chunks = splitIntoTtsChunks(cleaned)
        if (chunks.isEmpty()) return false

        val dir = LocalTtsModels.dir(app, modelId)
        val safeSpeed = speed.coerceIn(0.5f, 2.0f)
        val sid = if (modelId == LocalTtsModelId.KokoroV11) speakerId.coerceAtLeast(0) else 0
        val sampleRate = withContext(ttsDispatcher) {
            getOrCreate(dir, modelId).sampleRate()
        }

        return player.playPcmStream(sampleRate) { writeChunk ->
            for (chunk in chunks) {
                currentCoroutineContext().ensureActive()
                val pcm16 = withContext(ttsDispatcher) {
                    val engine = getOrCreate(dir, modelId)
                    val audio = engine.generate(text = chunk, sid = sid, speed = safeSpeed)
                    toPcm16(audio.samples)
                }
                currentCoroutineContext().ensureActive()
                writeChunk(pcm16)
            }
        }
    }

    /** 挂起版整段 WAV 合成（自动切到低优先级后台线程，供 `TtsModel` 接口与文件导出使用）。 */
    suspend fun synthesizeWavSuspend(
        context: Context,
        text: String,
        preferredModel: LocalTtsModelId = LocalTtsModelId.KokoroV11,
        speakerId: Int = LocalTtsModels.DEFAULT_KOKORO_SPEAKER_ID,
        speed: Float = 1.0f,
    ): TtsResponse = withContext(ttsDispatcher) {
        synthesizeWav(context, text, preferredModel, speakerId, speed)
    }

    fun synthesizeWav(
        context: Context,
        text: String,
        preferredModel: LocalTtsModelId = LocalTtsModelId.KokoroV11,
        speakerId: Int = LocalTtsModels.DEFAULT_KOKORO_SPEAKER_ID,
        speed: Float = 1.0f,
    ): TtsResponse {
        val app = context.applicationContext
        val modelId = LocalTtsModels.resolveReadyModel(app, preferredModel)
            ?: throw ModelError.BadResponse("Local TTS model is not downloaded")
        val dir = LocalTtsModels.dir(app, modelId)
        val cleaned = cleanTextForLocalTts(text)
        if (cleaned.isEmpty()) return TtsResponse(Wav.silence(100), "audio/wav")

        val safeSpeed = speed.coerceIn(0.5f, 2.0f)
        val sid = if (modelId == LocalTtsModelId.KokoroV11) speakerId.coerceAtLeast(0) else 0
        return try {
            val engine = getOrCreate(dir, modelId)
            val audio = engine.generate(text = cleaned, sid = sid, speed = safeSpeed)
            TtsResponse(Wav.encode(toPcm16(audio.samples), audio.sampleRate), "audio/wav")
        } catch (e: ModelError) {
            throw e
        } catch (t: Throwable) {
            throw ModelError.BadResponse(t.message ?: "Local speech synthesis failed", t)
        }
    }

    fun release() {
        synchronized(lock) {
            runCatching { tts?.release() }
            tts = null
            cachedKey = null
        }
    }

    private fun toPcm16(samples: FloatArray): ShortArray = ShortArray(samples.size) { i ->
        (samples[i].coerceIn(-1f, 1f) * 32767f).roundToInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }

    private fun getOrCreate(dir: File, modelId: LocalTtsModelId): OfflineTts = synchronized(lock) {
        val modelFile = File(dir, LocalTtsModels.MODEL_FILE)
        val ruleFsts = LocalTtsModels.ruleFstPaths(dir, modelId)
        val key = "${modelId.wire}|${dir.absolutePath}|${modelFile.lastModified()}|${ruleFsts.hashCode()}"
        val current = tts
        if (current != null && cachedKey == key) return@synchronized current
        runCatching { current?.release() }

        val modelConfig = when (modelId) {
            LocalTtsModelId.KokoroV11 -> OfflineTtsModelConfig(
                kokoro = OfflineTtsKokoroModelConfig(
                    model = modelFile.absolutePath,
                    voices = File(dir, LocalTtsModels.KOKORO_VOICES_FILE).absolutePath,
                    tokens = File(dir, LocalTtsModels.TOKENS_FILE).absolutePath,
                    lexicon = listOf(
                        File(dir, LocalTtsModels.KOKORO_LEXICON_US_EN).absolutePath,
                        File(dir, LocalTtsModels.KOKORO_LEXICON_ZH).absolutePath,
                    ).joinToString(","),
                    dataDir = "",
                ),
                numThreads = 2,
                debug = false,
                provider = "cpu",
            )
            LocalTtsModelId.MeloZhEn -> OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = modelFile.absolutePath,
                    lexicon = File(dir, LocalTtsModels.LEXICON_FILE).absolutePath,
                    tokens = File(dir, LocalTtsModels.TOKENS_FILE).absolutePath,
                ),
                numThreads = 2,
                debug = false,
                provider = "cpu",
            )
        }
        val config = OfflineTtsConfig(
            model = modelConfig,
            ruleFsts = ruleFsts,
            maxNumSentences = 1,
        )
        val created = OfflineTts(assetManager = null, config = config)
        tts = created
        cachedKey = key
        created
    }
}

/** 适配 Mika [TtsModel] 接口的本机离线朗读模型包装，所有合成强制调度至低优先级后台线程。 */
class LocalMeloTtsModel(
    context: Context,
    override val capabilities: TtsCapabilities,
    private val modelId: LocalTtsModelId = LocalTtsModelId.KokoroV11,
    private val speakerId: Int = LocalTtsModels.DEFAULT_KOKORO_SPEAKER_ID,
    private val defaultSpeed: Float = 1.0f,
) : TtsModel {
    override val name: String = modelId.wire
    private val app = context.applicationContext

    override suspend fun synthesize(request: TtsRequest): TtsResponse {
        val speed = request.speed ?: defaultSpeed
        return LocalMeloTtsEngine.synthesizeWavSuspend(
            app,
            request.text.take(capabilities.maxChars),
            preferredModel = modelId,
            speakerId = speakerId,
            speed = speed,
        )
    }
}
