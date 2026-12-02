package com.wangzan101.mika.core.proactive

import com.wangzan101.mika.core.general.READ_LATEST_OTP
import com.wangzan101.mika.core.general.ReadLatestOtp
import com.wangzan101.mika.core.record.Redactor
import com.wangzan101.mika.core.tool.Args
import com.wangzan101.mika.core.tool.EvidenceLog
import com.wangzan101.mika.core.tool.ToolConfig
import com.wangzan101.mika.core.tool.ToolContext
import com.wangzan101.mika.core.tool.ToolIndex
import com.wangzan101.mika.core.tool.Verb
import com.wangzan101.mika.core.visual.Shots
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OtpExtractorTest {
    @Test fun extractsChineseAndEnglishOtpAndIgnoresPickupsOrAmounts() {
        assertEquals("849201", OtpExtractor.extract("短信", "【某银行】您的验证码是849201，5分钟内有效。"))
        assertEquals("5921", OtpExtractor.extract("Auth", "Your verification code is 5921 for login."))
        assertEquals("314159", OtpExtractor.extract("SMS", "314159 为您的动态密码，切勿泄露"))
        assertNull(OtpExtractor.extract("菜鸟", "取件码 849201 请到驿站领取"))
        assertNull(OtpExtractor.extract("银行", "您已消费 849.20 元"))
    }

    @Test fun readLatestOtpConsumesOnceAndRedactsRecord() = runBlocking {
        var packet: OtpPacket? = OtpPacket("667788", "短信", System.currentTimeMillis())
        val source = object : OtpSource {
            override fun consumeLatest(maxAgeMs: Long, nowMs: Long): OtpPacket? = packet.also { packet = null }
        }
        val config = ToolConfig(
            visionEnabled = false, skills = null, recordFrames = false, vision = null,
            inlineScreen = false, adaptiveVision = false, memory = null, profile = null,
            utterances = null, conversationId = null, imageOps = null, otpSource = source,
        )
        val ctx = ToolContext(config, EvidenceLog(), ToolIndex(emptyList()), null, Shots())
        assertTrue(ReadLatestOtp.available(ctx))

        val first = ReadLatestOtp.execute(Args(ReadLatestOtp.def, JsonObject(emptyMap())), ctx)
        assertEquals(JsonPrimitive(true), first.content["available"])
        assertEquals(JsonPrimitive("667788"), first.content["code"])

        val second = ReadLatestOtp.execute(Args(ReadLatestOtp.def, JsonObject(emptyMap())), ctx)
        assertEquals(JsonPrimitive(false), second.content["available"])

        val redacted = Redactor.result(Verb.ReadLatestOtp, buildJsonObject {
            put("available", true)
            put("code", "667788")
            put("source", "短信")
        })
        assertEquals(JsonPrimitive(Redactor.MASK), redacted["code"])
        assertEquals(JsonPrimitive(Redactor.MASK), redacted["source"])
        assertEquals(READ_LATEST_OTP, ReadLatestOtp.def.name)
    }

    @Test fun readLatestOtpUnavailableWithoutSource() {
        val config = ToolConfig(
            visionEnabled = false, skills = null, recordFrames = false, vision = null,
            inlineScreen = false, adaptiveVision = false, memory = null, profile = null,
            utterances = null, conversationId = null, imageOps = null, otpSource = null,
        )
        val ctx = ToolContext(config, EvidenceLog(), ToolIndex(emptyList()), null, Shots())
        assertFalse(ReadLatestOtp.available(ctx))
    }
}
