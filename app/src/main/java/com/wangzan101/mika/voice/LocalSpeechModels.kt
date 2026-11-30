package com.wangzan101.mika.voice

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request

/** 本机离线语音模型（SenseVoice INT8 + Silero VAD）的下载状态。 */
sealed interface LocalModelDownloadState {
    data object Idle : LocalModelDownloadState

    data class Downloading(
        val fileName: String,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val completedFiles: Int,
        val totalFiles: Int,
    ) : LocalModelDownloadState

    data class Error(val message: String) : LocalModelDownloadState
}

/**
 * 本机离线模型目录、产物清单与完整性检查（纯文件逻辑，可直接 JVM 单测）。
 * 仅下载上游开源权重：SenseVoice INT8（Apache-2.0）与 Silero VAD（MIT）。
 */
object LocalSpeechModels {
    const val MODEL_FILE = "model.int8.onnx"
    const val TOKENS_FILE = "tokens.txt"
    const val VAD_FILE = "silero_vad.onnx"

    // 用于避免下载到 HTML 错误页或空文件（SenseVoice INT8 约 226 MB）
    const val MIN_MODEL_BYTES = 100L * 1024 * 1024
    const val MIN_TOKENS_BYTES = 10L * 1024
    const val MIN_VAD_BYTES = 100L * 1024

    /** 页面上展示的预计下载体积。 */
    const val APPROX_SIZE_MB = 227

    internal data class Artifact(
        val fileName: String,
        val minBytes: Long,
        val urls: List<String>,
        val required: Boolean,
    )

    internal val ARTIFACTS = listOf(
        Artifact(
            fileName = TOKENS_FILE,
            minBytes = MIN_TOKENS_BYTES,
            urls = listOf(
                "https://hf-mirror.com/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09/resolve/main/tokens.txt",
                "https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09/resolve/main/tokens.txt",
            ),
            required = true,
        ),
        Artifact(
            fileName = MODEL_FILE,
            minBytes = MIN_MODEL_BYTES,
            urls = listOf(
                "https://hf-mirror.com/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09/resolve/main/model.int8.onnx",
                "https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09/resolve/main/model.int8.onnx",
            ),
            required = true,
        ),
        Artifact(
            fileName = VAD_FILE,
            minBytes = MIN_VAD_BYTES,
            urls = listOf(
                "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx",
            ),
            required = false,
        ),
    )

    private val cacheLock = Any()
    @Volatile private var cachedDirPath: String? = null
    @Volatile private var cachedReady: Boolean? = null

    fun dir(context: Context): File = File(context.applicationContext.filesDir, "speech-models/sense-voice")

    fun isReady(context: Context): Boolean {
        val target = dir(context)
        val path = target.absolutePath
        cachedReady?.takeIf { cachedDirPath == path }?.let { return it }
        val ready = isReady(target)
        synchronized(cacheLock) {
            cachedDirPath = path
            cachedReady = ready
        }
        return ready
    }

    fun isReady(dir: File): Boolean =
        validFile(File(dir, MODEL_FILE), MIN_MODEL_BYTES) && validFile(File(dir, TOKENS_FILE), MIN_TOKENS_BYTES)

    fun invalidateCache() = synchronized(cacheLock) {
        cachedReady = null
    }

    fun hasVad(context: Context): Boolean = hasVad(dir(context))

    fun hasVad(dir: File): Boolean = validFile(File(dir, VAD_FILE), MIN_VAD_BYTES)

    fun installedBytes(context: Context): Long = installedBytes(dir(context))

    fun installedBytes(dir: File): Long =
        listOf(MODEL_FILE, TOKENS_FILE, VAD_FILE)
            .map { File(dir, it) }
            .filter { it.isFile }
            .sumOf { it.length() }

    fun deleteAll(context: Context): Boolean = deleteAll(dir(context))

    fun deleteAll(dir: File): Boolean {
        if (!dir.exists()) return true
        val files = dir.listFiles().orEmpty()
        var allOk = true
        for (f in files) {
            if (f.isFile && (f.name in setOf(MODEL_FILE, TOKENS_FILE, VAD_FILE) || f.name.endsWith(".part"))) {
                if (!f.delete()) allOk = false
            }
        }
        if (dir.listFiles().isNullOrEmpty()) dir.delete()
        invalidateCache()
        return allOk
    }

    internal fun validFile(file: File, minBytes: Long): Boolean = file.isFile && file.length() >= minBytes
}

/** 通用单模型目录按镜像顺序下载、断点临时校验、取消与清理器，供 ASR 与 TTS 引擎共用。 */
internal class ModelArtifactDownloader(
    private val artifacts: List<LocalSpeechModels.Artifact>,
    private val dirProvider: (Context) -> File,
    private val readyCheck: (File) -> Boolean,
    private val onBeforeRemove: () -> Unit = {},
    private val onAfterChange: () -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<LocalModelDownloadState>(LocalModelDownloadState.Idle)
    val state: StateFlow<LocalModelDownloadState> = _state.asStateFlow()

    private val lock = Any()
    private var job: Job? = null

    fun startDownload(context: Context, onReady: () -> Unit = {}) {
        val appContext = context.applicationContext
        val dir = dirProvider(appContext)
        synchronized(lock) {
            if (job?.isActive == true) return
            job = scope.launch {
                try {
                    dir.mkdirs()
                    artifacts.forEachIndexed { index, artifact ->
                        val target = File(dir, artifact.fileName)
                        if (LocalSpeechModels.validFile(target, artifact.minBytes)) {
                            return@forEachIndexed
                        }
                        try {
                            downloadWithMirrors(artifact, target, index, artifacts.size)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (t: Throwable) {
                            if (artifact.required) throw t
                        }
                    }
                    if (!readyCheck(dir)) {
                        throw IOException("Downloaded model files are incomplete")
                    }
                    onAfterChange()
                    _state.value = LocalModelDownloadState.Idle
                    onReady()
                } catch (_: CancellationException) {
                    cleanPartFiles(dir)
                    _state.value = LocalModelDownloadState.Idle
                } catch (t: Throwable) {
                    cleanPartFiles(dir)
                    _state.value = LocalModelDownloadState.Error(t.message?.take(120) ?: "Download failed")
                }
            }
        }
    }

    fun cancel() {
        synchronized(lock) {
            job?.cancel()
            job = null
        }
        if (_state.value is LocalModelDownloadState.Downloading) {
            _state.value = LocalModelDownloadState.Idle
        }
    }

    fun remove(context: Context, cleaner: (File) -> Boolean) {
        val dir = dirProvider(context.applicationContext)
        synchronized(lock) {
            job?.cancel()
            job = null
        }
        onBeforeRemove()
        cleaner(dir)
        onAfterChange()
        _state.value = LocalModelDownloadState.Idle
    }

    private suspend fun downloadWithMirrors(
        artifact: LocalSpeechModels.Artifact,
        target: File,
        completedFiles: Int,
        totalFiles: Int,
    ) {
        var lastError: Throwable? = null
        for (url in artifact.urls) {
            val part = File(target.parentFile, "${artifact.fileName}.part")
            try {
                downloadSingleUrl(url, part, artifact.fileName, artifact.minBytes, completedFiles, totalFiles)
                if (target.exists() && !target.delete()) {
                    throw IOException("Cannot replace ${artifact.fileName}")
                }
                if (!part.renameTo(target)) {
                    throw IOException("Cannot finalize ${artifact.fileName}")
                }
                return
            } catch (ce: CancellationException) {
                part.delete()
                throw ce
            } catch (t: Throwable) {
                part.delete()
                lastError = t
            }
        }
        throw lastError ?: IOException("Failed to download ${artifact.fileName}")
    }

    private suspend fun downloadSingleUrl(
        url: String,
        partFile: File,
        fileName: String,
        minBytes: Long,
        completedFiles: Int,
        totalFiles: Int,
    ) {
        val req = Request.Builder().url(url).header("User-Agent", "Mika/1.0").build()
        val call = downloadHttp.newCall(req)
        call.execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val body = resp.body ?: throw IOException("Empty response body")
            val total = body.contentLength().coerceAtLeast(0L)
            var downloaded = 0L
            var lastNotify = 0L
            _state.value = LocalModelDownloadState.Downloading(fileName, 0L, total, completedFiles, totalFiles)
            body.byteStream().use { input ->
                FileOutputStream(partFile).use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (!kotlinx.coroutines.currentCoroutineContext().isActive) {
                            call.cancel()
                            throw CancellationException("Download cancelled")
                        }
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        downloaded += n
                        if (downloaded - lastNotify >= 128 * 1024 || (total > 0 && downloaded == total)) {
                            lastNotify = downloaded
                            _state.value = LocalModelDownloadState.Downloading(fileName, downloaded, total, completedFiles, totalFiles)
                        }
                    }
                    output.flush()
                }
            }
            if (partFile.length() < minBytes) {
                throw IOException("File $fileName too small (${partFile.length()} bytes)")
            }
        }
    }

    private fun cleanPartFiles(dir: File) {
        dir.listFiles()?.filter { it.isFile && it.name.endsWith(".part") }?.forEach { it.delete() }
    }

    companion object {
        private val downloadHttp by lazy {
            OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }
    }
}

/** 管理 SenseVoice 与 Silero VAD 模型文件的后台按需下载、取消和清理。 */
object LocalSpeechModelManager {
    private val downloader = ModelArtifactDownloader(
        artifacts = LocalSpeechModels.ARTIFACTS,
        dirProvider = LocalSpeechModels::dir,
        readyCheck = LocalSpeechModels::isReady,
        onBeforeRemove = LocalSenseVoiceEngine::release,
        onAfterChange = LocalSpeechModels::invalidateCache,
    )

    val state: StateFlow<LocalModelDownloadState> = downloader.state

    fun startDownload(context: Context, onReady: () -> Unit = {}) = downloader.startDownload(context, onReady)

    fun cancel() = downloader.cancel()

    fun remove(context: Context) = downloader.remove(context) { LocalSpeechModels.deleteAll(it) }
}
