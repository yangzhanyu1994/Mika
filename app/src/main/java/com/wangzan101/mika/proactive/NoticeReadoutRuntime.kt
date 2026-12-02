package com.wangzan101.mika.proactive

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.service.notification.StatusBarNotification
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.confirm.ConfirmationNotifier
import com.wangzan101.mika.core.memory.SensitiveFilter
import com.wangzan101.mika.core.proactive.NoticeFilter
import com.wangzan101.mika.core.proactive.NoticeRecord
import com.wangzan101.mika.core.proactive.NoticeShapes
import com.wangzan101.mika.core.proactive.ReplyIntent
import com.wangzan101.mika.core.proactive.VoiceReplyIntent
import com.wangzan101.mika.settings.VoiceSettings
import com.wangzan101.mika.voice.LocalMeloTtsEngine
import com.wangzan101.mika.voice.LocalTtsModelId
import com.wangzan101.mika.voice.LocalTtsModels
import com.wangzan101.mika.voice.SpeechEvent
import com.wangzan101.mika.voice.VoicePlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** 离线读出通知的纯规则（过滤常驻/静默通知、格式化语音稿、隐私脱敏及耳机设备判定，可直接单测）。 */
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
    private val HEADSET_DEVICE_TYPES = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
    )

    fun isHeadsetOutputTypes(types: Collection<Int>): Boolean = types.any { it in HEADSET_DEVICE_TYPES }

    fun shouldSkip(ownPackage: String, record: NoticeRecord): Boolean {
        if (record.packageName == ownPackage) return true
        if (record.ongoing || record.foregroundService || record.groupSummary || !record.clearable || record.silent) return true
        if (record.category in SKIP_CATEGORIES) return true
        return record.title.isBlank() && record.said.isBlank()
    }

    fun isSensitive(appLabel: String, title: String, text: String): Boolean {
        val combined = listOf(appLabel.trim(), title.trim(), text.trim()).filter { it.isNotEmpty() }.joinToString(" ")
        return SensitiveFilter.hit(combined) != null || SECRET_WORDS.containsMatchIn(combined)
    }

    fun formatSpeech(appLabel: String, title: String, text: String): String? {
        val cleanApp = MULTI_SPACE.replace(appLabel.trim(), " ")
        val cleanTitle = MULTI_SPACE.replace(title.trim(), " ")
        val cleanText = MULTI_SPACE.replace(text.trim(), " ")
        if (cleanTitle.isEmpty() && cleanText.isEmpty()) return null

        if (isSensitive(cleanApp, cleanTitle, cleanText)) {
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
 * - 不上传任何通知文本给云端模型，全链路仅用本机离线 TTS 合成并通过 [VoicePlayer] 串行播报；
 * - 通话中、媒体静音或系统勿扰模式下自动静默；支持仅连接耳机、仅白名单 App 及语音确认快捷回复。
 */
object NoticeReadoutRuntime {
    private const val DEDUP_WINDOW_MS = 15_000L
    private const val PLAY_WAIT_TIMEOUT_MS = 20_000L
    private const val LISTEN_DRAFT_MS = 5_000L
    private const val LISTEN_CONFIRM_MS = 4_000L

    private data class ReadoutItem(
        val key: String,
        val sender: String,
        val speech: String,
        val allowVoiceReply: Boolean,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val queue = Channel<ReadoutItem>(capacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val recent = LinkedHashMap<String, Long>()
    private var workerStarted = false
    private val initLock = Any()

    fun isEnabled(context: Context): Boolean = runCatching {
        VoiceSettings.get(context).state.value.readNotices
    }.getOrDefault(false)

    fun isHeadsetConnected(audio: AudioManager): Boolean = runCatching {
        NoticeReadoutFormatter.isHeadsetOutputTypes(audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type })
    }.getOrDefault(false)

    fun onPosted(
        context: Context,
        sbn: StatusBarNotification,
        importance: Int?,
        forceByRule: Boolean = false,
        allowedPackages: Set<String>? = null,
        canQuickReply: Boolean = false,
    ) {
        val app = context.applicationContext
        val vs = runCatching { VoiceSettings.get(app).state.value }.getOrNull() ?: return
        if ((!vs.readNotices && !forceByRule) || !LocalTtsModels.isReady(app)) return
        val audio = app.getSystemService(AudioManager::class.java)
        if (audio == null || audio.mode != AudioManager.MODE_NORMAL || audio.getStreamVolume(AudioManager.STREAM_MUSIC) <= 0) return
        if (!forceByRule && vs.readNoticesHeadsetOnly && !isHeadsetConnected(audio)) return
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
        if (!forceByRule && vs.readNoticesAllowedAppsOnly && allowedPackages != null && cleaned.packageName !in allowedPackages) return

        val now = System.currentTimeMillis()
        val dedupKey = "${cleaned.packageName}|${cleaned.title}|${cleaned.said}"
        synchronized(recent) {
            recent.entries.removeIf { now - it.value > DEDUP_WINDOW_MS }
            if (dedupKey in recent) return
            recent[dedupKey] = now
        }

        val label = ConfirmationNotifier.appLabel(app, cleaned.packageName)
        val sensitive = NoticeReadoutFormatter.isSensitive(label, cleaned.title, cleaned.said)
        val speech = NoticeReadoutFormatter.formatSpeech(label, cleaned.title, cleaned.said) ?: return
        val sender = cleaned.sender?.takeIf { it.isNotBlank() } ?: cleaned.title.takeIf { it.isNotBlank() } ?: label
        val voiceReply = vs.readNoticesVoiceReply && canQuickReply && !sensitive
        ensureWorker(app)
        queue.trySend(ReadoutItem(cleaned.key, sender.take(24), speech, voiceReply))
    }

    private fun ensureWorker(app: Context) {
        synchronized(initLock) {
            if (workerStarted) return
            workerStarted = true
            val player = VoicePlayer(app)
            scope.launch {
                for (item in queue) {
                    if (!LocalTtsModels.isReady(app)) continue
                    val vs = runCatching { VoiceSettings.get(app).state.value }.getOrNull() ?: continue
                    val ttsModel = vs.localTtsModel
                    val speakerId = vs.localTtsSpeakerId
                    val speed = vs.localTtsSpeed
                    speakLine(app, item.speech, ttsModel, speakerId, speed, player)
                    if (item.allowVoiceReply) {
                        handleVoiceReply(app, item, ttsModel, speakerId, speed, player)
                    }
                }
            }
        }
    }

    private suspend fun speakLine(
        app: Context,
        text: String,
        modelId: LocalTtsModelId,
        speakerId: Int,
        speed: Float,
        player: VoicePlayer,
    ) {
        runCatching {
            withTimeoutOrNull(PLAY_WAIT_TIMEOUT_MS) {
                LocalMeloTtsEngine.streamSpeech(
                    context = app,
                    text = text,
                    preferredModel = modelId,
                    speakerId = speakerId,
                    speed = speed,
                    player = player,
                )
            }
        }
    }

    private suspend fun handleVoiceReply(
        app: Context,
        item: ReadoutItem,
        modelId: LocalTtsModelId,
        speakerId: Int,
        speed: Float,
        player: VoicePlayer,
    ) {
        val mikaApp = app as? MikaApp ?: return
        if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        if (!NoticeRemoteReply.canReply(item.key)) return

        speakLine(app, app.getString(R.string.voice_reply_ask), modelId, speakerId, speed, player)
        val heard = listenOnce(mikaApp, LISTEN_DRAFT_MS) ?: return
        when (val intent = VoiceReplyIntent.parseReplyCommand(heard)) {
            is ReplyIntent.Draft -> {
                val draftText = intent.text
                speakLine(app, app.getString(R.string.voice_reply_confirm, item.sender, draftText), modelId, speakerId, speed, player)
                val confirmHeard = listenOnce(mikaApp, LISTEN_CONFIRM_MS)
                if (confirmHeard != null && VoiceReplyIntent.isConfirmation(confirmHeard)) {
                    val res = NoticeRemoteReply.sendReply(app, item.key, draftText)
                    val donePrompt = if (res is NoticeRemoteReply.ReplyResult.Sent) R.string.voice_reply_sent else R.string.voice_reply_failed
                    speakLine(app, app.getString(donePrompt), modelId, speakerId, speed, player)
                    mikaApp.proactive.dismissReply(item.key)
                } else {
                    speakLine(app, app.getString(R.string.voice_reply_cancelled), modelId, speakerId, speed, player)
                }
            }
            ReplyIntent.Cancel -> {
                speakLine(app, app.getString(R.string.voice_reply_cancelled), modelId, speakerId, speed, player)
            }
            ReplyIntent.Confirm, ReplyIntent.Unknown -> {}
        }
    }

    private suspend fun listenOnce(mikaApp: MikaApp, listenMs: Long): String? {
        val session = runCatching { withContext(Dispatchers.Main) { mikaApp.voice.start() } }.getOrNull() ?: return null
        return try {
            withTimeoutOrNull(listenMs + 3_000L) {
                var finalResult: String? = null
                val stopper = scope.launch {
                    delay(listenMs)
                    withContext(Dispatchers.Main) { session.release() }
                }
                try {
                    session.events.takeWhile { ev ->
                        when (ev) {
                            is SpeechEvent.EndOfSpeech -> {
                                withContext(Dispatchers.Main) { session.release() }
                                true
                            }
                            is SpeechEvent.Final -> {
                                finalResult = ev.text.trim().takeIf { it.isNotEmpty() }
                                false
                            }
                            is SpeechEvent.Failed -> false
                            else -> true
                        }
                    }.collect {}
                } finally {
                    stopper.cancel()
                }
                finalResult
            }
        } finally {
            runCatching { withContext(Dispatchers.Main) { session.cancel() } }
        }
    }
}
