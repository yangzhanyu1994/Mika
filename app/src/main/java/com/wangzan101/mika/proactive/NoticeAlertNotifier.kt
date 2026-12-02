package com.wangzan101.mika.proactive

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.wangzan101.mika.R
import com.wangzan101.mika.core.proactive.AlertUrgency
import com.wangzan101.mika.core.proactive.NoticeUrgentDetector
import com.wangzan101.mika.ui.MainActivity
import java.util.concurrent.ConcurrentHashMap

/**
 * 主动重要事件系统通知发送器：
 * - 创建独立的高优先级渠道 `mika_proactive_alert`，支持锁屏隐私摘要与横幅弹窗；
 * - 发通知前强制执行验证码隐私拦截；
 * - 点击通知携带完整摘要跳入 [MainActivity]，由 Mika 自动打开「通知提醒」对话接管处理。
 */
object NoticeAlertNotifier {
    const val CHANNEL = "mika_proactive_alert"
    private val activeIds = ConcurrentHashMap<String, Int>()

    private fun idOf(key: String): Int = 42_000 + (key.hashCode() and 0x0FFF)

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val notifications = context.getSystemService(NotificationManager::class.java) ?: return
        if (notifications.getNotificationChannel(CHANNEL) != null) return
        val channel = NotificationChannel(
            CHANNEL,
            context.getString(R.string.proactive_alert_channel),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            enableVibration(true)
            setShowBadge(true)
        }
        notifications.createNotificationChannel(channel)
    }

    fun post(
        context: Context,
        key: String,
        appLabel: String,
        title: String,
        text: String,
        reason: String,
        urgency: AlertUrgency,
        postedAtMs: Long,
    ): Boolean {
        if (NoticeUrgentDetector.isSensitiveOtp(title, text)) return false
        val notifications = context.getSystemService(NotificationManager::class.java) ?: return false
        if (!notifications.areNotificationsEnabled()) return false
        ensureChannel(context)

        val snippet = text.trim().take(240)
        val summary = buildString {
            if (title.isNotBlank() && !title.equals(appLabel, ignoreCase = true)) {
                append(title.trim())
                if (snippet.isNotEmpty()) append("：")
            }
            append(snippet)
        }.ifBlank { appLabel }
        val bigBody = if (reason.isNotBlank()) "$summary\n$reason" else summary

        val id = idOf(key)
        val openIntent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_OPEN_PROACTIVE_ALERT_KEY, key)
            .putExtra(MainActivity.EXTRA_OPEN_PROACTIVE_ALERT_APP, appLabel)
            .putExtra(MainActivity.EXTRA_OPEN_PROACTIVE_ALERT_TITLE, title)
            .putExtra(MainActivity.EXTRA_OPEN_PROACTIVE_ALERT_TEXT, text.trim().take(400))
            .putExtra(MainActivity.EXTRA_OPEN_PROACTIVE_ALERT_REASON, reason)
            .putExtra(MainActivity.EXTRA_OPEN_PROACTIVE_ALERT_AT, postedAtMs)
        val openPending = PendingIntent.getActivity(
            context,
            id,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val header = when (urgency) {
            AlertUrgency.Urgent -> context.getString(R.string.proactive_alert_urgent_title, appLabel)
            AlertUrgency.Important -> context.getString(R.string.proactive_alert_important_title, appLabel)
        }
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(header)
            .setContentText(summary)
            .setStyle(Notification.BigTextStyle().bigText(bigBody))
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setWhen(postedAtMs)
            .setShowWhen(true)
            .build()

        notifications.notify(id, notification)
        activeIds[key] = id
        return true
    }

    fun cancel(context: Context, key: String) {
        val id = activeIds.remove(key) ?: idOf(key)
        context.getSystemService(NotificationManager::class.java)?.cancel(id)
    }

    fun cancelAll(context: Context) {
        val notifications = context.getSystemService(NotificationManager::class.java)
        val keys = activeIds.keys.toList()
        for (k in keys) {
            val id = activeIds.remove(k) ?: continue
            notifications?.cancel(id)
        }
    }
}
