package com.wangzan101.mika.proactive

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.StatusBarNotification
import java.util.concurrent.ConcurrentHashMap

/** 纯内存保存支持通知栏原生快捷回复（RemoteInput）的 PendingIntent，用后即清、30 分钟过期，绝不落盘。 */
object NoticeRemoteReply {
    private const val TTL_MS = 30 * 60_000L

    data class ReplySlot(
        val key: String,
        val packageName: String,
        val sender: String,
        val actionIntent: PendingIntent,
        val remoteInputs: Array<RemoteInput>,
        val capturedAtMs: Long,
    )

    sealed interface ReplyResult {
        data object Sent : ReplyResult
        data object Expired : ReplyResult
        data object Unsupported : ReplyResult
        data class Failed(val reason: String) : ReplyResult
    }

    private val slots = ConcurrentHashMap<String, ReplySlot>()

    fun capture(sbn: StatusBarNotification, nowMs: Long = System.currentTimeMillis()): Boolean {
        prune(nowMs)
        val n = sbn.notification ?: return false
        val replyAction = findReplyAction(n) ?: return false
        val intent = replyAction.actionIntent ?: return false
        val inputs = replyAction.remoteInputs ?: return false
        val freeInput = inputs.firstOrNull { it.allowFreeFormInput } ?: return false
        val extras = n.extras ?: Bundle.EMPTY
        val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        slots[sbn.key] = ReplySlot(
            key = sbn.key,
            packageName = sbn.packageName.orEmpty(),
            sender = sender,
            actionIntent = intent,
            remoteInputs = arrayOf(freeInput),
            capturedAtMs = nowMs,
        )
        return true
    }

    fun canReply(key: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val slot = slots[key] ?: return false
        if (nowMs - slot.capturedAtMs > TTL_MS) {
            slots.remove(key)
            return false
        }
        return true
    }

    fun senderOf(key: String): String? = slots[key]?.sender?.takeIf { it.isNotBlank() }

    fun remove(key: String) {
        slots.remove(key)
    }

    fun clear() {
        slots.clear()
    }

    fun sendReply(
        context: Context,
        key: String,
        text: String,
        nowMs: Long = System.currentTimeMillis(),
    ): ReplyResult {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ReplyResult.Failed("empty")
        val slot = slots[key] ?: return ReplyResult.Expired
        if (nowMs - slot.capturedAtMs > TTL_MS) {
            slots.remove(key)
            return ReplyResult.Expired
        }
        val fillIn = Intent()
        val bundle = Bundle()
        for (input in slot.remoteInputs) {
            bundle.putCharSequence(input.resultKey, trimmed)
        }
        RemoteInput.addResultsToIntent(slot.remoteInputs, fillIn, bundle)
        return try {
            slot.actionIntent.send(context.applicationContext, 0, fillIn)
            slots.remove(key)
            ReplyResult.Sent
        } catch (e: PendingIntent.CanceledException) {
            slots.remove(key)
            ReplyResult.Expired
        } catch (e: Exception) {
            ReplyResult.Failed(e.javaClass.simpleName)
        }
    }

    private fun findReplyAction(n: Notification): Notification.Action? {
        n.actions?.firstOrNull(::hasFreeFormRemoteInput)?.let { return it }
        @Suppress("DEPRECATION")
        val wearable = Notification.WearableExtender(n).actions
        return wearable.firstOrNull(::hasFreeFormRemoteInput)
    }

    private fun hasFreeFormRemoteInput(action: Notification.Action?): Boolean {
        val inputs = action?.remoteInputs ?: return false
        return action.actionIntent != null && inputs.any { it.allowFreeFormInput }
    }

    private fun prune(nowMs: Long) {
        slots.entries.removeIf { nowMs - it.value.capturedAtMs > TTL_MS }
    }
}
