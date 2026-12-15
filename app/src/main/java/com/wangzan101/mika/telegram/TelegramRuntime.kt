package com.wangzan101.mika.telegram

import android.content.Context
import android.util.Log
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.channel.AndroidChannelHost
import com.wangzan101.mika.channel.BaseChannelRuntime
import com.wangzan101.mika.channel.ChannelConnectionState
import com.wangzan101.mika.channel.ChannelReconnect
import com.wangzan101.mika.core.cap.telegram.TelegramAccount
import com.wangzan101.mika.core.cap.telegram.TelegramApi
import com.wangzan101.mika.core.cap.telegram.TelegramApiException
import com.wangzan101.mika.core.cap.telegram.TelegramBotInfo
import com.wangzan101.mika.core.cap.telegram.isRevokedToken
import com.wangzan101.mika.core.net.NetProxy
import com.wangzan101.mika.core.run.ChannelPeer
import com.wangzan101.mika.core.run.Delivery
import com.wangzan101.mika.i18n.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/**
 * Single-account, private-DM Telegram bot runtime. Foreground keep-alive runs in [TelegramService];
 * task scheduling and execution run through [com.wangzan101.mika.task.TaskService].
 */
class TelegramRuntime(
    private val context: Context,
    val store: TelegramStore,
    client: OkHttpClient? = null,
) : BaseChannelRuntime(AndroidChannelHost(context), store.account() != null) {
    private val http = client ?: NetProxy.shared.client(
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS),
    )
    private val api = TelegramApi(http)
    private val app get() = context.applicationContext as MikaApp

    override val channel = TelegramChannel(
        store,
        api,
        activeAsk = { threadId -> app.taskState.run(threadId)?.activeAsk },
        imageFiles = androidTelegramImages(context, api),
        imageFailureText = { tr(R.string.telegram_image_receive_failed) },
        reportImageFailure = ::reportImageFailure,
    )

    private suspend fun reportImageFailure(peer: ChannelPeer, notice: Delivery.Notice) {
        app.outbox.deliver(channel, peer, notice)
    }

    val allowUnlock: StateFlow<Boolean> = store.allowUnlock

    override val service = TelegramService::class.java
    override val remoteUnlock = true
    override fun canUnlock(peer: ChannelPeer) = store.canUnlock(peer)
    fun acknowledge(messageId: String) = store.acknowledge(messageId)

    override fun boundPeer() = store.account()?.let {
        ChannelPeer(TelegramChannel.ID, it.ownerUserId.toString(), "")
    }
    override fun receiving() = store.enabled()
    override fun writeEnabled(enabled: Boolean) {
        store.setEnabled(enabled)
    }
    override fun clearBinding() {
        store.clear()
    }

    fun setUnlockAllowed(allowed: Boolean) = store.setUnlockAllowed(allowed)

    suspend fun verifyBotToken(rawToken: String): TelegramBotInfo = withContext(Dispatchers.IO) {
        val token = TelegramApi.sanitizeToken(rawToken)
        require(TelegramApi.isValidTokenFormat(token)) { "Invalid Telegram bot token format" }
        val info = api.getMe(token)
        runCatching { api.deleteWebhook(token) }
        info
    }

    fun generatePairCode(): String {
        val bytes = ByteArray(9)
        SecureRandom().nextBytes(bytes)
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return bytes.joinToString("") { b -> alphabet[(b.toInt() and 0xFF) % alphabet.length].toString() }
    }

    suspend fun awaitPairing(
        rawToken: String,
        botInfo: TelegramBotInfo,
        pairCode: String,
        welcomeMessage: String,
    ): TelegramAccount = withContext(Dispatchers.IO) {
        val token = TelegramApi.sanitizeToken(rawToken)
        val attempt = beginPairing()
        var offset = store.offset()
        while (currentCoroutineContext().isActive) {
            val updates = api.getUpdatesCancellable(token, offset, timeoutSeconds = 20)
            for (u in updates) {
                if (u.updateId + 1 > offset) offset = u.updateId + 1
                val msg = u.message ?: continue
                if (msg.chat.type != "private") continue
                val sender = msg.from ?: continue
                if (sender.isBot) continue
                val payload = TelegramApi.extractStartPayload(msg.userText()) ?: continue
                if (payload != pairCode) continue

                val account = TelegramAccount(
                    botToken = token,
                    botId = botInfo.id,
                    botUsername = botInfo.username,
                    botName = botInfo.firstName,
                    ownerUserId = sender.id,
                    ownerChatId = msg.chat.id,
                    ownerUsername = sender.username,
                    ownerDisplayName = sender.displayName(),
                )
                finishPairing(attempt) {
                    store.saveAccount(account, initialOffset = offset)
                    store.setEnabled(true)
                }
                runCatching { api.sendMessage(token, msg.chat.id, welcomeMessage) }
                return@withContext account
            }
        }
        throw CancellationException("Pairing cancelled")
    }

    suspend fun sendTestMessage(text: String) = withContext(Dispatchers.IO) {
        val account = checkNotNull(store.account()) { "Telegram not paired" }
        api.sendMessage(account.botToken, account.ownerChatId, text)
    }

    internal override suspend fun monitorLoop(backoff: ChannelReconnect) {
        // The first successful poll should verify the connection even if no message is waiting.
        var verified = false
        while (currentCoroutineContext().isActive && store.enabled()) {
            val current = store.account() ?: return
            try {
                val timeout = if (verified) TelegramApi.DEFAULT_POLL_TIMEOUT_SEC else 0
                if (channel.pollOnce(timeoutSeconds = timeout) != null) {
                    verified = true
                    publish(backoff, ChannelConnectionState.Connected)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                verified = false
                if (e.isRevokedToken()) {
                    // token 被撤销或作废:重试不会好。和微信一样关掉接收、改成「需要重新绑定」、停掉保活服务
                    Log.w(TAG, "Telegram bot token rejected: ${e.message}")
                    rejected(backoff)
                    return
                }
                if (e is TelegramApiException && e.code == 409) {
                    if (currentCoroutineContext().isActive && store.account() == current) {
                        runCatching { api.deleteWebhook(current.botToken) }
                    }
                }
                Log.w(TAG, "Telegram poll failed", e)
                publish(backoff, ChannelConnectionState.Failed(e.message ?: e::class.simpleName.orEmpty()))
                delay(backoff.nextDelay())
            }
        }
    }

    companion object {
        private const val TAG = "MikaTelegram"
    }
}
