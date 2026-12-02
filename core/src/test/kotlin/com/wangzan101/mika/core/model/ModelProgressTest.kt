package com.wangzan101.mika.core.model

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.currentCoroutineContext

class ModelProgressTest {
    @Test fun cutsWhenQuietAndKeepsGoingWhileTicking() = runBlocking {
        assertNull(untilQuiet(50L) { delay(500L); "late" })
        val out = untilQuiet(80L) {
            repeat(4) {
                delay(30L)
                currentCoroutineContext()[ModelProgress]?.tick()
            }
            "ok"
        }
        assertEquals("ok", out)
    }

    @Test fun httpRequestsCountBytesForBothPlainAndStreaming() = runBlocking {
        MockWebServer().use { server ->
            val plainJson = buildJsonObject {
                putJsonArray("choices") {
                    add(buildJsonObject {
                        put("finish_reason", "stop")
                        putJsonObject("message") { put("content", "好") }
                    })
                }
            }.toString()
            val sse = "data: {\"choices\":[{\"delta\":{\"content\":\"好\"}}]}\n\ndata: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n"
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(plainJson))
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sse))
            server.start()
            val model = OpenAiCompatModel(
                server.url("/v1").toString().trimEnd('/'), "k", "m",
                Capabilities(true, false, 32_000, false), OkHttpClient(),
            )
            val user = listOf(Message(Role.User, listOf(Part.Text("hi")), Author.User))
            val progress = ModelProgress()
            withContext(progress) { model.complete("s", user, emptyList()) }
            val plainTicks = progress.ticks
            assertTrue("plainTicks=$plainTicks", plainTicks >= 3L)
            withContext(progress) { model.completeStreaming("s", user, emptyList()) {} }
            assertTrue("total=${progress.ticks}", progress.ticks >= plainTicks + 3L)
        }
    }

    @Test fun slowlyArrivingBodyIsNotCutByQuietTimeout() = runBlocking {
        MockWebServer().use { server ->
            val answer = "好".repeat(120)
            val body = buildJsonObject {
                putJsonArray("choices") {
                    add(buildJsonObject {
                        put("finish_reason", "stop")
                        putJsonObject("message") { put("content", answer) }
                    })
                }
            }.toString()
            server.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody(body)
                    .throttleBody(40, 250, TimeUnit.MILLISECONDS),
            )
            server.start()
            val model = OpenAiCompatModel(
                server.url("/v1").toString().trimEnd('/'), "k", "m",
                Capabilities(true, false, 32_000, false), OkHttpClient(),
            )
            val user = listOf(Message(Role.User, listOf(Part.Text("hi")), Author.User))
            val started = System.nanoTime()
            val reply = untilQuiet(900L) { model.complete("s", user, emptyList()) }
            assertTrue("body should outlast quiet window", System.nanoTime() - started > 1_200_000_000L)
            assertEquals(answer, (reply!!.parts.single() as Part.Text).text)
        }
    }
}
