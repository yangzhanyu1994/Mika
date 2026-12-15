package com.wangzan101.mika.wechat

import android.content.Context
import android.util.Log
import com.wangzan101.mika.BuildConfig
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.channel.AndroidChannelHost
import com.wangzan101.mika.channel.BaseChannelRuntime
import com.wangzan101.mika.channel.ChannelConnectionState
import com.wangzan101.mika.channel.ChannelReconnect
import com.wangzan101.mika.core.net.NetProxy
import com.wangzan101.mika.core.run.ChannelPeer
import com.wangzan101.mika.core.run.Delivery
import com.wangzan101.mika.core.wechat.WechatAccount
import com.wangzan101.mika.core.wechat.WechatApi
import com.wangzan101.mika.core.wechat.WechatHttpException
import com.wangzan101.mika.core.wechat.WechatQrStart
import com.wangzan101.mika.i18n.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** 单账号、私聊文字和图片的微信运行时。监听存活由独立前台服务负责，任务仍只进 TaskService。 */
class WechatRuntime(
    private val context: Context,
    val store: WechatStore,
    client: OkHttpClient? = null,
) : BaseChannelRuntime(AndroidChannelHost(context), store.account() != null) {
    private val http = client ?: NetProxy.shared.client(OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).writeTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS))
    private val api = WechatApi(http, BuildConfig.VERSION_NAME)
    private val app get() = context.applicationContext as MikaApp

    override val channel = WechatChannel(store, api,
        activeAsk = { threadId -> app.taskState.run(threadId)?.activeAsk },
        imageFiles = androidWechatImages(context, api),
        imageFailureText = { tr(R.string.wechat_image_receive_failed) },
        reportImageFailure = ::reportImageFailure)

    private suspend fun reportImageFailure(peer: ChannelPeer, notice: Delivery.Notice) {
        app.outbox.deliver(channel, peer, notice)
    }

    val allowUnlock: StateFlow<Boolean> = store.allowUnlock

    override val service = WechatService::class.java
    override val remoteUnlock = true
    override fun canUnlock(peer: ChannelPeer) = store.canUnlock(peer)
    fun acknowledge(messageId: String) = store.acknowledge(messageId)

    override fun boundPeer() = store.account()?.let {
        ChannelPeer(WechatChannel.ID, it.ownerId, "")
    }
    override fun receiving() = store.enabled()
    override fun writeEnabled(enabled: Boolean) {
        if (enabled) check(store.account() != null) { "Bind WeChat before enabling it" }
        store.setEnabled(enabled)
    }
    override fun clearBinding() {
        store.clear()
    }

    fun setUnlockAllowed(allowed: Boolean) = store.setUnlockAllowed(allowed)

    suspend fun startLogin(): WechatQrStart = withContext(Dispatchers.IO) { api.startLogin() }

    /** 调用方取消时只停止本次扫码等待，不影响已绑定账号的监听。 */
    suspend fun awaitLogin(qrcode: String): WechatAccount? {
        require(qrcode.isNotBlank()) { "Missing QR code key" }
        val attempt = beginPairing()
        while (currentCoroutineContext().isActive) {
            val status = withContext(Dispatchers.IO) { api.pollLogin(qrcode) }
            status.account()?.let { account ->
                finishPairing(attempt) {
                    store.saveAccount(account)
                    store.setEnabled(true)
                }
                return account
            }
            if (status.status == "expired") return null
            if (status.status == "confirmed") throw IllegalStateException("Incomplete confirmed login response")
            if (status.status != "wait") delay(1_000)
        }
        return null
    }

    internal override suspend fun monitorLoop(backoff: ChannelReconnect) {
        while (currentCoroutineContext().isActive && store.enabled()) {
            try {
                if (channel.pollOnce() != null) publish(backoff, ChannelConnectionState.Connected)
            } catch (e: CancellationException) {
                throw e
            } catch (e: WechatHttpException) {
                if (e.httpCode == 401 || e.httpCode == 403) {
                    rejected(backoff)
                    return
                }
                publish(backoff, ChannelConnectionState.Failed(e.message.orEmpty()))
                delay(backoff.nextDelay())
            } catch (e: Exception) {
                Log.w(TAG, "WeChat polling failed", e)
                publish(backoff, ChannelConnectionState.Failed(e.message ?: e::class.simpleName.orEmpty()))
                delay(backoff.nextDelay())
            }
        }
    }

    companion object { private const val TAG = "MikaWechat" }
}
