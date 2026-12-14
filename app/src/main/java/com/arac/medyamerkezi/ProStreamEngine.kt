package com.arac.medyamerkezi

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.zip.GZIPInputStream

@OptIn(UnstableApi::class)
object ProStreamEngine {

    const val DEFAULT_UA = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"
    const val FALLBACK_UA = "Lavf/58.76.100"

    data class StreamItem(
        val name: String,
        val url: String,
        val sourceName: String = "Canlı TV",
        val group: String = "Diğer",
        val logo: String = "",
        val userAgent: String = "",
        val referer: String = ""
    )

    fun createHttpFactory(): DefaultHttpDataSource.Factory {
        return DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent(DEFAULT_UA)
            .setConnectTimeoutMs(6000)
            .setReadTimeoutMs(8000)
    }

    /** 250ms hızlı açılış tamponu + donanım kodek yedeği ile Pro ExoPlayer */
    fun createFastPlayer(context: Context, httpFactory: DefaultHttpDataSource.Factory): ExoPlayer {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(2500, 30000, 250, 1000)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val renderersFactory = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)

        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)

        return ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
            .setRenderersFactory(renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
    }

    /** Chunkless HLS hazırlığı ile ilk parçayı beklemeden anında yayın başlatır */
    fun buildMediaSource(
        context: Context,
        httpFactory: DefaultHttpDataSource.Factory,
        url: String,
        useHls: Boolean
    ): MediaSource {
        val df = DefaultDataSource.Factory(context, httpFactory)
        val item = MediaItem.Builder()
            .setUri(url)
            .setMimeType(if (useHls) MimeTypes.APPLICATION_M3U8 else null)
            .build()
        return if (useHls) {
            HlsMediaSource.Factory(df)
                .setAllowChunklessPreparation(true)
                .createMediaSource(item)
        } else {
            DefaultMediaSourceFactory(df).createMediaSource(item)
        }
    }

    fun applyQuality(player: ExoPlayer, maxHeight: Int, forceLowestForFastStart: Boolean) {
        val maxH = if (maxHeight > 0) maxHeight else Int.MAX_VALUE
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setForceLowestBitrate(forceLowestForFastStart)
            .setMaxVideoSize(Int.MAX_VALUE, maxH)
            .build()
    }

    fun looksHls(url: String): Boolean {
        val u = url.lowercase(Locale.ROOT)
        return u.contains(".m3u8") || u.contains("m3u8?") || u.contains("/hls/")
    }

    fun isDirectStream(url: String): Boolean {
        val u = url.lowercase(Locale.ROOT)
        val path = u.substringBefore("?")
        if (u.startsWith("rtmp") || u.startsWith("rtsp://") || u.startsWith("udp://")) return true
        val exts = arrayOf(".mpd", ".ism", ".ts", ".mp4", ".mkv", ".webm", ".avi", ".mov", ".flv", ".mp3", ".aac")
        return exts.any { path.endsWith(it) } || path.contains(".ism/manifest")
    }

    fun isHlsManifestText(text: String): Boolean {
        return text.contains("#EXT-X-TARGETDURATION") ||
            text.contains("#EXT-X-STREAM-INF") ||
            text.contains("#EXT-X-MEDIA-SEQUENCE")
    }

    // ---- Disk Önbelleği (İkinci açılışta 0 saniyede liste yüklenir) ----

    fun cacheFile(context: Context, url: String): File {
        val hash = url.hashCode().toUInt().toString(16)
        return File(context.cacheDir, "m3u_cache_$hash.m3u")
    }

    fun readCache(file: File): String? {
        if (!file.exists()) return null
        return try {
            file.readText(Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun writeCache(file: File, text: String) {
        try {
            file.writeText(text, Charsets.UTF_8)
        } catch (_: Exception) {}
    }

    // ---- Gzip & Yönlendirme Destekli M3U İndirme ----

    fun downloadText(urlStr: String): String {
        var address = urlStr
        var conn: HttpURLConnection? = null
        for (i in 0 until 5) {
            conn = URL(address).openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 14000
            conn.setRequestProperty("User-Agent", DEFAULT_UA)
            conn.setRequestProperty("Accept-Encoding", "gzip")
            val code = conn.responseCode
            val loc = conn.getHeaderField("Location")
            if (code in 300..399 && !loc.isNullOrEmpty()) {
                address = URL(URL(address), loc).toString()
                conn.disconnect()
            } else {
                break
            }
        }
        val activeConn = conn ?: throw IllegalStateException("Bağlantı kurulamadı")
        var stream = activeConn.inputStream
        if ("gzip".equals(activeConn.contentEncoding, ignoreCase = true)) {
            stream = GZIPInputStream(stream)
        }
        return BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
    }

    // ---- Logo, Kategori, User-Agent ve Referer Destekli M3U Ayrıştırıcı ----

    fun parseM3u(text: String, sourceName: String): List<StreamItem> {
        val out = mutableListOf<StreamItem>()
        BufferedReader(StringReader(text)).use { reader ->
            var line: String?
            var name: String? = null
            var group = "Diğer"
            var logo = ""
            var ua = ""
            var ref = ""

            while (reader.readLine().also { line = it } != null) {
                val trimmed = line!!.trim()
                if (trimmed.isEmpty()) continue

                when {
                    trimmed.startsWith("#EXTINF") -> {
                        val comma = trimmed.lastIndexOf(',')
                        name = if (comma >= 0 && comma + 1 < trimmed.length) {
                            trimmed.substring(comma + 1).trim()
                        } else {
                            "Kanal ${out.size + 1}"
                        }
                        group = extractAttr(trimmed, "group-title").ifEmpty { "Diğer" }
                        logo = extractAttr(trimmed, "tvg-logo")
                        ua = ""
                        ref = ""
                    }
                    trimmed.startsWith("#EXTGRP:") -> {
                        val g = trimmed.substring(8).trim()
                        if (g.isNotEmpty()) group = g
                    }
                    trimmed.startsWith("#EXTVLCOPT:http-user-agent=") -> {
                        ua = trimmed.substringAfter("=").trim()
                    }
                    trimmed.startsWith("#EXTVLCOPT:http-referrer=") -> {
                        ref = trimmed.substringAfter("=").trim()
                    }
                    !trimmed.startsWith("#") && trimmed.contains("://") -> {
                        val parts = trimmed.split("|", limit = 2)
                        val cleanUrl = parts[0].trim()
                        var itemUa = ua
                        var itemRef = ref
                        if (parts.size > 1) {
                            for (kvStr in parts[1].split("&")) {
                                val kv = kvStr.split("=", limit = 2)
                                if (kv.size == 2) {
                                    if (kv[0].equals("User-Agent", ignoreCase = true)) itemUa = kv[1]
                                    if (kv[0].equals("Referer", ignoreCase = true)) itemRef = kv[1]
                                }
                            }
                        }
                        val finalName = name?.ifEmpty { null } ?: guessTail(cleanUrl)
                        out.add(
                            StreamItem(
                                name = finalName,
                                url = cleanUrl,
                                sourceName = sourceName,
                                group = group,
                                logo = logo,
                                userAgent = itemUa,
                                referer = itemRef
                            )
                        )
                        name = null
                        ua = ""
                        ref = ""
                    }
                }
            }
        }
        return out
    }

    private fun extractAttr(line: String, attr: String): String {
        val key = "$attr=\""
        val start = line.indexOf(key)
        if (start < 0) return ""
        val end = line.indexOf('"', start + key.length)
        return if (end > start + key.length) line.substring(start + key.length, end).trim() else ""
    }

    private fun guessTail(url: String): String {
        val s = url.substringBefore("?").trimEnd('/')
        val tail = s.substringAfterLast('/')
        return tail.ifEmpty { "Yayın" }
    }
}
