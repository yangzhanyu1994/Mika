package com.wangzan101.mika.slack

import com.wangzan101.mika.channel.acknowledging
import com.wangzan101.mika.channel.decryptAccount
import com.wangzan101.mika.channel.encryptAccount
import android.content.Context
import android.util.Log
import com.wangzan101.mika.channel.PendingChannelMessage
import com.wangzan101.mika.core.cap.slack.SlackMessage
import com.wangzan101.mika.core.run.ChannelPeer
import com.wangzan101.mika.core.workspace.AtomicFiles
import com.wangzan101.mika.settings.KeyCipher
import com.wangzan101.mika.settings.KeystoreKeyCipher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class SlackAccount(
    val botToken: String,
    val appToken: String,
    val botUserId: String,
    val botName: String,
    val teamId: String,
    val teamName: String = "",
    val ownerUserId: String,
    val dmChannelId: String,
    val enabled: Boolean = true,
)

@Serializable
internal data class SlackIncoming(val message: SlackMessage, val askId: String?)

@Serializable
private data class SlackState(
    /** Null only in the legacy journal, where the encrypted credentials carry this flag. */
    val enabled: Boolean? = null,
    /** 每个对话最近一条用户消息所在的消息列(thread_ts):回复挂在同一列下面;不在列里就为空。 */
    val recentThreads: Map<String, String> = emptyMap(),
    val pending: List<PendingChannelMessage> = emptyList(),
    val acknowledgedMessages: List<String> = emptyList(),
    val incoming: List<SlackIncoming> = emptyList(),
)

@Serializable
private data class SlackUnlockGrant(
    val allowed: Boolean = false,
    val ownerUserId: String = "",
    val dmChannelId: String = "",
)

/** Slack 账号(加密)、收件箱记录(待处理 + 已确认的事件 id)和远程解锁授权。 */
class SlackStore internal constructor(
    private val dir: File,
    private val cipher: KeyCipher,
) {
    constructor(context: Context) : this(File(context.filesDir, "slack"), KeystoreKeyCipher("mika-slack-account"))

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val accountFile get() = File(dir, "account.enc")
    private val stateFile get() = File(dir, "state.json")
    private val unlockFile get() = File(dir, "unlock.json")

    private var state = readState()
    private val _account = MutableStateFlow(readAccount())
    val account: StateFlow<SlackAccount?> = _account.asStateFlow()

    private val _unlockAllowed = MutableStateFlow(readUnlock()?.allowed == true)
    val unlockAllowed: StateFlow<Boolean> = _unlockAllowed.asStateFlow()

    @Synchronized fun current(): SlackAccount? = _account.value

    /** 换了主人或应用就从空收件箱重新开始;同一账号重新绑定保留未处理的消息。 */
    @Synchronized fun saveAccount(account: SlackAccount) {
        val previous = _account.value
        val sameBinding = previous != null && previous.ownerUserId == account.ownerUserId &&
            previous.botUserId == account.botUserId && previous.dmChannelId == account.dmChannelId &&
            previous.teamId == account.teamId
        val encrypted = json.encryptAccount(SlackAccount.serializer(), account, cipher)
        dir.mkdirs()
        if (!sameBinding) setUnlockAllowed(false)
        // A crash between the two files must leave neither account enabled with the other's inbox.
        writeState(if (sameBinding) state.copy(enabled = false) else SlackState(enabled = false))
        _account.value = previous?.copy(enabled = false)
        AtomicFiles.write(accountFile, encrypted, durable = true)
        _account.value = account.copy(enabled = false)
        if (account.enabled) setEnabled(true)
    }

    /** No Keystore I/O on token rejection or on the notification's off switch. */
    @Synchronized fun setEnabled(enabled: Boolean) {
        val current = _account.value ?: return
        val next = current.copy(enabled = enabled)
        if (!enabled) _account.value = next
        try {
            writeState(state.copy(enabled = enabled))
        } catch (failure: Exception) {
            if (!enabled) {
                state = state.copy(enabled = false)
                runCatching { setUnlockAllowed(false) }.onFailure { failure.addSuppressed(it) }
            }
            throw failure
        }
        _account.value = next
    }

    @Synchronized fun isOwner(userId: String, channelId: String): Boolean {
        val acc = _account.value ?: return false
        return acc.ownerUserId == userId && acc.dmChannelId == channelId
    }

    /** 已绑定、打开着,且是主人的私信对话。 */
    @Synchronized fun accepts(peer: ChannelPeer): Boolean {
        val acc = _account.value ?: return false
        return acc.enabled && peer.channelId == SlackChannel.ID && isOwner(peer.peerId, peer.threadId)
    }

    @Synchronized fun setUnlockAllowed(allowed: Boolean) {
        dir.mkdirs()
        val acc = _account.value
        val grant = if (allowed && acc != null) {
            SlackUnlockGrant(allowed = true, ownerUserId = acc.ownerUserId, dmChannelId = acc.dmChannelId)
        } else {
            SlackUnlockGrant(allowed = false)
        }
        AtomicFiles.write(unlockFile, json.encodeToString(SlackUnlockGrant.serializer(), grant), durable = true)
        _unlockAllowed.value = grant.allowed
    }

    @Synchronized fun canUnlock(peer: ChannelPeer?): Boolean {
        if (peer == null || !accepts(peer)) return false
        val grant = readUnlock()?.takeIf { it.allowed } ?: return false
        return peer.peerId == grant.ownerUserId && peer.threadId == grant.dmChannelId
    }

    @Synchronized fun hasMessage(messageId: String): Boolean =
        messageId in state.acknowledgedMessages || state.pending.any { it.messageId == messageId } ||
            state.incoming.any { it.message.eventId == messageId }

    /** 接到事件时先写快照。Socket 确认后重启也能从这里继续下载和投递。 */
    @Synchronized internal fun stage(incoming: SlackIncoming, peer: ChannelPeer, account: SlackAccount): Boolean {
        if (current() != account || !accepts(peer) || hasMessage(incoming.message.eventId)) return false
        writeState(state.copy(incoming = state.incoming + incoming))
        return true
    }

    @Synchronized internal fun incoming(): List<SlackIncoming> = state.incoming

    /** 同一次写盘把原始事件换成已准备好的消息，重启时可以继续投递。 */
    @Synchronized internal fun prepare(incoming: SlackIncoming, pending: PendingChannelMessage, account: SlackAccount): Boolean {
        if (current() != account || !accepts(pending.peer) || incoming !in state.incoming) return false
        val key = peerKey(pending.peer)
        val threadTs = incoming.message.threadTs
        val threads = if (threadTs.isNullOrBlank()) state.recentThreads - key else state.recentThreads + (key to threadTs)
        writeState(state.copy(incoming = state.incoming - incoming, pending = state.pending + pending, recentThreads = threads))
        return true
    }

    @Synchronized fun lastThread(peer: ChannelPeer): String? = state.recentThreads[peerKey(peer)]

    @Synchronized fun pending(): List<PendingChannelMessage> = state.pending

    @Synchronized internal fun discard(incoming: SlackIncoming, account: SlackAccount) {
        if (current() == account && incoming in state.incoming) acknowledge(incoming.message.eventId)
    }

    @Synchronized fun acknowledge(messageId: String) {
        if (messageId in state.acknowledgedMessages && state.pending.none { it.messageId == messageId } &&
            state.incoming.none { it.message.eventId == messageId }
        ) return
        writeState(
            state.copy(
                pending = state.pending.filterNot { it.messageId == messageId },
                incoming = state.incoming.filterNot { it.message.eventId == messageId },
                acknowledgedMessages = state.acknowledgedMessages.acknowledging(messageId, MAX_ACKNOWLEDGED_MESSAGES),
            ),
        )
    }

    @Synchronized fun clear() {
        accountFile.delete()
        stateFile.delete()
        unlockFile.delete()
        state = SlackState()
        _account.value = null
        _unlockAllowed.value = false
    }

    private fun readAccount(): SlackAccount? = runCatching {
        if (!accountFile.isFile) return@runCatching null
        json.decryptAccount(SlackAccount.serializer(), accountFile.readBytes(), cipher, state.enabled) { account, enabled ->
            account.copy(enabled = enabled ?: account.enabled)
        }
    }.onFailure { Log.w(TAG, "Failed to read slack account", it) }.getOrNull()

    private fun readState(): SlackState = runCatching {
        if (!stateFile.isFile) SlackState(enabled = false) else json.decodeFromString(SlackState.serializer(), stateFile.readText())
    }.getOrElse { SlackState(enabled = false) }

    private fun writeState(next: SlackState) {
        dir.mkdirs()
        AtomicFiles.write(stateFile, json.encodeToString(SlackState.serializer(), next), durable = true)
        state = next
    }

    private fun readUnlock(): SlackUnlockGrant? = runCatching {
        if (!unlockFile.isFile) return@runCatching null
        json.decodeFromString(SlackUnlockGrant.serializer(), unlockFile.readText())
    }.getOrNull()

    private fun peerKey(peer: ChannelPeer) = "${peer.peerId}:${peer.threadId}"

    companion object {
        private const val TAG = "SlackStore"
        internal const val MAX_ACKNOWLEDGED_MESSAGES = 512
    }
}
