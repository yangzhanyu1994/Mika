package com.wangzan101.mika.core.general

import com.wangzan101.mika.core.prompt.Prompts
import com.wangzan101.mika.core.run.RunOrigin
import com.wangzan101.mika.core.tool.AgentTool
import com.wangzan101.mika.core.tool.Args
import com.wangzan101.mika.core.tool.Concurrency
import com.wangzan101.mika.core.tool.Risk
import com.wangzan101.mika.core.tool.ToolContext
import com.wangzan101.mika.core.tool.ToolDef
import com.wangzan101.mika.core.tool.ToolExecution
import com.wangzan101.mika.core.tool.Verb
import com.wangzan101.mika.core.tool.okObj
import kotlinx.serialization.json.put

const val READ_LATEST_OTP = "read_latest_otp"

/**
 * 在任务执行期间一次性读取并消费最近 2 分钟内收到的短信/应用验证码。
 * 仅在用户主动开启该开关时对 UI 发起的写任务开放；读取后立即销毁，结果经 Redactor 打码且不参与记忆提取。
 */
internal object ReadLatestOtp : AgentTool {
    override val verb = Verb.ReadLatestOtp
    override val risk = Risk.Read
    override val concurrency = Concurrency.ParallelSafe
    override val def = ToolDef(READ_LATEST_OTP, Prompts.tool(READ_LATEST_OTP), emptyMap(), emptyList())

    override fun available(ctx: ToolContext): Boolean {
        val spec = ctx.config.runSpec
        return ctx.config.otpSource != null && (spec == null || (spec.provenance.origin == RunOrigin.Ui && !spec.readOnly))
    }

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val now = System.currentTimeMillis()
        val packet = ctx.config.otpSource?.consumeLatest(nowMs = now)
        return ToolExecution(okObj {
            if (packet == null) {
                put("available", false)
                put("message", "No verification code received in the last 2 minutes.")
            } else {
                put("available", true)
                put("code", packet.code)
                put("source", packet.sourceLabel)
                put("ageSeconds", ((now - packet.receivedAtMs).coerceAtLeast(0L)) / 1_000L)
            }
        })
    }
}
