package com.wangzan101.mika.slack

import android.content.Context
import android.util.Log
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.channel.AndroidChannelHost
import com.wangzan101.mika.channel.BaseChannelRuntime
import com.wangzan101.mika.channel.ChannelConnectionState
import com.wangzan101.mika.channel.ChannelReconnect
import com.wangzan101.mika.core.cap.slack.SlackApi
import com.wangzan101.mika.core.cap.slack.SlackAuthException
import com.wangzan101.mika.core.cap.slack.SlackBotIdentity
import com.wangzan101.mika.core.cap.slack.SlackMessage
import com.wangzan101.mika.core.cap.slack.SlackSocket
import com.wangzan101.mika.core.cap.slack.SlackSocketDisabledException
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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

data class SlackPairingSession(
    val code: String,
    val dmUrl: String,
)

/**
 * 单账号、只收主人私信的 Slack 应用运行时(Socket Mode)。长连接由 [SlackService] 保活,
 * 任务进 TaskService;路由、收件规则、保活服务、网络切换都用 `channel/` 里各渠道共用的那一套。
 */
class SlackRuntime(
    private val context: Context,
    val store: SlackStore = SlackStore(context),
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
    private val api = SlackApi(http)
    private val socket = SlackSocket(socketHttp)
    private val app get() = context.applicationContext as MikaApp

    internal val missedDm = MissedDmReview(
        File(context.filesDir, "slack/missed-dm.enc"),
        KeystoreKeyCipher("mika-slack-missed-dm"),
    )

    internal fun reviewBinding(account: SlackAccount): String =
        listOf(account.botUserId, account.ownerUserId, account.dmChannelId).joinToString(":")

    internal fun setMissedDmReview(enabled: Boolean) {
        val account = store.current() ?: return
        if (enabled && !account.enabled) return
        missedDm.setEnabled(reviewBinding(account), MissedDmReview.slackCursor(System.currentTimeMillis()), enabled)
    }

    private var reviewJob: Job? = null
    @Synchronized private fun launchReviewCheck(account: SlackAccount) {
        val boundary = MissedDmReview.slackCursor(System.currentTimeMillis())
        if (store.current() != account || !account.enabled || reviewJob?.isActive == true ||
            missedDm.state.value.binding != reviewBinding(account)) return
        reviewJob = scope.launch { checkMissedDm(account, boundary) }
    }

    internal fun refreshMissedDmReview() {
        val account = store.current()?.takeIf { it.enabled } ?: return
        launchReviewCheck(account)
    }

    private suspend fun checkMissedDm(account: SlackAccount, boundary: String) {
        missedDm.check(reviewBinding(account), boundary, { store.current() == account && account.enabled }) { lower, before, limit ->
            val page = api.privateHistoryPage(account.botToken, account.dmChannelId, lower, before, limit)
            val ids = page.messages.map { it.ts }
            val owner = page.messages.filter { it.user == account.ownerUserId && it.botId == null && it.subtype == null }
                .mapNotNull { reviewText(it.ts, it.text) }
            MissedDmPage(ids, owner, page.hasMore)
        }
    }

    private fun reviewText(id: String, raw: String): MissedDmText? {
        val text = raw.trim().take(2000)
        if (text.isBlank() || text.startsWith("!pair ", ignoreCase = true) ||
            text.startsWith("/pair ", ignoreCase = true)
        ) return null
        return MissedDmText(id, text)
    }

    override val channel = SlackChannel(
        api = api,
        store = store,
        images = androidSlackImages(context, api) { SlackApi.MAX_DOWNLOAD_BYTES },
        imageDownloadLimit = { SlackApi.MAX_DOWNLOAD_BYTES },
        imageFailureText = { tr(R.string.slack_image_download_failed) },
        activeAsk = { threadId -> app.taskState.run(threadId)?.activeAsk },
        reportImageFailure = ::reportImageFailure,
    )

    private suspend fun reportImageFailure(peer: ChannelPeer, notice: Delivery.Notice) {
        app.outbox.deliver(channel, peer, notice)
    }

    val account: StateFlow<SlackAccount?> = store.account
    val unlockAllowed: StateFlow<Boolean> = store.unlockAllowed

    override val service = SlackService::class.java
    override val remoteUnlock = true
    override fun canUnlock(peer: ChannelPeer) = store.canUnlock(peer)

    override fun boundPeer() = store.current()?.let {
        ChannelPeer(SlackChannel.ID, it.ownerUserId, it.dmChannelId)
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

    suspend fun verifyTokens(rawBotToken: String, rawAppToken: String): SlackBotIdentity = withContext(Dispatchers.IO) {
        val identity = api.authTest(rawBotToken)
        api.openSocketConnection(rawAppToken)
        identity
    }

    fun generatePairingSession(identity: SlackBotIdentity): SlackPairingSession {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val rnd = SecureRandom()
        val code = buildString(6) { repeat(6) { append(alphabet[rnd.nextInt(alphabet.length)]) } }
        return SlackPairingSession(
            code = code,
            dmUrl = SlackApi.dmDeepLink(identity.teamId, identity.userId),
        )
    }

    /**
     * 等用户在私信里发配对码。Slack 随时可能下发 disconnect 让会话正常结束(刷新连接),那就接着连,
     * 直到收到配对码;连接出错(token 被拒、Socket Mode 没开等)直接抛给调用方,不会一直卡在等待里。
     */
    suspend fun awaitPairing(
        rawBotToken: String,
        rawAppToken: String,
        identity: SlackBotIdentity,
        code: String,
        confirmationText: String,
    ): SlackAccount = withContext(Dispatchers.IO) {
        val botToken = SlackApi.sanitizeToken(rawBotToken)
        val appToken = SlackApi.sanitizeToken(rawAppToken)
        val attempt = beginPairing()
        val paired = CompletableDeferred<SlackMessage>()
        val listener = launch {
            pairingSessions(appToken) { message ->
                if (message.userId != identity.userId && SlackApi.extractPairCode(message.text, code)) paired.complete(message)
            }
        }
        val message = paired.await()
        listener.cancel()
        val account = SlackAccount(
            botToken = botToken,
            appToken = appToken,
            botUserId = identity.userId,
            botName = identity.user.ifBlank { "Mika" },
            teamId = identity.teamId.ifBlank { message.teamId },
            teamName = identity.team,
            ownerUserId = message.userId,
            dmChannelId = message.channelId,
            enabled = true,
        )
        finishPairing(attempt) {
            if (missedDm.state.value.binding.isNotEmpty() && missedDm.state.value.binding != reviewBinding(account)) {
                runCatching { missedDm.setEnabled("", "", false) }
            }
            store.saveAccount(account)
            store.acknowledge(message.eventId)
        }
        runCatching { api.postMessage(botToken, message.channelId, confirmationText, message.threadTs) }
        account
    }

    private suspend fun pairingSessions(appToken: String, onMessage: (SlackMessage) -> Unit) {
        val pairingRetry = ChannelReconnect()
        while (currentCoroutineContext().isActive) {
            socket.runSession(api.openSocketConnection(appToken)) { event ->
                if (event is SlackSocket.Event.Connected) pairingRetry.connected()
                if (event is SlackSocket.Event.Message) onMessage(event.message)
            }
            delay(pairingRetry.nextDelay())
        }
    }

    suspend fun sendTestMessage(text: String) = withContext(Dispatchers.IO) {
        val account = checkNotNull(store.current()) { "Slack account not bound" }
        api.postMessage(account.botToken, account.dmChannelId, text)
    }

    internal override suspend fun monitorLoop(backoff: ChannelReconnect) {
        while (currentCoroutineContext().isActive) {
            val account = store.current()?.takeIf { it.enabled } ?: return
            try {
                coroutineScope {
                    val wakeInbox = Channel<Unit>(Channel.CONFLATED)
                    val inbox = launch {
                        var replayPending = true
                        for (signal in wakeInbox) {
                            channel.drainIncoming(account, replayPending)
                            replayPending = false
                        }
                    }
                    try {
                        socket.runSession(api.openSocketConnection(account.appToken)) { event ->
                            when (event) {
                                is SlackSocket.Event.Connected -> {
                                    if (!publish(backoff, ChannelConnectionState.Connected)) return@runSession
                                    launchReviewCheck(account)
                                }
                                is SlackSocket.Event.Message -> {
                                    if (store.current() != account) return@runSession
                                    channel.stageIncoming(event.message, account)
                                    val incoming = event.message
                                    if (store.current() == account && incoming.userId == account.ownerUserId &&
                                        incoming.channelId == account.dmChannelId && incoming.channelType == "im"
                                    ) runCatching { missedDm.receivedLive(reviewBinding(account), incoming.ts) }
                                }
                            }
                            wakeInbox.trySend(Unit)
                        }
                    } finally {
                        inbox.cancel()
                    }
                }
                publish(backoff, ChannelConnectionState.Connecting)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SlackAuthException) {
                // token 被撤销、作废或应用被卸载:重试不会好。关掉接收、改成「需要重新绑定」、停掉保活服务
                Log.w(TAG, "Slack token rejected: ${e.errorCode}")
                rejected(backoff)
                return
            } catch (e: Exception) {
                Log.w(TAG, "Slack Socket Mode failed", e)
                val reason = if (e is SlackSocketDisabledException) SOCKET_DISABLED else e.message ?: e::class.simpleName.orEmpty()
                publish(backoff, ChannelConnectionState.Failed(reason))
            }
            delay(backoff.nextDelay())
        }
    }

    companion object {
        private const val TAG = "MikaSlack"
        /** [ChannelConnectionState.Failed] 的说明:应用里 Socket Mode 被关了,设置页提示用户去打开;打开后退避重试会自己连上。 */
        const val SOCKET_DISABLED = "socket_mode_disabled"
    }
}
