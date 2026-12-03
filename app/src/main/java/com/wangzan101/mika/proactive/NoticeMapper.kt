package com.wangzan101.mika.proactive

import android.app.Notification
import android.os.Bundle
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.wangzan101.mika.core.proactive.NoticeMessage
import com.wangzan101.mika.core.proactive.NoticeRecord

/** 从系统通知里原样取出的几项(都还没清洗);[RawNotice.toRecord] 是纯函数,可以在电脑上测。 */
data class RawNotice(
    val key: String,
    val packageName: String,
    /** 系统记下的发出时间(StatusBarNotification.postTime),不用 App 自己填的 `when`。 */
    val postTime: Long,
    val title: String?,
    val bigText: String?,
    val text: String?,
    val messages: List<NoticeMessage>,
    val messagingStyle: Boolean,
    val flags: Int,
    val ongoing: Boolean,
    val clearable: Boolean,
    val category: String?,
    /** 会话样式里系统另给的会话名(群名);没有为 null。 */
    val conversationTitle: String? = null,
    /** 会话样式里系统说的「这是不是群聊」;没说为 null。 */
    val groupConversation: Boolean? = null,
    /** 系统给这条通知排的重要程度(NotificationManager.IMPORTANCE_*);拿不到为 null。 */
    val importance: Int? = null,
    /** InboxStyle 多行文本（Notification.EXTRA_TEXT_LINES），没有则为空。 */
    val textLines: List<String> = emptyList(),
    /** 无同组子通知且自身带有实际内容的独立汇总通知，不应被当作纯折叠汇总丢弃。 */
    val standaloneSummary: Boolean = false,
) {
    /** 正文优先取展开后的长文本，其次 InboxStyle 多行，再其次常规正文或最新会话消息。 */
    fun toRecord(): NoticeRecord {
        val linesText = textLines.takeLast(5).joinToString(" / ")
        val resolvedText = when {
            !bigText.isNullOrBlank() -> bigText
            linesText.isNotBlank() && (text.isNullOrBlank() || textLines.size > 1) -> linesText
            !text.isNullOrBlank() -> text
            messages.isNotEmpty() -> messages.last().text
            else -> ""
        }
        return NoticeRecord(
            key = key,
            packageName = packageName,
            postedAtMs = postTime,
            title = title.orEmpty(),
            text = resolvedText,
            messages = messages,
            conversation = messagingStyle || messages.isNotEmpty(),
            ongoing = ongoing || flags and Notification.FLAG_ONGOING_EVENT != 0,
            groupSummary = (flags and Notification.FLAG_GROUP_SUMMARY != 0) && !standaloneSummary,
            foregroundService = flags and Notification.FLAG_FOREGROUND_SERVICE != 0,
            clearable = clearable,
            category = category,
            // 只有带会话样式的才信这两项:别的通知里这两个键没有约定的意思
            group = groupConversation.takeIf { messagingStyle || messages.isNotEmpty() },
            conversationTitle = conversationTitle?.takeIf { messagingStyle || messages.isNotEmpty() },
            // 「默认」以下(低、最低)是不出声的;拿不到重要程度时当会出声
            silent = importance != null && importance < IMPORTANCE_DEFAULT,
        )
    }

    private companion object {
        /** NotificationManager.IMPORTANCE_DEFAULT。 */
        const val IMPORTANCE_DEFAULT = 3
    }
}

/**
 * StatusBarNotification → [RawNotice]。通知的 extras 是别的 App 塞进来的,读的时候可能抛任何异常:
 * 调用方([read])整个兜住,读不了就当没有这条。
 */
object NoticeMapper {
    fun read(sbn: StatusBarNotification): RawNotice? = runCatching { readUnsafe(sbn) }.getOrNull()

    private fun readUnsafe(sbn: StatusBarNotification): RawNotice {
        val n = sbn.notification
        val extras = n.extras ?: Bundle.EMPTY
        val style = runCatching { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n) }.getOrNull()
        val messages = style?.messages?.map { m ->
            NoticeMessage(m.person?.name?.toString(), m.text?.toString().orEmpty(), m.timestamp)
        } ?: legacyMessages(extras)
        val textLines = runCatching { extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES) }.getOrNull()
            .orEmpty()
            .mapNotNull { it?.toString()?.trim()?.takeIf { line -> line.isNotBlank() } }
        return RawNotice(
            key = sbn.key,
            packageName = sbn.packageName,
            postTime = sbn.postTime,
            title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            messages = messages,
            messagingStyle = style != null,
            flags = n.flags,
            ongoing = sbn.isOngoing,
            clearable = sbn.isClearable,
            category = n.category,
            conversationTitle = (style?.conversationTitle ?: extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE))?.toString(),
            groupConversation = if (extras.containsKey(Notification.EXTRA_IS_GROUP_CONVERSATION)) extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
                else style?.isGroupConversation?.takeIf { it },
            textLines = textLines,
        )
    }

    private val COUNT_PLACEHOLDER = Regex("^\\d+\\s*(?:条新消息|条消息|条通知|new messages?|messages?)$", RegexOption.IGNORE_CASE)

    /** 独立汇总通知是否携带了除单纯未读计数之外的实质消息内容。 */
    fun hasStandaloneContent(raw: RawNotice): Boolean {
        val body = raw.bigText?.trim()?.takeIf { it.isNotEmpty() }
            ?: raw.textLines.lastOrNull { it.isNotBlank() }?.trim()
            ?: raw.text?.trim()?.takeIf { it.isNotEmpty() }
            ?: raw.messages.lastOrNull()?.text?.trim()?.takeIf { it.isNotEmpty() }
        if (body.isNullOrBlank()) return false
        return !COUNT_PLACEHOLDER.matches(body)
    }

    /** 没能取出会话样式时,直接读 EXTRA_MESSAGES 里的每条消息(键名与系统 Notification.MessagingStyle.Message 一致)。 */
    @Suppress("DEPRECATION")
    private fun legacyMessages(extras: Bundle): List<NoticeMessage> =
        runCatching { extras.getParcelableArray(Notification.EXTRA_MESSAGES) }.getOrNull().orEmpty().mapNotNull { p ->
            val b = p as? Bundle ?: return@mapNotNull null
            val text = b.getCharSequence("text")?.toString() ?: return@mapNotNull null
            NoticeMessage(b.getCharSequence("sender")?.toString(), text, b.getLong("time"))
        }
}
