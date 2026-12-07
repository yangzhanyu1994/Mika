package com.wangzan101.mika.settings

import android.content.Context
import android.content.SharedPreferences
import com.wangzan101.mika.core.model.TtsCapabilities
import com.wangzan101.mika.voice.LocalTtsModelId
import com.wangzan101.mika.voice.LocalTtsModels
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** 声音服务的接口形态。存名字，只能往后加、不能改名或删。 */
enum class TtsProtocol(val wire: String) {
    /** OpenAI Speech:POST /audio/speech。 */
    OpenAiSpeech("openai-speech"),

    /** Gemini TTS:generateContent + responseModalities AUDIO。 */
    GeminiTts("gemini-tts"),
    DeepSeekTts("deepseek-tts"),
    DoubaoTts("doubao-tts"),
    /** OpenAI 形状的 chat/completions 音频合成（如小米 MiMo TTS）。 */
    ChatCompletionsAudio("chat-completions-audio");

    companion object {
        fun of(wire: String?): TtsProtocol? = entries.firstOrNull { it.wire == wire }
    }
}

/** 用户选的声音、模型和接口；Key 仍由 [ProviderStore] 按服务商保存。 */
data class VoiceChoice(
    val providerId: String,
    val model: String,
    val protocol: TtsProtocol,
    val voice: String = "",
    val speed: Float = 1.0f,
)

/**
 * 声音设置。默认允许朗读（用户点按钮才会合成），但不自动朗读、不给 speak 工具：
 * [enabled] 是总开关；[autoRead] 打开后完成的回答自动读；[speakTool] 打开后模型可以主动说一句；
 * [maxCharsPerSpeak] 是单次朗读的字数上限，防止误读整篇长文烧钱。
 */
data class VoiceSettingsState(
    val enabled: Boolean = true,
    val choice: VoiceChoice? = null,
    val autoRead: Boolean = false,
    val speakTool: Boolean = false,
    /** 允许把生成的音频存进手机音乐库;默认关。 */
    val saveEnabled: Boolean = false,
    /** 每次保存前是否问用户;默认问。 */
    val askBeforeSave: Boolean = true,
    val maxCharsPerSpeak: Int = DEFAULT_MAX_CHARS,
    val useDoubao: Boolean = false,
    val useLocalTts: Boolean = false,
    /** 优先使用的本机离线朗读模型（默认 Kokoro v1.1）。 */
    val localTtsModel: LocalTtsModelId = LocalTtsModelId.KokoroV11,
    /** Kokoro v1.1 说话人编号。 */
    val localTtsSpeakerId: Int = LocalTtsModels.DEFAULT_KOKORO_SPEAKER_ID,
    /** 本机离线朗读语速（0.5x ~ 2.0x）。 */
    val localTtsSpeed: Float = 1.0f,
    /** 本机离线读出通知总开关（默认关闭）。 */
    val readNotices: Boolean = false,
    /** 仅在连接蓝牙/有线耳机时离线读出通知（默认关闭）。 */
    val readNoticesHeadsetOnly: Boolean = false,
    /** 仅读出主动能力名单内已选 App 的通知（默认关闭）。 */
    val readNoticesAllowedAppsOnly: Boolean = false,
    /** 读出可回复消息后，允许语音口述回复并二次确认直发（默认关闭）。 */
    val readNoticesVoiceReply: Boolean = false,
) {
    fun hasModel(doubaoConfigured: Boolean, localTtsReady: Boolean = false): Boolean = when {
        useLocalTts -> localTtsReady
        useDoubao -> doubaoConfigured
        else -> !choice?.model.isNullOrBlank()
    }

    companion object {
        const val DEFAULT_MAX_CHARS = 2000
        const val MAX_CHARS_LIMIT = 20_000
    }
}

class VoiceSettings(private val prefs: SharedPreferences) {
    interface Owner {
        val voiceSettings: VoiceSettings
    }

    private val _state = MutableStateFlow(read())
    val state: StateFlow<VoiceSettingsState> = _state.asStateFlow()

    fun setEnabled(on: Boolean) = update { copy(enabled = on) }
    fun setUseDoubao(on: Boolean) = update { copy(useDoubao = on, useLocalTts = if (on) false else useLocalTts) }
    fun setUseLocalTts(on: Boolean) = update { copy(useLocalTts = on, useDoubao = if (on) false else useDoubao) }
    fun setLocalTtsModel(modelId: LocalTtsModelId) = update { copy(localTtsModel = modelId) }
    fun setLocalTtsSpeakerId(sid: Int) = update { copy(localTtsSpeakerId = sid.coerceAtLeast(0)) }
    fun setLocalTtsSpeed(speed: Float) = update { copy(localTtsSpeed = speed.coerceIn(0.5f, 2.0f)) }
    fun setReadNotices(on: Boolean) = update { copy(readNotices = on) }
    fun setReadNoticesHeadsetOnly(on: Boolean) = update { copy(readNoticesHeadsetOnly = on) }
    fun setReadNoticesAllowedAppsOnly(on: Boolean) = update { copy(readNoticesAllowedAppsOnly = on) }
    fun setReadNoticesVoiceReply(on: Boolean) = update { copy(readNoticesVoiceReply = on) }

    fun setChoice(choice: VoiceChoice?) = update {
        copy(useDoubao = false, useLocalTts = false, choice = choice?.copy(speed = choice.speed.coerceIn(0.25f, 4.0f)))
    }

    fun setAutoRead(on: Boolean) = update { copy(autoRead = on) }

    fun setSpeakTool(on: Boolean) = update { copy(speakTool = on) }

    fun setSaveEnabled(on: Boolean) = update { copy(saveEnabled = on) }

    fun setAskBeforeSave(on: Boolean) = update { copy(askBeforeSave = on) }

    fun setMaxChars(n: Int) = update { copy(maxCharsPerSpeak = n.coerceIn(1, VoiceSettingsState.MAX_CHARS_LIMIT)) }

    /** 按当前协议给的能力。音色不限制（由服务商校验）；OpenAI 支持多种容器，Gemini 这里统一回到 WAV。 */
    fun capabilities(): TtsCapabilities? {
        val state = _state.value
        if (state.useLocalTts) return TtsCapabilities(maxChars = minOf(state.maxCharsPerSpeak, 2_000), formats = setOf("wav"))
        if (state.useDoubao) return TtsCapabilities(maxChars = minOf(state.maxCharsPerSpeak, 4_000), formats = setOf("wav"))
        val choice = state.choice ?: return null
        return when (choice.protocol) {
            TtsProtocol.OpenAiSpeech -> TtsCapabilities(
                voices = null,
                maxChars = _state.value.maxCharsPerSpeak,
                formats = setOf("wav", "mp3", "opus", "aac", "flac", "pcm"),
            )
            TtsProtocol.GeminiTts -> TtsCapabilities(
                voices = null,
                maxChars = _state.value.maxCharsPerSpeak,
                formats = setOf("wav"),
            )
            TtsProtocol.DoubaoTts -> TtsCapabilities(
                maxChars = minOf(state.maxCharsPerSpeak, 4_000), formats = setOf("wav"),
            )
            TtsProtocol.DeepSeekTts -> TtsCapabilities(
                maxChars = minOf(state.maxCharsPerSpeak, 10_000), formats = setOf("wav"),
            )
            TtsProtocol.ChatCompletionsAudio -> TtsCapabilities(
                maxChars = _state.value.maxCharsPerSpeak, formats = setOf("wav"),
            )
        }
    }

    private fun update(block: VoiceSettingsState.() -> VoiceSettingsState) {
        val next = _state.value.block()
        prefs.edit().putString(KEY, encode(next).toString()).apply()
        _state.value = next
    }

    private fun read(): VoiceSettingsState {
        val raw = prefs.getString(KEY, null) ?: return VoiceSettingsState()
        return runCatching { decode(Json.parseToJsonElement(raw).jsonObject) }.getOrNull() ?: VoiceSettingsState()
    }

    private fun encode(state: VoiceSettingsState): JsonObject = buildJsonObject {
        put("enabled", state.enabled)
        put("useDoubao", state.useDoubao)
        put("useLocalTts", state.useLocalTts)
        put("localTtsModel", state.localTtsModel.wire)
        put("localTtsSpeakerId", state.localTtsSpeakerId)
        put("localTtsSpeed", state.localTtsSpeed)
        put("readNotices", state.readNotices)
        put("readNoticesHeadsetOnly", state.readNoticesHeadsetOnly)
        put("readNoticesAllowedAppsOnly", state.readNoticesAllowedAppsOnly)
        put("readNoticesVoiceReply", state.readNoticesVoiceReply)
        put("autoRead", state.autoRead)
        put("speakTool", state.speakTool)
        put("saveEnabled", state.saveEnabled)
        put("askBeforeSave", state.askBeforeSave)
        put("maxCharsPerSpeak", state.maxCharsPerSpeak)
        state.choice?.let { c ->
            put("providerId", c.providerId)
            put("model", c.model)
            put("protocol", c.protocol.wire)
            put("voice", c.voice)
            put("speed", c.speed)
        }
    }

    private fun decode(obj: JsonObject): VoiceSettingsState {
        fun bool(key: String, fallback: Boolean) = (obj[key] as? JsonPrimitive)?.booleanOrNull ?: fallback
        val providerId = (obj["providerId"] as? JsonPrimitive)?.contentOrNull
        val model = (obj["model"] as? JsonPrimitive)?.contentOrNull
        val protocol = TtsProtocol.of((obj["protocol"] as? JsonPrimitive)?.contentOrNull)
        val choice = if (providerId.isNullOrBlank() || model.isNullOrBlank() || protocol == null) null
        else VoiceChoice(
            providerId = providerId,
            model = model,
            protocol = protocol,
            voice = (obj["voice"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
            speed = ((obj["speed"] as? JsonPrimitive)?.contentOrNull?.toFloatOrNull() ?: 1.0f).coerceIn(0.25f, 4.0f),
        )
        return VoiceSettingsState(
            enabled = bool("enabled", true),
            useDoubao = bool("useDoubao", false),
            useLocalTts = bool("useLocalTts", false),
            localTtsModel = LocalTtsModelId.of((obj["localTtsModel"] as? JsonPrimitive)?.contentOrNull),
            localTtsSpeakerId = ((obj["localTtsSpeakerId"] as? JsonPrimitive)?.intOrNull ?: LocalTtsModels.DEFAULT_KOKORO_SPEAKER_ID).coerceAtLeast(0),
            localTtsSpeed = ((obj["localTtsSpeed"] as? JsonPrimitive)?.contentOrNull?.toFloatOrNull() ?: 1.0f).coerceIn(0.5f, 2.0f),
            readNotices = bool("readNotices", false),
            readNoticesHeadsetOnly = bool("readNoticesHeadsetOnly", false),
            readNoticesAllowedAppsOnly = bool("readNoticesAllowedAppsOnly", false),
            readNoticesVoiceReply = bool("readNoticesVoiceReply", false),
            choice = choice,
            autoRead = bool("autoRead", false),
            speakTool = bool("speakTool", false),
            saveEnabled = bool("saveEnabled", false),
            askBeforeSave = bool("askBeforeSave", true),
            maxCharsPerSpeak = ((obj["maxCharsPerSpeak"] as? JsonPrimitive)?.intOrNull ?: VoiceSettingsState.DEFAULT_MAX_CHARS)
                .coerceIn(1, VoiceSettingsState.MAX_CHARS_LIMIT),
        )
    }

    companion object {
        private const val KEY = "voice_settings"

        fun get(context: Context): VoiceSettings =
            (context.applicationContext as? Owner)?.voiceSettings
                ?: error("the Application must implement VoiceSettings.Owner")
    }
}
