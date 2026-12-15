package com.wangzan101.mika.discord

import android.content.Context
import android.util.Log
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.channel.AndroidChannelHost
import com.wangzan101.mika.channel.BaseChannelRuntime
import com.wangzan101.mika.channel.ChannelConnectionState
import com.wangzan101.mika.channel.ChannelReconnect
import com.wangzan101.mika.core.cap.discord.DiscordApi
import com.wangzan101.mika.core.cap.discord.DiscordAuthException
import com.wangzan101.mika.core.cap.discord.DiscordBotIdentity
import com.wangzan101.mika.core.cap.discord.DiscordGateway
import com.wangzan101.mika.core.cap.discord.DiscordMessage
import com.wangzan101.mika.core.net.NetProxy
import com.wangzan101.mika.core.run.ChannelPeer
import com.wangzan101.mika.core.run.Delivery
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.channel.MissedDmPage
import com.wangzan101.mika.channel.MissedDmReview
import com.wangzan101.mika.channel.MissedDmText
import com.wangzan101.mika.settings.KeystoreKeyCipher
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

data class DiscordPairingSession(
    val code: String,
    val inviteUrl: String,
    val dmUrl: String,
)

/**
 * 单账号、只收主人私信的 Discord 机器人运行时。网关长连接由 [DiscordService] 保活,
 * 任务进 TaskService;路由、收件规则、保活服务、网络切换都用 `channel/` 里和微信、Telegram 共用的那一套。
 */
class DiscordRuntime(
    private val context: Context,
    val store: DiscordStore = DiscordStore(context),
    client: OkHttpClient? = null,
) : BaseChannelRuntime(AndroidChannelHost(context), store.current() != null) {
    private val http = client ?: NetProxy.shared.client(
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS),
    )
    /** 同一份代理设置和连接池;长连接不设读超时,靠 ping 保活。 */
    private val socketHttp = http.newBuilder().readTimeout(0, TimeUnit.SECONDS).pingInterval(30, TimeUnit.SECONDS).build()
    private val api = DiscordApi(http)
    private val gateway = DiscordGateway(socketHttp)
    private val app get() = context.applicationContext as MikaApp

    internal val missedDm = MissedDmReview(
        File(context.filesDir, "discord/missed-dm.enc"),
        KeystoreKeyCipher("mika-discord-missed-dm"),
    )

    internal fun reviewBinding(account: DiscordAccount): String =
        listOf(account.botUserId, account.ownerUserId, account.dmChannelId).joinToString(":")

    internal fun setMissedDmReview(enabled: Boolean) {
        val account = store.current() ?: return
        if (enabled && !account.enabled) return
        missedDm.setEnabled(reviewBinding(account), MissedDmReview.discordCursor(System.currentTimeMillis()), enabled)
    }

    private var reviewJob: Job? = null
    @Synchronized private fun launchReviewCheck(account: DiscordAccount) {
        val boundary = MissedDmReview.discordCursor(System.currentTimeMillis())
        if (store.current() != account || !account.enabled || reviewJob?.isActive == true ||
            missedDm.state.value.binding != reviewBinding(account)) return
        reviewJob = scope.launch { checkMissedDm(account, boundary) }
    }

    internal fun refreshMissedDmReview() {
        val account = store.current()?.takeIf { it.enabled } ?: return
        launchReviewCheck(account)
    }

    private suspend fun checkMissedDm(account: DiscordAccount, boundary: String) {
        missedDm.check(reviewBinding(account), boundary, { store.current() == account && account.enabled }) { lower, before, limit ->
            val items = api.privateHistoryPage(account.botToken, account.dmChannelId, before, limit)
            val ids = items.map { it.id }
            val owner = items.filter { it.channelId == account.dmChannelId && it.guildId == null &&
                it.author.id == account.ownerUserId && !it.author.bot }
                .mapNotNull { reviewText(it.id, it.content) }
            MissedDmPage(ids, owner, items.size >= limit)
        }
    }

    private fun reviewText(id: String, raw: String): MissedDmText? {
        val text = raw.trim().take(2000)
        if (text.isBlank() || text.startsWith("!pair ", ignoreCase = true) ||
            text.startsWith("/pair ", ignoreCase = true)
        ) return null
        return MissedDmText(id, text)
    }

    override val channel = DiscordChannel(
        api = api,
        store = store,
        images = androidDiscordImages(context, api) { DiscordApi.MAX_DOWNLOAD_BYTES },
        imageDownloadLimit = { DiscordApi.MAX_DOWNLOAD_BYTES },
        imageFailureText = { tr(R.string.discord_image_download_failed) },
        activeAsk = { threadId -> app.taskState.run(threadId)?.activeAsk },
        reportImageFailure = ::reportImageFailure,
    )

    private suspend fun reportImageFailure(peer: ChannelPeer, notice: Delivery.Notice) {
        app.outbox.deliver(channel, peer, notice)
    }

    val account: StateFlow<DiscordAccount?> = store.account
    val unlockAllowed: StateFlow<Boolean> = store.unlockAllowed

    override val service = DiscordService::class.java
    override val remoteUnlock = true
    override fun canUnlock(peer: ChannelPeer) = store.canUnlock(peer)

    override fun boundPeer() = store.current()?.let {
        ChannelPeer(DiscordChannel.ID, it.ownerUserId, it.dmChannelId)
    }
    override fun receiving() = store.current()?.enabled == true
    override fun writeEnabled(enabled: Boolean) {
        store.setEnabled(enabled)
    }
    override fun clearBinding() {
        runCatching { missedDm.setEnabled("", "", false) }
        store.clear()
    }
    override fun stopExtras() {
        reviewJob?.cancel()
        reviewJob = null
    }

    fun setUnlockAllowed(allowed: Boolean) = store.setUnlockAllowed(allowed)

    suspend fun verifyBotToken(rawToken: String): DiscordBotIdentity = withContext(Dispatchers.IO) {
        api.verifyBot(rawToken)
    }

    fun generatePairingSession(identity: DiscordBotIdentity): DiscordPairingSession {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val rnd = SecureRandom()
        val code = buildString(6) { repeat(6) { append(alphabet[rnd.nextInt(alphabet.length)]) } }
        return DiscordPairingSession(
            code = code,
            inviteUrl = DiscordApi.botInviteUrl(identity.application.id),
            dmUrl = DiscordApi.dmProfileUrl(identity.user.id),
        )
    }

    /**
     * 等用户在私信里发配对码。网关随时可能让会话正常结束(要求重连、会话失效),那就接着连,
     * 直到收到配对码;连接出错(token 被拒等)直接抛给调用方,不会一直卡在等待里。
     */
    suspend fun awaitPairing(
        rawToken: String,
        identity: DiscordBotIdentity,
        code: String,
        confirmationText: String,
    ): DiscordAccount = withContext(Dispatchers.IO) {
        val token = DiscordApi.sanitizeToken(rawToken)
        val attempt = beginPairing()
        val paired = CompletableDeferred<DiscordMessage>()
        val listener = launch {
            pairingSessions(token) { message ->
                if (DiscordApi.extractPairCode(message.content, code)) paired.complete(message)
            }
        }
        val message = paired.await()
        listener.cancel()
        val account = DiscordAccount(
            botToken = token,
            botUserId = identity.user.id,
            botUsername = identity.user.username,
            botDisplayName = identity.user.displayLabel(),
            applicationId = identity.application.id,
            ownerUserId = message.author.id,
            ownerUsername = message.author.displayLabel(),
            dmChannelId = message.channelId,
            enabled = true,
        )
        finishPairing(attempt) {
            if (missedDm.state.value.binding.isNotEmpty() && missedDm.state.value.binding != reviewBinding(account)) {
                runCatching { missedDm.setEnabled("", "", false) }
            }
            store.saveAccount(account)
            store.acknowledge(message.id)
        }
        runCatching { api.sendMessage(token, message.channelId, confirmationText, message.id) }
        account
    }

    private suspend fun pairingSessions(token: String, onMessage: (DiscordMessage) -> Unit) {
        val pairingRetry = ChannelReconnect()
        var resume = DiscordGateway.ResumeState()
        while (currentCoroutineContext().isActive) {
            resume = gateway.runSession(api.getGatewayUrl(token), token, resume) { event ->
                if (event is DiscordGateway.Event.Connected) pairingRetry.connected()
                if (event is DiscordGateway.Event.Message) onMessage(event.message)
            }
            delay(pairingRetry.nextDelay())
        }
    }

    suspend fun sendTestMessage(text: String) = withContext(Dispatchers.IO) {
        val account = checkNotNull(store.current()) { "Discord account not bound" }
        api.sendMessage(account.botToken, account.dmChannelId, text)
    }

    internal override suspend fun monitorLoop(backoff: ChannelReconnect) {
        var resume = DiscordGateway.ResumeState()
        while (currentCoroutineContext().isActive) {
            val account = store.current()?.takeIf { it.enabled } ?: return
            try {
                resume = gateway.runSession(api.getGatewayUrl(account.botToken), account.botToken, resume) { event ->
                    when (event) {
                        is DiscordGateway.Event.Connected -> {
                            if (!publish(backoff, ChannelConnectionState.Connected)) return@runSession
                            channel.replayPending()
                            launchReviewCheck(account)
                        }
                        is DiscordGateway.Event.Message -> {
                            if (store.current() != account) return@runSession
                            channel.handleIncoming(event.message)
                            val incoming = event.message
                            if (store.current() == account && incoming.author.id == account.ownerUserId &&
                                !incoming.author.bot && incoming.channelId == account.dmChannelId && incoming.guildId == null
                            ) runCatching { missedDm.receivedLive(reviewBinding(account), incoming.id) }
                        }
                    }
                }
                publish(backoff, ChannelConnectionState.Connecting)
            } catch (e: CancellationException) {
                throw e
            } catch (e: DiscordAuthException) {
                // token 被重置或机器人被删:重试不会好。关掉接收、改成「需要重新绑定」、停掉保活服务
                Log.w(TAG, "Discord bot token rejected: ${e.message}")
                rejected(backoff)
                return
            } catch (e: Exception) {
                Log.w(TAG, "Discord gateway failed", e)
                publish(backoff, ChannelConnectionState.Failed(e.message ?: e::class.simpleName.orEmpty()))
            }
            delay(backoff.nextDelay())
        }
    }

    companion object {
        private const val TAG = "MikaDiscord"
    }
}
