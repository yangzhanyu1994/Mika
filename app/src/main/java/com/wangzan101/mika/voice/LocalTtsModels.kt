package com.wangzan101.mika.voice

import android.content.Context
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 支持按需下载的本机离线 TTS 模型家族。 */
enum class LocalTtsModelId(val wire: String, val dirName: String, val approxSizeMb: Int) {
    /** Kokoro v1.1 中英多音色 INT8（Apache-2.0），韵律自然、支持多男女声，无需 espeak-ng。 */
    KokoroV11("kokoro-v11", "kokoro-v11", 168),

    /** MeloTTS 中英混读 INT8（MIT），体积更小。 */
    MeloZhEn("melo-zh-en", "melo-zh-en", 58),
    ;

    companion object {
        fun of(wire: String?): LocalTtsModelId = entries.firstOrNull { it.wire == wire } ?: KokoroV11
    }
}

/** Kokoro v1.1 精选中文男女音色（sid 对应上游 `generate_voices_bin.py` 排序）。 */
data class KokoroSpeaker(val id: Int, val labelKey: String)

/**
 * 本机离线 TTS 模型目录、产物清单与完整性检查。
 * 复用随 APK 打包的 `sherpa-onnx` v2.0.3，支持 Kokoro v1.1 与 MeloTTS 双模型并存或任选其一。
 */
object LocalTtsModels {
    const val MODEL_FILE = "model.int8.onnx"
    const val LEXICON_FILE = "lexicon.txt"
    const val TOKENS_FILE = "tokens.txt"

    const val KOKORO_VOICES_FILE = "voices.bin"
    const val KOKORO_LEXICON_ZH = "lexicon-zh.txt"
    const val KOKORO_LEXICON_US_EN = "lexicon-us-en.txt"

    const val MIN_MODEL_BYTES = 30L * 1024 * 1024
    const val MIN_LEXICON_BYTES = 1L * 1024 * 1024
    const val MIN_TOKENS_BYTES = 200L
    const val MIN_FST_BYTES = 5L * 1024

    const val KOKORO_MIN_MODEL_BYTES = 60L * 1024 * 1024
    const val KOKORO_MIN_VOICES_BYTES = 20L * 1024 * 1024
    const val KOKORO_MIN_LEX_ZH_BYTES = 500L * 1024
    const val KOKORO_MIN_LEX_EN_BYTES = 1L * 1024 * 1024

    const val APPROX_SIZE_MB = 58
    const val DEFAULT_KOKORO_SPEAKER_ID = 3

    val KOKORO_SPEAKERS = listOf(
        KokoroSpeaker(3, "voice_kokoro_spk_1"),
        KokoroSpeaker(18, "voice_kokoro_spk_2"),
        KokoroSpeaker(30, "voice_kokoro_spk_3"),
        KokoroSpeaker(53, "voice_kokoro_spk_4"),
        KokoroSpeaker(65, "voice_kokoro_spk_5"),
        KokoroSpeaker(78, "voice_kokoro_spk_6"),
    )

    internal val FST_FILES = listOf("phone.fst", "date.fst", "number.fst", "new_heteronym.fst")
    internal val KOKORO_FST_FILES = listOf("phone-zh.fst", "date-zh.fst", "number-zh.fst")

    private val meloAllFiles = setOf(MODEL_FILE, LEXICON_FILE, TOKENS_FILE) + FST_FILES
    private val kokoroAllFiles = setOf(MODEL_FILE, KOKORO_VOICES_FILE, TOKENS_FILE, KOKORO_LEXICON_ZH, KOKORO_LEXICON_US_EN) + KOKORO_FST_FILES

    private val readyCache = ConcurrentHashMap<String, Boolean>()

    private fun meloUrls(fileName: String) = listOf(
        "https://hf-mirror.com/csukuangfj/vits-melo-tts-zh_en/resolve/main/$fileName",
        "https://huggingface.co/csukuangfj/vits-melo-tts-zh_en/resolve/main/$fileName",
    )

    private fun kokoroUrls(fileName: String) = listOf(
        "https://hf-mirror.com/csukuangfj/kokoro-int8-multi-lang-v1_1/resolve/main/$fileName",
        "https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_1/resolve/main/$fileName",
    )

    internal val ARTIFACTS = listOf(
        LocalSpeechModels.Artifact(TOKENS_FILE, MIN_TOKENS_BYTES, meloUrls(TOKENS_FILE), required = true),
        LocalSpeechModels.Artifact(LEXICON_FILE, MIN_LEXICON_BYTES, meloUrls(LEXICON_FILE), required = true),
        LocalSpeechModels.Artifact(MODEL_FILE, MIN_MODEL_BYTES, meloUrls(MODEL_FILE), required = true),
    ) + FST_FILES.map { f ->
        LocalSpeechModels.Artifact(f, MIN_FST_BYTES, meloUrls(f), required = false)
    }

    internal val KOKORO_ARTIFACTS = listOf(
        LocalSpeechModels.Artifact(TOKENS_FILE, MIN_TOKENS_BYTES, kokoroUrls(TOKENS_FILE), required = true),
        LocalSpeechModels.Artifact(KOKORO_LEXICON_ZH, KOKORO_MIN_LEX_ZH_BYTES, kokoroUrls(KOKORO_LEXICON_ZH), required = true),
        LocalSpeechModels.Artifact(KOKORO_LEXICON_US_EN, KOKORO_MIN_LEX_EN_BYTES, kokoroUrls(KOKORO_LEXICON_US_EN), required = true),
        LocalSpeechModels.Artifact(KOKORO_VOICES_FILE, KOKORO_MIN_VOICES_BYTES, kokoroUrls(KOKORO_VOICES_FILE), required = true),
        LocalSpeechModels.Artifact(MODEL_FILE, KOKORO_MIN_MODEL_BYTES, kokoroUrls(MODEL_FILE), required = true),
    ) + KOKORO_FST_FILES.map { f ->
        LocalSpeechModels.Artifact(f, MIN_FST_BYTES, kokoroUrls(f), required = false)
    }

    internal fun artifactsFor(modelId: LocalTtsModelId) = when (modelId) {
        LocalTtsModelId.KokoroV11 -> KOKORO_ARTIFACTS
        LocalTtsModelId.MeloZhEn -> ARTIFACTS
    }

    fun dir(context: Context): File = dir(context, LocalTtsModelId.MeloZhEn)

    fun dir(context: Context, modelId: LocalTtsModelId): File =
        File(context.applicationContext.filesDir, "tts-models/${modelId.dirName}")

    fun isReady(context: Context): Boolean = isAnyReady(context)

    fun isAnyReady(context: Context): Boolean = LocalTtsModelId.entries.any { isReady(context, it) }

    fun resolveReadyModel(context: Context, preferred: LocalTtsModelId): LocalTtsModelId? {
        if (isReady(context, preferred)) return preferred
        return LocalTtsModelId.entries.firstOrNull { it != preferred && isReady(context, it) }
    }

    fun isReady(context: Context, modelId: LocalTtsModelId): Boolean {
        val target = dir(context, modelId)
        val cacheKey = "${modelId.wire}|${target.absolutePath}"
        readyCache[cacheKey]?.let { return it }
        return isReady(target, modelId).also { readyCache[cacheKey] = it }
    }

    fun isReady(dir: File): Boolean = isReady(dir, LocalTtsModelId.MeloZhEn)

    fun isReady(dir: File, modelId: LocalTtsModelId): Boolean = when (modelId) {
        LocalTtsModelId.MeloZhEn ->
            LocalSpeechModels.validFile(File(dir, MODEL_FILE), MIN_MODEL_BYTES) &&
                LocalSpeechModels.validFile(File(dir, LEXICON_FILE), MIN_LEXICON_BYTES) &&
                LocalSpeechModels.validFile(File(dir, TOKENS_FILE), MIN_TOKENS_BYTES)
        LocalTtsModelId.KokoroV11 ->
            LocalSpeechModels.validFile(File(dir, MODEL_FILE), KOKORO_MIN_MODEL_BYTES) &&
                LocalSpeechModels.validFile(File(dir, KOKORO_VOICES_FILE), KOKORO_MIN_VOICES_BYTES) &&
                LocalSpeechModels.validFile(File(dir, KOKORO_LEXICON_ZH), KOKORO_MIN_LEX_ZH_BYTES) &&
                LocalSpeechModels.validFile(File(dir, KOKORO_LEXICON_US_EN), KOKORO_MIN_LEX_EN_BYTES) &&
                LocalSpeechModels.validFile(File(dir, TOKENS_FILE), MIN_TOKENS_BYTES)
    }

    fun ruleFstPaths(dir: File, modelId: LocalTtsModelId = LocalTtsModelId.MeloZhEn): String {
        val list = if (modelId == LocalTtsModelId.KokoroV11) KOKORO_FST_FILES else FST_FILES
        return list.map { File(dir, it) }
            .filter { LocalSpeechModels.validFile(it, MIN_FST_BYTES) }
            .joinToString(",") { it.absolutePath }
    }

    fun installedBytes(context: Context, modelId: LocalTtsModelId = LocalTtsModelId.MeloZhEn): Long =
        installedBytes(dir(context, modelId), modelId)

    fun installedBytes(dir: File, modelId: LocalTtsModelId = LocalTtsModelId.MeloZhEn): Long {
        val known = if (modelId == LocalTtsModelId.KokoroV11) kokoroAllFiles else meloAllFiles
        return known.map { File(dir, it) }.filter { it.isFile }.sumOf { it.length() }
    }

    fun deleteAll(context: Context, modelId: LocalTtsModelId = LocalTtsModelId.MeloZhEn): Boolean =
        deleteAll(dir(context, modelId), modelId)

    fun deleteAll(dir: File, modelId: LocalTtsModelId = LocalTtsModelId.MeloZhEn): Boolean {
        val known = if (modelId == LocalTtsModelId.KokoroV11) kokoroAllFiles else meloAllFiles
        if (!dir.exists()) {
            invalidateCache()
            return true
        }
        var allOk = true
        for (f in dir.listFiles().orEmpty()) {
            if (f.isFile && (f.name in known || f.name.endsWith(".part"))) {
                if (!f.delete()) allOk = false
            }
        }
        if (dir.listFiles().isNullOrEmpty()) dir.delete()
        invalidateCache()
        return allOk
    }

    fun invalidateCache() = readyCache.clear()
}

/** 管理 Kokoro v1.1 与 MeloTTS 离线朗读模型的按需后台下载、取消与清理。 */
object LocalTtsModelManager {
    private val _activeModel = MutableStateFlow<LocalTtsModelId?>(null)
    val activeModel: StateFlow<LocalTtsModelId?> = _activeModel.asStateFlow()

    private val _state = MutableStateFlow<LocalModelDownloadState>(LocalModelDownloadState.Idle)
    val state: StateFlow<LocalModelDownloadState> = _state.asStateFlow()

    private val lock = Any()
    private val mirrorScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var mirrorJob: Job? = null
    private var activeDownloader: ModelArtifactDownloader? = null

    fun startDownload(
        context: Context,
        modelId: LocalTtsModelId = LocalTtsModelId.KokoroV11,
        onReady: () -> Unit = {},
    ) {
        synchronized(lock) {
            if (_state.value is LocalModelDownloadState.Downloading) return
            mirrorJob?.cancel()
            _activeModel.value = modelId
            val downloader = ModelArtifactDownloader(
                artifacts = LocalTtsModels.artifactsFor(modelId),
                dirProvider = { LocalTtsModels.dir(it, modelId) },
                readyCheck = { LocalTtsModels.isReady(it, modelId) },
                onBeforeRemove = LocalMeloTtsEngine::release,
                onAfterChange = LocalTtsModels::invalidateCache,
            )
            activeDownloader = downloader
            downloader.startDownload(context) {
                _activeModel.value = null
                _state.value = LocalModelDownloadState.Idle
                onReady()
            }
            mirrorJob = mirrorScope.launch {
                downloader.state.collect { s ->
                    if (activeDownloader === downloader) {
                        _state.value = s
                        if (s !is LocalModelDownloadState.Downloading && _activeModel.value != null && s is LocalModelDownloadState.Idle) {
                            _activeModel.value = null
                        }
                    }
                }
            }
        }
    }

    fun cancel() {
        synchronized(lock) {
            mirrorJob?.cancel()
            mirrorJob = null
            activeDownloader?.cancel()
            activeDownloader = null
            _activeModel.value = null
            _state.value = LocalModelDownloadState.Idle
        }
    }

    fun remove(context: Context, modelId: LocalTtsModelId = LocalTtsModelId.MeloZhEn) {
        synchronized(lock) {
            if (_activeModel.value == modelId) {
                mirrorJob?.cancel()
                mirrorJob = null
                activeDownloader?.cancel()
                activeDownloader = null
                _activeModel.value = null
            }
        }
        LocalMeloTtsEngine.release()
        LocalTtsModels.deleteAll(context, modelId)
        _state.value = LocalModelDownloadState.Idle
    }
}
