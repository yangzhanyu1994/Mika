package com.wangzan101.mika.core.model

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.Base64

class ChatCompletionsAudioTtsModelTest {
    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer().also { it.start() } }
    @After fun tearDown() { server.shutdown() }

    private fun caps() = TtsCapabilities(maxChars = 1000, formats = setOf("wav"))
    private fun model(suffix: String = "/v1") = ChatCompletionsAudioTtsModel(
        server.url(suffix).toString().trimEnd('/'), "mimo-key", ChatCompletionsAudioTtsModel.MIMO_MODEL, caps(), OkHttpClient(),
    )

    @Test fun textGoesInAssistantMessageAndBase64ReplyDecodesToWav() = runTest {
        val wav = wrapPcm16Wav(byteArrayOf(1, 2, 3, 4), 24_000)
        val b64 = Base64.getEncoder().encodeToString(wav)
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(
            """{"choices":[{"index":0,"message":{"role":"assistant","content":"","audio":{"data":"$b64"}}}]}""",
        ))
        val res = model().synthesize(TtsRequest("你好", "冰糖", format = "wav"))
        val req = server.takeRequest()
        assertEquals("/v1/chat/completions", req.path)
        assertEquals("Bearer mimo-key", req.getHeader("Authorization"))
        val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals(ChatCompletionsAudioTtsModel.MIMO_MODEL, body["model"]!!.jsonPrimitive.content)
        val msg = body["messages"]!!.jsonArray.single().jsonObject
        assertEquals("assistant", msg["role"]!!.jsonPrimitive.content)
        assertEquals("你好", msg["content"]!!.jsonPrimitive.content)
        val audio = body["audio"]!!.jsonObject
        assertEquals("wav", audio["format"]!!.jsonPrimitive.content)
        assertEquals("冰糖", audio["voice"]!!.jsonPrimitive.content)
        assertEquals("audio/wav", res.mime)
        assertArrayEquals(wav, res.bytes)
    }

    @Test fun fullChatCompletionsUrlIsPreservedAndMissingAudioFails() = runTest {
        server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"role":"assistant","content":"hi"}}]}"""))
        try {
            model("/v1/chat/completions").synthesize(TtsRequest("hi", format = "wav"))
            fail("expected BadAudio")
        } catch (_: TtsError.BadAudio) {
            Unit
        }
        assertEquals("/v1/chat/completions", server.takeRequest().path)
    }

    @Test fun mapsHttpAuthError() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"bad key"}}"""))
        try {
            model().synthesize(TtsRequest("hi"))
            fail("expected Auth")
        } catch (_: ModelError.Auth) {
            Unit
        }
    }
}
