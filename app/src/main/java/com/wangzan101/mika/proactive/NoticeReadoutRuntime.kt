package com.wangzan101.mika.proactive

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.service.notification.StatusBarNotification
import com.wangzan101.mika.confirm.ConfirmationNotifier
import com.wangzan101.mika.core.memory.SensitiveFilter
import com.wangzan101.mika.core.proactive.NoticeFilter
import com.wangzan101.mika.core.proactive.NoticeRecord
import com.wangzan101.mika.core.proactive.NoticeShapes
import com.wangzan101.mika.settings.VoiceSettings
import com.wangzan101.mika.voice.LocalMeloTtsEngine
import com.wangzan101.mika.voice.LocalTtsModels
import com.wangzan101.mika.voice.VoicePlayback
import com.wangzan101.mika.voice.VoicePlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** 离线读出通知的纯规则（过滤常驻/静默通知、格式化语音稿及隐私脱敏，可直接单测）。 */
internal object NoticeReadoutFormatter {
    private const val MAX_SPEECH_CHARS = 80
    private val SKIP_CATEGORIES = setOf(
        Notification.CATEGORY_PROGRESS,
        Notification.CATEGORY_TRANSPORT,
        Notification.CATEGORY_SYSTEM,
        Notification.CATEGORY_SERVICE,
        Notification.CATEGORY_ALARM,
        Notification.CATEGORY_CALL,
    )
    private val SECRET_WORDS = Regex(
        "验证码|校验码|动态码|安全码|支付密码|登录密码|密码|口令|\\b(?:otp|pin|cvv|passcode|password)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val MULTI_SPACE = Regex("\\s+")

    fun shouldSkip(ownPackage: String, record: NoticeRecord): Boolean {
        if (record.packageName == ownPackage) return true
        if (record.ongoing || record.foregroundService || record.groupSummary || !record.clearable || record.silent) return true
        if (record.category in SKIP_CATEGORIES) return true
        return record.title.isBlank() && record.said.isBlank()
    }

    fun formatSpeech(appLabel: String, title: String, text: String): String? {
        val cleanApp = MULTI_SPACE.replace(appLabel.trim(), " ")
        val cleanTitle = MULTI_SPACE.replace(title.trim(), " ")
        val cleanText = MULTI_SPACE.replace(text.trim(), " ")
        if (cleanTitle.isEmpty() && cleanText.isEmpty()) return null

        val combined = listOf(cleanApp, cleanTitle, cleanText).filter { it.isNotEmpty() }.joinToString(" ")
        if (SensitiveFilter.hit(combined) != null || SECRET_WORDS.containsMatchIn(combined)) {
            return if (cleanApp.isNotEmpty()) "收到来自${cleanApp}的一条隐私通知" else "收到一条隐私通知"
        }

        val body = when {
            cleanTitle.isEmpty() || cleanTitle.equals(cleanApp, ignoreCase = true) -> cleanText
            cleanText.isEmpty() -> cleanTitle
            cleanText.startsWith(cleanTitle) -> cleanText
            else -> "$cleanTitle，$cleanText"
        }.ifEmpty { cleanTitle }

        val full = if (cleanApp.isNotEmpty() && !body.startsWith(cleanApp)) "$cleanApp：$body" else body
        return if (full.length > MAX_SPEECH_CHARS) full.take(MAX_SPEECH_CHARS - 1) + "…" else full
    }
}

/**
 * 本机离线读出通知运行时：
 * - 不上传任何通知文本给云端模型，全链路仅用本机 MeloTTS 离线合成并通过 [VoicePlayer] 串行播报；
 * - 通话中、媒体静音或系统勿扰模式下自动静默。
 */
object NoticeReadoutRuntime {
    private const val DEDUP_WINDOW_MS = 15_000L
    private const val PLAY_WAIT_TIMEOUT_MS = 20_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val queue = Channel<String>(capacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val recent = LinkedHashMap<String, Long>()
    private var workerStarted = false
    private val initLock = Any()

    fun isEnabled(context: Context): Boolean = runCatching {
        VoiceSettings.get(context).state.value.readNotices
    }.getOrDefault(false)

    fun onPosted(context: Context, sbn: StatusBarNotification, importance: Int?) {
        val app = context.applicationContext
        if (!isEnabled(app) || !LocalTtsModels.isReady(app)) return
        val audio = app.getSystemService(AudioManager::class.java)
        if (audio == null || audio.mode != AudioManager.MODE_NORMAL || audio.getStreamVolume(AudioManager.STREAM_MUSIC) <= 0) return
        val nm = app.getSystemService(NotificationManager::class.java)
        val interruption = nm?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
        if (interruption == NotificationManager.INTERRUPTION_FILTER_NONE ||
            interruption == NotificationManager.INTERRUPTION_FILTER_ALARMS
        ) {
            return
        }

        val raw = NoticeMapper.read(sbn)?.copy(importance = importance)?.toRecord() ?: return
        val cleaned = NoticeShapes.apply(NoticeFilter.sanitize(raw))
        if (NoticeReadoutFormatter.shouldSkip(app.packageName, cleaned)) return

        val now = System.currentTimeMillis()
        val dedupKey = "${cleaned.packageName}|${cleaned.title}|${cleaned.said}"
        synchronized(recent) {
            recent.entries.removeIf { now - it.value > DEDUP_WINDOW_MS }
            if (dedupKey in recent) return
            recent[dedupKey] = now
        }

        val label = ConfirmationNotifier.appLabel(app, cleaned.packageName)
        val speech = NoticeReadoutFormatter.formatSpeech(label, cleaned.title, cleaned.said) ?: return
        ensureWorker(app)
        queue.trySend(speech)
    }

    private fun ensureWorker(app: Context) {
        synchronized(initLock) {
            if (workerStarted) return
            workerStarted = true
            val player = VoicePlayer(app)
            scope.launch {
                for (text in queue) {
                    if (!isEnabled(app) || !LocalTtsModels.isReady(app)) continue
                    val vs = runCatching { VoiceSettings.get(app).state.value }.getOrNull()
                    runCatching {
                        withTimeoutOrNull(PLAY_WAIT_TIMEOUT_MS) {
                            LocalMeloTtsEngine.streamSpeech(
                                context = app,
                                text = text,
                                preferredModel = vs?.localTtsModel ?: com.wangzan101.mika.voice.LocalTtsModelId.KokoroV11,
                                speakerId = vs?.localTtsSpeakerId ?: LocalTtsModels.DEFAULT_KOKORO_SPEAKER_ID,
                                speed = vs?.localTtsSpeed ?: 1.0f,
                                player = player,
                            )
                        }
                    }
                }
            }
        }
    }
}
