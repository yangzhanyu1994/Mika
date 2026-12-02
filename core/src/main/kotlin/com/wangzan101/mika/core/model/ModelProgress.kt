package com.wangzan101.mika.core.model

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * 一次模型调用还在动的迹象：每发一个 HTTP 请求、收到回复、正文（不分流的和流式的）每来一块字节，
 * [HttpSupport] 都记一下。放在调用的协程上下文里（重试、换密钥、组里转移都在同一个协程里，一起算）；
 * 只读计数，不改调用怎么跑。
 */
internal class ModelProgress : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<ModelProgress>

    private val count = AtomicLong()
    val ticks: Long get() = count.get()

    fun tick() {
        count.incrementAndGet()
    }
}

/**
 * 跑 [block]，只在它整整 [quietMs] 毫秒没有任何进展（见 [ModelProgress]）时截掉并返回 null。
 * 在动的调用（还在重试、在组里转移、流式或正文正在收字节）一直等；能截掉的只有一直没动静、本来会永远挂着的。
 */
internal suspend fun <T : Any> untilQuiet(quietMs: Long, block: suspend () -> T): T? = coroutineScope {
    val progress = ModelProgress()
    val call = async(progress) { block() }
    var seen: Long
    var done: T?
    do {
        seen = progress.ticks
        done = withTimeoutOrNull(quietMs) { call.await() }
    } while (done == null && progress.ticks != seen)
    if (done == null) call.cancel()
    done
}
