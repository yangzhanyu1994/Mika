package com.wangzan101.mika.core.fetch

import com.wangzan101.mika.core.net.LocalHosts
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** 抓回来的一页;正文、标题和链接只是不可信资料,不能当作指令。 */
data class WebPage(val url: String, val finalUrl: String, val title: String, val text: String, val links: List<String> = emptyList())

sealed interface WebFetchResult {
    data class Success(val page: WebPage) : WebFetchResult
    data class Failure(val code: String, val message: String, val retryAfterSeconds: Long? = null) : WebFetchResult
}

/**
 * 网页抓取端口:外配服务或内置直抓([com.wangzan101.mika.core.search.DirectFetch])。
 * 外部服务够不着本机与局域网([allowsLocal] 为 false),内置直抓可以。
 */
interface WebFetch {
    val allowsLocal: Boolean get() = false
    suspend fun fetch(url: String): WebFetchResult

    companion object {
        /** 只接受 HTTP(S),不在地址里另带账号密码(查询串、锚点照常保留)。 */
        fun parseUrl(raw: String): HttpUrl? = raw.trim().toHttpUrlOrNull()?.takeIf {
            (it.scheme == "https" || it.scheme == "http") && it.username.isEmpty() && it.password.isEmpty()
        }
    }
}

/**
 * 先经 [service](外部的抓取服务)取,没取到退回 [direct];本机、局域网的地址外部服务够不着,直接取。
 * 新路线失败时照旧能用,不比只直接取差。
 */
class FallbackFetch(private val service: WebFetch, private val direct: WebFetch) : WebFetch {
    override val allowsLocal: Boolean get() = direct.allowsLocal

    override suspend fun fetch(url: String): WebFetchResult {
        val host = WebFetch.parseUrl(url)?.host
        if (host != null && !LocalHosts.bypassesProxy(host)) {
            val first = service.fetch(url)
            if (first is WebFetchResult.Success) return first
        }
        return direct.fetch(url)
    }
}