package com.javboss.tv

import com.javboss.tv.data.HlsResolution
import com.javboss.tv.data.PlaybackSourceItem
import com.javboss.tv.data.ResolvedSubtitle
import com.javboss.tv.data.VideoRepository
import com.javboss.tv.data.WatchReportResult
import com.javboss.tv.data.api.ApiException
import com.javboss.tv.data.api.dto.ApiErrorResponse
import com.javboss.tv.data.api.dto.IdolDto
import com.javboss.tv.data.api.dto.JavDto
import com.javboss.tv.data.api.dto.JavFilterOptionsResponse
import com.javboss.tv.data.api.dto.JavSampleImageDto
import com.javboss.tv.data.api.dto.ServerConfig
import com.javboss.tv.data.api.dto.StreamsResponse
import com.javboss.tv.data.api.dto.SubtitleResolveRequest
import com.javboss.tv.data.api.dto.SubtitleSettingsPatchRequest
import com.javboss.tv.data.api.dto.UpdateJavItemRequest
import com.javboss.tv.data.api.dto.VideoDirectoryListResponse
import com.javboss.tv.data.api.dto.VideoDto
import com.javboss.tv.data.localproxy.AuthProxy
import com.javboss.tv.ui.components.FormatUtils
import com.javboss.tv.ui.player.WatchTimeTracker
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpstreamAdaptationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    @Test
    fun javDtoDecodesUpstreamV2FieldsAndTriStateCensorship() {
        val raw = """
            {
              "id": 42,
              "code": "SSIS-001",
              "title": "Original Title",
              "zh_title": "中文译名",
              "is_uncensored": null,
              "favorite_rating": 4.5,
              "watched_ms": 5400000,
              "cover_crop_position": 0.75,
              "series_id": 7,
              "series": {"id": 7, "name": "Original Series", "zh_name": "中文系列"},
              "sample_images": [{"thumbnail_url": "https://img/t1.jpg", "detail_url": "https://img/d1.jpg"}],
              "tags": [{"id": 10, "name": "單體作品", "simplified_name": "单体作品", "category_id": 2, "provider": 1}]
            }
        """.trimIndent()

        val dto = json.decodeFromString<JavDto>(raw)
        assertEquals(42L, dto.id)
        assertNull(dto.isUncensored)
        assertEquals("中文译名", dto.displayTitle(preferZh = true))
        assertEquals("Original Title", dto.displayTitle(preferZh = false))
        assertEquals(4.5, dto.favoriteRating, 0.001)
        assertEquals(5400000L, dto.watchedMs)
        assertEquals(0.75, dto.coverCropPosition, 0.001)
        assertEquals("中文系列", dto.series?.displayName(preferZh = true))
        assertEquals("Original Series", dto.series?.displayName(preferZh = false))
        assertEquals("单体作品", dto.tags.first().displayName(preferSimplified = true))
        assertEquals("單體作品", dto.tags.first().displayName(preferSimplified = false))
        assertEquals(1, dto.validSampleImages.size)
        assertFalse(dto.sampleImagesNotFound)
    }

    @Test
    fun javDtoRecognizesNotFoundSampleImagesSentinel() {
        val dto = JavDto(
            sampleImages = listOf(
                JavSampleImageDto(
                    thumbnailUrl = JavSampleImageDto.NOT_FOUND_SENTINEL,
                    detailUrl = JavSampleImageDto.NOT_FOUND_SENTINEL,
                )
            )
        )
        assertTrue(dto.sampleImagesNotFound)
        assertTrue(dto.validSampleImages.isEmpty())
    }

    @Test
    fun videoAndStreamsAndDirectoryDtosDecodeUpstreamV2Shapes() {
        val videoRaw = """
            {
              "id": 9,
              "location_id": 101,
              "directory_id": 3,
              "path": "sub/test.mp4",
              "filename": "test.mp4",
              "watched_ms": 120000,
              "subtitle_settings": {"offset_ms": -500, "track": "download:zh-CN"}
            }
        """.trimIndent()
        val video = json.decodeFromString<VideoDto>(videoRaw)
        assertEquals("loc_101", video.uniqueKey)
        assertEquals(101L, video.locationId)
        assertEquals(-500L, video.subtitleSettings.offsetMs)
        assertEquals("download:zh-CN", video.subtitleSettings.track)

        val streamsRaw = """
            {
              "video_id": 9,
              "location_id": 101,
              "preferred_kind": "direct",
              "video_codec": "hevc",
              "audio_codec": "aac",
              "sources": [{"kind": "direct", "src": "/videos/9/stream?container=mp4", "mime_type": "video/mp4", "label": "Direct"}]
            }
        """.trimIndent()
        val streams = json.decodeFromString<StreamsResponse>(streamsRaw)
        assertEquals(101L, streams.locationId)
        assertEquals("hevc", streams.videoCodec)
        assertEquals("aac", streams.audioCodec)

        val dirsRaw = """
            {
              "directory_paths": {"3": "D:\\Videos"},
              "items": [{"directory_id": 3, "path": "sub", "video_count": 5, "videos": ["a.mp4"]}]
            }
        """.trimIndent()
        val dirs = json.decodeFromString<VideoDirectoryListResponse>(dirsRaw)
        assertEquals("D:\\Videos", dirs.directoryPaths["3"])
        assertEquals(1, dirs.items.size)
        assertEquals(5, dirs.items.first().videoCount)

        val filterOptsRaw = """
            {
              "total": 12,
              "solo_count": 8,
              "prefixes": [{"prefix": "SSIS", "studio_id": null, "work_count": 3}],
              "tags": [{"id": 1, "name": "單體", "simplified_name": "单体", "count": 8}]
            }
        """.trimIndent()
        val opts = json.decodeFromString<JavFilterOptionsResponse>(filterOptsRaw)
        assertEquals(12, opts.total)
        assertNull(opts.prefixes.first().studioId)
        assertEquals("单体", opts.tags.first().displayName(true))
    }

    @Test
    fun requestSerializationIncludesExplicitZeroAndRequiredFields() {
        val ratingClear = json.encodeToString(UpdateJavItemRequest(favoriteRating = 0.0))
        assertTrue(ratingClear.contains("\"favorite_rating\":0.0"))

        val subtitleOff = json.encodeToString(SubtitleSettingsPatchRequest(track = "off"))
        assertTrue(subtitleOff.contains("\"track\":\"off\""))
        assertFalse(subtitleOff.contains("offset_ms"))

        val subtitleOffsetZero = json.encodeToString(SubtitleSettingsPatchRequest(offsetMs = 0L))
        assertTrue(subtitleOffsetZero.contains("\"offset_ms\":0"))

        val resolveReq = json.encodeToString(
            SubtitleResolveRequest(
                locationId = 0L,
                format = "vtt",
                manual = true,
                downloadOnly = false,
                cacheOnly = false,
            )
        )
        assertTrue(resolveReq.contains("\"format\":\"vtt\""))
        assertTrue(resolveReq.contains("\"manual\":true"))
    }

    @Test
    fun authProxyRewritesRootRelativeHlsSegments() {
        val manifest = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXTINF:2.000000,
            /videos/9/stream.m3u8/0.ts?location_id=101
            #EXTINF:2.000000,
            /videos/9/stream.m3u8/1.ts?location_id=101
            #EXT-X-ENDLIST
        """.trimIndent()

        val rewritten = AuthProxy.rewriteHlsManifest(manifest, "/secret-cap")
        assertTrue(rewritten.contains("/secret-cap/videos/9/stream.m3u8/0.ts?location_id=101"))
        assertTrue(rewritten.contains("/secret-cap/videos/9/stream.m3u8/1.ts?location_id=101"))
        assertTrue(AuthProxy.isHlsManifest("http://host/videos/9/stream.m3u8?location_id=1", "application/octet-stream"))
        assertTrue(AuthProxy.isHlsManifest("http://host/x", "application/vnd.apple.mpegurl"))
    }

    @Test
    fun watchTimeTrackerTracksWallClockAndRecoversFromExpiredSession() = runTest {
        var now = 1000L
        var createdCount = 0
        val reported = mutableListOf<Pair<String, Long>>()
        var expireNext = false

        val tracker = WatchTimeTracker(
            createSession = {
                createdCount += 1
                "sess-$createdCount" to false
            },
            reportSession = { sid, ms ->
                reported.add(sid to ms)
                if (expireNext) {
                    expireNext = false
                    WatchReportResult.EXPIRED
                } else {
                    WatchReportResult.ACCEPTED
                }
            },
            nowMs = { now },
        )

        tracker.onPlayingChanged(true)
        now += 5000L
        // 首次 flush 建立会话，baseline=5000ms，尚未超过 baseline 不上报
        tracker.flush()
        assertEquals(1, createdCount)
        assertTrue(reported.isEmpty())

        now += 10_000L
        tracker.flush()
        assertEquals(listOf("sess-1" to 10_000L), reported)

        // 暂停期间经过的时间不得计入观看时长
        tracker.onPlayingChanged(false)
        now += 60_000L
        tracker.flush()
        assertEquals(1, reported.size)

        // 恢复播放并模拟服务端返回 410 Gone，应重建会话且不重放旧时长
        tracker.onPlayingChanged(true)
        expireNext = true
        now += 8_000L
        tracker.flush()
        assertEquals(listOf("sess-1" to 10_000L, "sess-1" to 18_000L), reported)

        // 下一次 flush 建立新会话，基线从当前累计开始
        tracker.flush()
        assertEquals(2, createdCount)
        now += 4_000L
        tracker.flush()
        assertEquals("sess-2" to 4_000L, reported.last())
    }

    @Test
    fun formatUtilsAndServerConfigWorkAsExpected() {
        assertEquals(1.0f, FormatUtils.javCoverHorizontalBias(1.0), 0.001f)
        assertEquals(0.0f, FormatUtils.javCoverHorizontalBias(0.5), 0.001f)
        assertEquals(-1.0f, FormatUtils.javCoverHorizontalBias(0.0), 0.001f)
        assertEquals(1.0f, FormatUtils.idolCoverHorizontalBias(0.53), 0.001f)
        assertEquals(-1.0f, FormatUtils.idolCoverHorizontalBias(0.0), 0.001f)

        assertEquals("<1 分钟", FormatUtils.formatWatchTime(30_000L))
        assertEquals("45分钟", FormatUtils.formatWatchTime(45 * 60_000L))
        assertEquals("1小时30分", FormatUtils.formatWatchTime(90 * 60_000L))
        assertEquals("4.5", FormatUtils.formatRating(4.5))
        assertEquals("4", FormatUtils.formatRating(4.0))
        assertEquals("E", FormatUtils.formatCup(5))

        val cfg = ServerConfig.fromMap(
            mapOf(
                "app_version" to "v2.1.6",
                "jav_title_translation_enabled" to "false",
                "jav_tag_show_simplified" to "true",
                "subtitle_auto_download" to "true",
            )
        )
        assertEquals("v2.1.6", cfg.appVersion)
        assertFalse(cfg.titleTranslationEnabled)
        assertTrue(cfg.tagShowSimplified)
        assertTrue(cfg.subtitleAutoDownload)

        val idol = IdolDto(name = "Fallback", japaneseName = "桃乃木かな", chineseName = "桃乃木香奈")
        assertEquals("桃乃木香奈", idol.displayName(preferChinese = true))
        assertEquals("桃乃木かな", idol.displayName(preferChinese = false))
    }

    @Test
    fun playbackSourceAppliesHlsResolutionOnlyToHlsStreams() {
        val hlsWithQuery = PlaybackSourceItem("hls", "HLS 转码", "http://host/videos/9/stream.m3u8?location_id=2")
        val hlsNoQuery = PlaybackSourceItem("hls", "HLS 转码", "http://host/videos/9/stream.m3u8")
        val direct = PlaybackSourceItem("direct", "直连原画", "http://host/videos/9/stream?container=mp4")

        assertEquals(
            "http://host/videos/9/stream.m3u8?location_id=2&resolution=FULL_HD",
            hlsWithQuery.urlWithResolution(HlsResolution.FULL_HD),
        )
        assertEquals(
            "http://host/videos/9/stream.m3u8?resolution=STANDARD_HD",
            hlsNoQuery.urlWithResolution(HlsResolution.STANDARD_HD),
        )
        assertEquals(
            "http://host/videos/9/stream.m3u8?location_id=2",
            hlsWithQuery.urlWithResolution(HlsResolution.ORIGINAL),
        )
        assertEquals(
            "http://host/videos/9/stream?container=mp4",
            direct.urlWithResolution(HlsResolution.FULL_HD),
        )
    }

    @Test
    fun subtitleResolveParsingHandlesVttSrtHeaders404AndErrors() {
        val parseError: (String?) -> String = { body ->
            body?.let { runCatching { json.decodeFromString<ApiErrorResponse>(it).displayMessage }.getOrNull() }
                ?: "请求失败"
        }

        // 1. 200 VTT + Go PathEscape '+' 保留
        val vttBytes = "\uFEFFWEBVTT\n\n1\n00:00:01.000 --> 00:00:02.000\n你好\n\n".toByteArray()
        val okVtt = VideoRepository.parseSubtitleResolveResponse(
            statusCode = 200,
            headers = mapOf(
                "content-type" to "text/vtt; charset=utf-8",
                "x-subtitle-status" to "ready",
                "x-subtitle-key" to "download:zh-CN",
                "x-subtitle-language" to "zh-CN",
                "x-subtitle-source" to "download",
                "x-subtitle-filename" to "ABC-123+zh%20CN.srt",
                "x-subtitle-offset-ms" to "-500",
                "x-subtitle-downloaded" to "true",
            ),
            bodyBytes = vttBytes,
            errorBody = null,
            format = "vtt",
            parseError = parseError,
        )
        assertEquals(ResolvedSubtitle.STATUS_READY, okVtt.status)
        assertEquals("ABC-123+zh CN.srt", okVtt.filename)
        assertEquals(-500L, okVtt.offsetMs)
        assertTrue(okVtt.downloaded)
        assertTrue(okVtt.content?.isNotEmpty() == true)

        // 2. 200 HTML（反代拦截/旧版前端兜底）应拒绝而非写入坏字幕
        val badHtml = VideoRepository.parseSubtitleResolveResponse(
            statusCode = 200,
            headers = mapOf("content-type" to "text/html; charset=utf-8"),
            bodyBytes = "<!doctype html><html></html>".toByteArray(),
            errorBody = null,
            format = "vtt",
            parseError = parseError,
        )
        assertEquals(ResolvedSubtitle.STATUS_INVALID_RESPONSE, badHtml.status)
        assertNull(badHtml.content)

        // 3. 204 状态透传
        val noContent = VideoRepository.parseSubtitleResolveResponse(
            statusCode = 204,
            headers = mapOf(
                "x-subtitle-status" to "not_found",
                "x-subtitle-offset-ms" to "1500",
                "x-subtitle-track" to "off",
            ),
            bodyBytes = null,
            errorBody = null,
            format = "vtt",
            parseError = parseError,
        )
        assertEquals(ResolvedSubtitle.STATUS_NOT_FOUND, noContent.status)
        assertEquals(1500L, noContent.offsetMs)
        assertEquals("off", noContent.savedTrack)

        // 4. 404 区分旧版服务端（接口不存在）与位置失效（视频位置不存在）
        val legacyServer = VideoRepository.parseSubtitleResolveResponse(
            statusCode = 404,
            headers = emptyMap(),
            bodyBytes = null,
            errorBody = """{"error_zh":"接口不存在","error_en":"API endpoint was not found"}""",
            format = "vtt",
            parseError = parseError,
        )
        assertEquals(ResolvedSubtitle.STATUS_UNSUPPORTED, legacyServer.status)
        assertTrue(legacyServer.errorMessage.contains("v2.1.6"))

        val missingLocation = VideoRepository.parseSubtitleResolveResponse(
            statusCode = 404,
            headers = emptyMap(),
            bodyBytes = null,
            errorBody = """{"error_zh":"视频位置不存在","error_en":"Video location not found"}""",
            format = "vtt",
            parseError = parseError,
        )
        assertEquals(ResolvedSubtitle.STATUS_LOCATION_NOT_FOUND, missingLocation.status)

        // 5. 502 抛出带状态码的 ApiException
        var caught: ApiException? = null
        try {
            VideoRepository.parseSubtitleResolveResponse(
                statusCode = 502,
                headers = emptyMap(),
                bodyBytes = null,
                errorBody = """{"error_zh":"获取字幕失败，可稍后重试","error_en":"Could not fetch subtitles"}""",
                format = "vtt",
                parseError = parseError,
            )
        } catch (e: ApiException) {
            caught = e
        }
        assertEquals(502, caught?.statusCode)
        assertEquals("获取字幕失败，可稍后重试", caught?.message)
    }
}
