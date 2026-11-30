package com.wangzan101.mika.voice

import android.content.Context
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import com.wangzan101.mika.core.model.ModelError
import com.wangzan101.mika.core.model.TtsCapabilities
import com.wangzan101.mika.core.model.TtsModel
import com.wangzan101.mika.core.model.TtsRequest
import com.wangzan101.mika.core.model.TtsResponse
import java.io.File
import kotlin.math.roundToInt

private val MD_LINK_REGEX = Regex("""\[([^\]]+)]\([^)]+\)""")
private val URL_REGEX = Regex("""https?://\S+""")
private val CODE_FENCE_REGEX = Regex("""```[\s\S]*?```""")
private val INLINE_CODE_REGEX = Regex("""`([^`]+)`""")
private val HEADING_BULLET_REGEX = Regex("""(?m)^\s*(?:#{1,6}\s+|[-*+]\s+|\d+\.\s+)""")
private val MD_EMPHASIS_REGEX = Regex("""[*_~]{1,3}""")
private val MULTI_NL_OR_SPACE_REGEX = Regex("""\s+""")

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

/** 基于官方 `sherpa-onnx` 的手机本机离线中英混读语音合成引擎（MeloTTS VITS INT8）。 */
object LocalMeloTtsEngine {
    private val lock = Any()
    private var cachedKey: String? = null
    private var tts: OfflineTts? = null

    fun synthesizeWav(context: Context, text: String, speed: Float = 1.0f): TtsResponse {
        val dir = LocalTtsModels.dir(context)
        if (!LocalTtsModels.isReady(dir)) {
            throw ModelError.BadResponse("Local TTS model is not downloaded")
        }
        val cleaned = cleanTextForLocalTts(text)
        if (cleaned.isEmpty()) return TtsResponse(Wav.silence(100), "audio/wav")

        val safeSpeed = speed.coerceIn(0.5f, 2.0f)
        return try {
            val engine = getOrCreate(dir)
            val audio = synchronized(lock) {
                engine.generate(text = cleaned, sid = 0, speed = safeSpeed)
            }
            val pcm16 = ShortArray(audio.samples.size) { i ->
                (audio.samples[i].coerceIn(-1f, 1f) * 32767f).roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
            TtsResponse(Wav.encode(pcm16, audio.sampleRate), "audio/wav")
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

    private fun getOrCreate(dir: File): OfflineTts = synchronized(lock) {
        val modelFile = File(dir, LocalTtsModels.MODEL_FILE)
        val lexiconFile = File(dir, LocalTtsModels.LEXICON_FILE)
        val tokensFile = File(dir, LocalTtsModels.TOKENS_FILE)
        val ruleFsts = LocalTtsModels.ruleFstPaths(dir)
        val key = "${dir.absolutePath}|${modelFile.lastModified()}|${ruleFsts.hashCode()}"
        val current = tts
        if (current != null && cachedKey == key) return@synchronized current
        runCatching { current?.release() }

        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        val config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = modelFile.absolutePath,
                    lexicon = lexiconFile.absolutePath,
                    tokens = tokensFile.absolutePath,
                ),
                numThreads = threads,
                debug = false,
                provider = "cpu",
            ),
            ruleFsts = ruleFsts,
            maxNumSentences = 1,
        )
        val created = OfflineTts(assetManager = null, config = config)
        tts = created
        cachedKey = key
        created
    }
}

/** 适配 Mika [TtsModel] 接口的本机离线朗读模型包装，供 [readAloud] 和 [speak] 统一调度。 */
class LocalMeloTtsModel(
    context: Context,
    override val capabilities: TtsCapabilities,
) : TtsModel {
    override val name: String = "local-melotts"
    private val app = context.applicationContext

    override suspend fun synthesize(request: TtsRequest): TtsResponse {
        val speed = request.speed ?: 1.0f
        return LocalMeloTtsEngine.synthesizeWav(app, request.text.take(capabilities.maxChars), speed)
    }
}
