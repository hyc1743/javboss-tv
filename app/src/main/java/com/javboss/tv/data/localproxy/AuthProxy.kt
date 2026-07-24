package com.javboss.tv.data.localproxy

import fi.iki.elonen.NanoHTTPD
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.UUID

/**
 * libVLC 不能稳定地向所有媒体请求注入 Cookie，因此通过仅绑定回环地址的代理转发。
 * 随机 capability 路径避免同一局域网内的其他设备滥用此代理；上游地址还必须属于当前服务器。
 */
class AuthProxy(
    private val okHttpClient: OkHttpClient,
    private val absoluteUrl: (String) -> String,
    private val isServerUrl: (String) -> Boolean,
) {
    @Volatile private var server: ProxyServer? = null
    private val capabilityPath = "/${UUID.randomUUID()}"

    val baseUrl: String
        get() {
            start()
            return "http://127.0.0.1:${server!!.listeningPort}$capabilityPath"
        }

    @Synchronized
    private fun start() {
        if (server == null) server = ProxyServer().apply { start(NanoHTTPD.SOCKET_READ_TIMEOUT, true) }
    }

    fun proxyUrl(upstreamUrl: String): String {
        require(isServerUrl(upstreamUrl)) { "代理只允许访问当前服务器" }
        return "$baseUrl/?url=" + URLEncoder.encode(upstreamUrl, "UTF-8")
    }

    private inner class ProxyServer : NanoHTTPD("127.0.0.1", 0) {
        override fun serve(session: IHTTPSession): Response {
            if (session.uri != capabilityPath && !session.uri.startsWith("$capabilityPath/")) {
                return newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain", "proxy token required")
            }
            val upstream = try {
                session.parameters["url"]?.firstOrNull() ?: run {
                    val path = session.uri.removePrefix(capabilityPath)
                    absoluteUrl(path + (session.queryParameterString?.let { "?$it" } ?: ""))
                }
            } catch (_: IllegalArgumentException) {
                return newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain", "invalid upstream")
            }
            if (!isServerUrl(upstream)) {
                return newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain", "upstream is not allowed")
            }
            val request = Request.Builder().url(upstream)
                .header("Accept-Encoding", "identity")
                .header("User-Agent", "JavBossTV/0.2")
                .apply { session.headers["range"]?.let { header("Range", it) } }
                .build()
            val response = try { okHttpClient.newCall(request).execute() } catch (e: Exception) {
                return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", e.message ?: "proxy error")
            }
            val body = response.body ?: return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", "empty upstream body")
            val result = if (body.contentLength() >= 0) {
                newFixedLengthResponse(Response.Status.lookup(response.code) ?: Response.Status.INTERNAL_ERROR,
                    response.header("Content-Type") ?: "application/octet-stream", body.byteStream(), body.contentLength())
            } else {
                newChunkedResponse(Response.Status.lookup(response.code) ?: Response.Status.INTERNAL_ERROR,
                    response.header("Content-Type") ?: "application/octet-stream", body.byteStream())
            }
            response.header("Content-Range")?.let { result.addHeader("Content-Range", it) }
            response.header("Accept-Ranges")?.let { result.addHeader("Accept-Ranges", it) }
            return result
        }
    }
}
