package com.javboss.tv.data.localproxy

import fi.iki.elonen.NanoHTTPD
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.UUID

/**
 * libVLC 不能稳定地向所有媒体请求注入 Cookie，因此通过仅绑定回环地址的代理转发。
 * 随机 capability 路径避免同一局域网内的其他设备滥用此代理；上游地址还必须属于当前服务器。
 *
 * 兼容 JavBoss v2.x：
 * - 转发 HEAD 请求（上游 /videos/:id/stream 已支持 HEAD 探测）
 * - 重写 HLS m3u8 清单中的根相对路径（如 /videos/1/stream.m3u8/0.ts），
 *   补上 capability 路径前缀，避免 libVLC 拉取分片时被代理 403 拒绝。
 */
class AuthProxy(
    private val okHttpClient: OkHttpClient,
    private val absoluteUrl: (String) -> String,
    private val isServerUrl: (String) -> Boolean,
) {
    @Volatile private var server: ProxyServer? = null
    internal val capabilityPath = "/${UUID.randomUUID()}"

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
            val isHead = session.method == Method.HEAD
            val requestBuilder = Request.Builder().url(upstream)
                .header("Accept-Encoding", "identity")
                .header("User-Agent", "JavBossTV/0.4")
                .apply {
                    session.headers["range"]?.let { header("Range", it) }
                    if (isHead) head()
                }
            val response = try {
                okHttpClient.newCall(requestBuilder.build()).execute()
            } catch (e: Exception) {
                return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", e.message ?: "proxy error")
            }
            val status = Response.Status.lookup(response.code) ?: Response.Status.INTERNAL_ERROR
            val contentType = response.header("Content-Type") ?: "application/octet-stream"

            if (isHead) {
                val contentLength = response.header("Content-Length")
                response.close()
                return newFixedLengthResponse(status, contentType, "").apply {
                    contentLength?.let { addHeader("Content-Length", it) }
                    response.header("Content-Range")?.let { addHeader("Content-Range", it) }
                    response.header("Accept-Ranges")?.let { addHeader("Accept-Ranges", it) }
                }
            }

            val body = response.body ?: run {
                response.close()
                return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", "empty upstream body")
            }

            if (isHlsManifest(upstream, contentType)) {
                val rewritten = body.use { rewriteHlsManifest(it.string(), capabilityPath) }
                return newFixedLengthResponse(status, contentType, rewritten)
            }

            val result = if (body.contentLength() >= 0) {
                newFixedLengthResponse(status, contentType, body.byteStream(), body.contentLength())
            } else {
                newChunkedResponse(status, contentType, body.byteStream())
            }
            response.header("Content-Range")?.let { result.addHeader("Content-Range", it) }
            response.header("Accept-Ranges")?.let { result.addHeader("Accept-Ranges", it) }
            return result
        }
    }

    companion object {
        internal fun isHlsManifest(url: String, contentType: String): Boolean {
            val lowerType = contentType.lowercase()
            if (lowerType.contains("mpegurl")) return true
            val path = url.substringBefore('?').lowercase()
            return path.endsWith(".m3u8")
        }

        /**
         * 上游 stream.go 生成的 HLS 清单行形如 `/videos/1/stream.m3u8/0.ts?location_id=2`。
         * 把根相对路径改写成 `$capabilityPath/videos/...`，以便通过本地回环代理访问。
         */
        internal fun rewriteHlsManifest(manifest: String, capabilityPath: String): String {
            val prefix = capabilityPath.trimEnd('/')
            return manifest.lineSequence().joinToString("\n") { line ->
                val trimmed = line.trim()
                when {
                    trimmed.isEmpty() || trimmed.startsWith("#") -> line
                    trimmed.startsWith("/") && !trimmed.startsWith("$prefix/") -> "$prefix$trimmed"
                    else -> line
                }
            }
        }
    }
}
