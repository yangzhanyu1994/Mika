package com.wangzan101.mika.core.model

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * 通过 OpenAI 形状的 `chat/completions` 接口合成语音（如小米 MiMo TTS）：
 * 要朗读的文本放在 assistant 消息里，`audio` 携带音色与格式，响应从 `choices[0].message.audio.data` 取 Base64 音频。
 */
class ChatCompletionsAudioTtsModel(
    baseUrl: String,
    private val apiKey: String?,
    private val model: String,
    override val capabilities: TtsCapabilities,
    private val http: OkHttpClient,
    private val headers: Map<String, String> = emptyMap(),
) : TtsModel {
    override val name: String get() = model
    private val endpoint = chatCompletionsUrl(baseUrl)
    private val jsonType = "application/json".toMediaType()
    private val codec = Json { ignoreUnknownKeys = true }

    override suspend fun synthesize(request: TtsRequest): TtsResponse {
        val text = request.text.trim()
        if (text.isEmpty()) throw TtsError.Unsupported("text is empty")
        if (text.length > capabilities.maxChars) throw TtsError.Unsupported("text is longer than ${capabilities.maxChars} characters")
        val format = request.format.lowercase()
        if (format !in capabilities.formats) throw TtsError.Unsupported("format $format is not supported")
        val voice = (request.voice ?: capabilities.voices?.firstOrNull()).orEmpty()
        capabilities.voices?.let { if (voice.isNotBlank() && voice !in it) throw TtsError.Unsupported("voice $voice is not supported") }

        val payload = buildJsonObject {
            put("model", model)
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "assistant")
                    put("content", text)
                }
            }
            putJsonObject("audio") {
                put("format", format)
                if (voice.isNotBlank()) put("voice", voice)
            }
        }
        val req = Request.Builder().url(endpoint)
            .withHeaders(headers)
            .apply { if (!apiKey.isNullOrEmpty()) headerOrReject("Authorization", "Bearer $apiKey") }
            .post(payload.toString().toRequestBody(jsonType))
            .build()

        return withContext(Dispatchers.IO) {
            try {
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw ModelHttp.openAiError(resp.code, resp.header("retry-after"), resp.body?.string().orEmpty(), model)
                    }
                    val body = resp.body?.string().orEmpty()
                    val root = runCatching { codec.parseToJsonElement(body) as? JsonObject }.getOrNull()
                        ?: throw ModelError.BadResponse("Invalid chat audio response")
                    val first = ((root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject)
                    val message = first?.get("message") as? JsonObject
                    val audio = message?.get("audio") as? JsonObject
                    val data = (audio?.get("data") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
                        ?: throw TtsError.BadAudio("no audio in response")
                    if (data.length > 4 * ((MAX_TTS_BYTES + 2) / 3)) throw TtsError.TooLarge(MAX_TTS_BYTES + 1L)
                    val bytes = decodeBase64Audio(data, "audio/$format")
                    checkTtsSize(bytes)
                    val mime = audioMimeOrBad(bytes, "audio/$format")
                    TtsResponse(bytes, mime)
                }
            } catch (e: IOException) {
                throw HttpSupport.networkError(http, req, e)
            }
        }
    }

    companion object {
        const val MIMO_BASE = "https://api.xiaomimimo.com/v1"
        const val MIMO_MODEL = "mimo-v2.5-tts"
        const val DEFAULT_VOICE = "mimo_default"
        val MIMO_VOICES = listOf("mimo_default", "冰糖", "茉莉", "苏打", "白桦", "Mia", "Chloe", "Milo", "Dean")

        fun chatCompletionsUrl(endpoint: String): String {
            val base = endpoint.trim().trimEnd('/')
            return if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
        }
    }
}
