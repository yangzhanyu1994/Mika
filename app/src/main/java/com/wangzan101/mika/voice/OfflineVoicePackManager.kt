package com.wangzan101.mika.voice

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.wangzan101.mika.MikaApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 一键离线语音包档位：标准版（Kokoro v1.1，音色更自然）与轻量版（MeloTTS，体积更小）。 */
enum class OfflineVoicePackTier(val ttsModel: LocalTtsModelId) {
    Standard(LocalTtsModelId.KokoroV11),
    Compact(LocalTtsModelId.MeloZhEn),
}

sealed interface OfflineVoicePackState {
    enum class Stage { Asr, Tts }

    data object Idle : OfflineVoicePackState

    data class Downloading(
        val stage: Stage,
        val detail: LocalModelDownloadState.Downloading,
        val tier: OfflineVoicePackTier,
    ) : OfflineVoicePackState

    data class Ready(val tier: OfflineVoicePackTier) : OfflineVoicePackState

    data class Error(val message: String, val tier: OfflineVoicePackTier) : OfflineVoicePackState
}

/** 计算尚未就绪部分所需的离线语音包预计总大小（MB）。 */
internal fun totalApproxSizeMb(
    tier: OfflineVoicePackTier,
    speechReady: Boolean,
    ttsReady: Boolean,
): Int {
    val asrMb = if (speechReady) 0 else LocalSpeechModels.APPROX_SIZE_MB
    val ttsMb = if (ttsReady) 0 else tier.ttsModel.approxSizeMb
    return asrMb + ttsMb
}

/** 检查当前网络是否为 Wi-Fi（无权限或测试上下文异常时降级为 true，避免误阻断）。 */
internal fun isOnWifi(context: Context): Boolean = runCatching {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
}.getOrDefault(true)

/**
 * 零配置离线语音包一键安装管理器：
 * 按需补齐 SenseVoice（ASR）与 Kokoro v1.1 / MeloTTS（TTS），支持断点续传；
 * 完成后自动开启本地 ASR 与本地 TTS，并可播报一句试听语音。
 */
object OfflineVoicePackManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<OfflineVoicePackState>(OfflineVoicePackState.Idle)
    val state: StateFlow<OfflineVoicePackState> = _state.asStateFlow()

    private val lock = Any()
    private var installJob: Job? = null

    fun startInstall(
        app: MikaApp,
        tier: OfflineVoicePackTier = OfflineVoicePackTier.Standard,
        previewSampleText: String? = null,
        onReady: () -> Unit = {},
    ) {
        synchronized(lock) {
            if (installJob?.isActive == true) return
            installJob = scope.launch {
                try {
                    if (!LocalSpeechModels.isReady(app)) {
                        ensureAsrDownloaded(app, tier)
                    }
                    if (!LocalTtsModels.isReady(app, tier.ttsModel)) {
                        ensureTtsDownloaded(app, tier)
                    }
                    // 全部就绪后自动启用端侧识别与端侧朗读
                    app.speech.saveLocalSenseVoice(app.speech.localSenseVoiceLanguage)
                    app.voiceSettings.setEnabled(true)
                    app.voiceSettings.setLocalTtsModel(tier.ttsModel)
                    app.voiceSettings.setUseLocalTts(true)

                    _state.value = OfflineVoicePackState.Ready(tier)
                    if (!previewSampleText.isNullOrBlank()) {
                        scope.launch {
                            runCatching { app.speakWithLocalStream(previewSampleText, app.voicePlayer, preview = true) }
                        }
                    }
                    scope.launch(Dispatchers.Main) { onReady() }
                } catch (_: CancellationException) {
                    _state.value = OfflineVoicePackState.Idle
                } catch (t: Throwable) {
                    _state.value = OfflineVoicePackState.Error(t.message?.take(120) ?: "Download failed", tier)
                }
            }
        }
    }

    private suspend fun ensureAsrDownloaded(app: MikaApp, tier: OfflineVoicePackTier) {
        LocalSpeechModelManager.startDownload(app)
        val mirror = scope.launch {
            LocalSpeechModelManager.state.collect { s ->
                if (s is LocalModelDownloadState.Downloading) {
                    _state.value = OfflineVoicePackState.Downloading(OfflineVoicePackState.Stage.Asr, s, tier)
                }
            }
        }
        try {
            val end = LocalSpeechModelManager.state.first { it !is LocalModelDownloadState.Downloading }
            if (end is LocalModelDownloadState.Error) throw IllegalStateException(end.message)
            if (!LocalSpeechModels.isReady(app)) throw CancellationException("ASR download incomplete")
        } finally {
            mirror.cancel()
        }
    }

    private suspend fun ensureTtsDownloaded(app: MikaApp, tier: OfflineVoicePackTier) {
        LocalTtsModelManager.startDownload(app, tier.ttsModel)
        val mirror = scope.launch {
            LocalTtsModelManager.state.collect { s ->
                if (s is LocalModelDownloadState.Downloading) {
                    _state.value = OfflineVoicePackState.Downloading(OfflineVoicePackState.Stage.Tts, s, tier)
                }
            }
        }
        try {
            val end = LocalTtsModelManager.state.first { it !is LocalModelDownloadState.Downloading }
            if (end is LocalModelDownloadState.Error) throw IllegalStateException(end.message)
            if (!LocalTtsModels.isReady(app, tier.ttsModel)) throw CancellationException("TTS download incomplete")
        } finally {
            mirror.cancel()
        }
    }

    fun cancel() {
        synchronized(lock) {
            installJob?.cancel()
            installJob = null
        }
        LocalSpeechModelManager.cancel()
        LocalTtsModelManager.cancel()
        _state.value = OfflineVoicePackState.Idle
    }
}
