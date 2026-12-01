package com.javboss.tv.ui.player

import android.os.SystemClock
import com.javboss.tv.data.WatchReportResult
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 观看时长上报器，对齐 JavBoss 上游 `web/src/features/playback/watchTime.js`
 * 与 `internal/playback/sessions.go` 语义：
 * - 按真实播放经过的墙钟时间累计（绝不使用播放进度差值）
 * - 首次创建会话并设置 baseline，周期性/暂停/退出时上报累计值
 * - 收到 410 Gone 时丢弃旧会话并重建新 baseline，避免重复计入
 * - 收到 404（旧版服务端）时静默停用，不影响播放
 */
class WatchTimeTracker(
    private val createSession: suspend () -> Pair<String?, Boolean>,
    private val reportSession: suspend (sessionId: String, watchedMs: Long) -> WatchReportResult,
    private val nowMs: () -> Long = { SystemClock.elapsedRealtime() },
) {
    private val stateLock = Any()
    private val flushMutex = Mutex()

    private var active = false
    private var lastTickMs = nowMs()
    private var totalWatchedMs = 0L

    private var sessionId: String? = null
    private var baselineMs = 0L
    private var acknowledgedMs = 0L
    private var unsupported = false

    fun onPlayingChanged(isPlaying: Boolean) {
        synchronized(stateLock) {
            advanceLocked()
            active = isPlaying
        }
    }

    fun currentTotalMs(): Long = synchronized(stateLock) {
        advanceLocked()
        totalWatchedMs
    }

    private fun advanceLocked() {
        val now = nowMs()
        if (active && now > lastTickMs) {
            totalWatchedMs += (now - lastTickMs)
        }
        lastTickMs = now
    }

    suspend fun flush() {
        flushMutex.withLock {
            if (unsupported) return
            val snapshotTotal = currentTotalMs()

            if (sessionId == null) {
                val baseline = snapshotTotal
                val (createdId, isUnsupported) = createSession()
                if (isUnsupported) {
                    unsupported = true
                    return
                }
                if (createdId.isNullOrBlank()) return
                sessionId = createdId
                baselineMs = baseline
                acknowledgedMs = 0L
            }

            val currentSessionId = sessionId ?: return
            val latestTotal = currentTotalMs()
            val checkpoint = (latestTotal - baselineMs).coerceAtLeast(0L)
            if (checkpoint <= acknowledgedMs) return

            when (reportSession(currentSessionId, checkpoint)) {
                WatchReportResult.ACCEPTED -> {
                    acknowledgedMs = maxOf(acknowledgedMs, checkpoint)
                }
                WatchReportResult.EXPIRED -> {
                    // 会话已过期，清空会话等待下次重建（不把旧时间重放到新会话）
                    sessionId = null
                    acknowledgedMs = 0L
                }
                WatchReportResult.UNSUPPORTED -> {
                    unsupported = true
                }
                WatchReportResult.FAILED -> {
                    // 保留 checkpoint，等待下次周期或退出时重试
                }
            }
        }
    }
}
