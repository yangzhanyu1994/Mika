package com.wangzan101.mika.voice

import android.content.Context
import java.io.File
import kotlinx.coroutines.flow.StateFlow

/**
 * 本机离线 TTS（MeloTTS 中英混读 INT8，MIT 协议）的目录、产物清单与完整性检查。
 * 复用已随 APK 打包的 `sherpa-onnx` v2.0.3 原生引擎，仅按需下载约 58 MB 模型权重。
 */
object LocalTtsModels {
    const val MODEL_FILE = "model.int8.onnx"
    const val LEXICON_FILE = "lexicon.txt"
    const val TOKENS_FILE = "tokens.txt"

    const val MIN_MODEL_BYTES = 30L * 1024 * 1024
    const val MIN_LEXICON_BYTES = 1L * 1024 * 1024
    const val MIN_TOKENS_BYTES = 200L
    const val MIN_FST_BYTES = 5L * 1024

    const val APPROX_SIZE_MB = 58

    internal val FST_FILES = listOf("phone.fst", "date.fst", "number.fst", "new_heteronym.fst")
    private val ALL_FILES = setOf(MODEL_FILE, LEXICON_FILE, TOKENS_FILE) + FST_FILES

    private fun urlsFor(fileName: String): List<String> = listOf(
        "https://hf-mirror.com/csukuangfj/vits-melo-tts-zh_en/resolve/main/$fileName",
        "https://huggingface.co/csukuangfj/vits-melo-tts-zh_en/resolve/main/$fileName",
    )

    internal val ARTIFACTS = listOf(
        LocalSpeechModels.Artifact(TOKENS_FILE, MIN_TOKENS_BYTES, urlsFor(TOKENS_FILE), required = true),
        LocalSpeechModels.Artifact(LEXICON_FILE, MIN_LEXICON_BYTES, urlsFor(LEXICON_FILE), required = true),
        LocalSpeechModels.Artifact(MODEL_FILE, MIN_MODEL_BYTES, urlsFor(MODEL_FILE), required = true),
    ) + FST_FILES.map { f ->
        LocalSpeechModels.Artifact(f, MIN_FST_BYTES, urlsFor(f), required = false)
    }

    fun dir(context: Context): File = File(context.applicationContext.filesDir, "tts-models/melo-zh-en")

    fun isReady(context: Context): Boolean = isReady(dir(context))

    fun isReady(dir: File): Boolean =
        LocalSpeechModels.validFile(File(dir, MODEL_FILE), MIN_MODEL_BYTES) &&
            LocalSpeechModels.validFile(File(dir, LEXICON_FILE), MIN_LEXICON_BYTES) &&
            LocalSpeechModels.validFile(File(dir, TOKENS_FILE), MIN_TOKENS_BYTES)

    fun ruleFstPaths(dir: File): String = FST_FILES
        .map { File(dir, it) }
        .filter { LocalSpeechModels.validFile(it, MIN_FST_BYTES) }
        .joinToString(",") { it.absolutePath }

    fun installedBytes(context: Context): Long = installedBytes(dir(context))

    fun installedBytes(dir: File): Long =
        ALL_FILES.map { File(dir, it) }.filter { it.isFile }.sumOf { it.length() }

    fun deleteAll(context: Context): Boolean = deleteAll(dir(context))

    fun deleteAll(dir: File): Boolean {
        if (!dir.exists()) return true
        var allOk = true
        for (f in dir.listFiles().orEmpty()) {
            if (f.isFile && (f.name in ALL_FILES || f.name.endsWith(".part"))) {
                if (!f.delete()) allOk = false
            }
        }
        if (dir.listFiles().isNullOrEmpty()) dir.delete()
        return allOk
    }
}

/** 管理 MeloTTS 离线朗读模型的按需后台下载、取消与清理。 */
object LocalTtsModelManager {
    private val downloader = ModelArtifactDownloader(
        artifacts = LocalTtsModels.ARTIFACTS,
        dirProvider = LocalTtsModels::dir,
        readyCheck = LocalTtsModels::isReady,
        onBeforeRemove = LocalMeloTtsEngine::release,
    )

    val state: StateFlow<LocalModelDownloadState> = downloader.state

    fun startDownload(context: Context, onReady: () -> Unit = {}) = downloader.startDownload(context, onReady)

    fun cancel() = downloader.cancel()

    fun remove(context: Context) = downloader.remove(context) { LocalTtsModels.deleteAll(it) }
}
