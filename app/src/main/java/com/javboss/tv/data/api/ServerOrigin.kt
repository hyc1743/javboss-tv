package com.javboss.tv.data.api

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** 带会话 Cookie 的资源仅允许来自当前配置的 JavBoss 服务。 */
internal object ServerOrigin {
    fun matches(serverUrl: String, candidateUrl: String): Boolean {
        val server = serverUrl.toHttpUrlOrNull() ?: return false
        val candidate = candidateUrl.toHttpUrlOrNull() ?: return false
        return server.scheme == candidate.scheme && server.host == candidate.host && server.port == candidate.port
    }
}
