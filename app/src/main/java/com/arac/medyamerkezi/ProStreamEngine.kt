package com.arac.medyamerkezi

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.rtmp.RtmpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.exoplayer.smoothstreaming.SsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

@OptIn(UnstableApi::class)
object ProStreamEngine {

    const val DEFAULT_UA =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    const val FALLBACK_UA = "Lavf/58.76.100"

    data class StreamItem(
        val name: String,
        val url: String,
        val sourceName: String,
        val group: String = "Genel",
        val logo: String = "",
        val userAgent: String = "",
        val referer: String = "",
        val titleMissing: Boolean = false
    )

    fun createHttpFactory(): DefaultHttpDataSource.Factory =
        DefaultHttpDataSource.Factory()
            .setUserAgent(DEFAULT_UA)
            .setConnectTimeoutMs(8000)
            .setReadTimeoutMs(12000)
            .setAllowCrossProtocolRedirects(true)

    /** 250ms hızlı açılış + araç hareket halindeyken donmayı önleyen 6–20sn sürüş tamponu + Android Auto AudioFocus */
    fun createFastPlayer(context: Context, httpFactory: DefaultHttpDataSource.Factory): ExoPlayer {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                6000,   // minBufferMs: hücresel şebeke dalgalanmasına karşı güvenli tampon
                20000,  // maxBufferMs
                250,    // bufferForPlaybackMs: anında ilk kare (250ms)
                1000    // bufferForPlaybackAfterRebufferMs
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val trackSelector = DefaultTrackSelector(context)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        return ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .setAudioAttributes(audioAttributes, true)
            .build()
    }

    fun applyQuality(player: ExoPlayer, maxHeight: Int, forceLowestForFastStart: Boolean) {
        val builder = player.trackSelectionParameters.buildUpon()
        builder.setForceLowestBitrate(forceLowestForFastStart)
        if (maxHeight > 0) {
            builder.setMaxVideoSize(Int.MAX_VALUE, maxHeight)
        } else {
            builder.clearVideoSizeConstraints()
        }
        player.trackSelectionParameters = builder.build()
    }

    fun looksHls(url: String): Boolean {
        val l = url.lowercase(Locale.ROOT)
        return l.contains(".m3u8") || l.contains("/hls/") || l.contains("format=m3u8") || l.contains("type=m3u8")
    }

    fun isDirectStream(url: String): Boolean {
        val l = url.lowercase(Locale.ROOT)
        return l.startsWith("rtmp://") || l.startsWith("rtsp://") ||
            l.contains(".m3u8") || l.contains(".mpd") || l.contains(".mp4") ||
            l.contains(".mkv") || l.contains(".ts") || l.contains(".mp3") || l.contains(".aac")
    }

    fun isHlsManifestText(text: String): Boolean {
        val head = text.take(1200)
        return head.contains("#EXT-X-STREAM-INF") || head.contains("#EXT-X-TARGETDURATION")
    }

    fun buildMediaSource(
        context: Context,
        httpFactory: DefaultHttpDataSource.Factory,
        url: String,
        forceHls: Boolean
    ): MediaSource {
        val cleanUrl = url.substringBefore("|").trim()
        val mediaItem = MediaItem.fromUri(Uri.parse(cleanUrl))
        val l = cleanUrl.lowercase(Locale.ROOT)

        return when {
            l.startsWith("rtmp://") ->
                ProgressiveMediaSource.Factory(RtmpDataSource.Factory()).createMediaSource(mediaItem)
            l.startsWith("rtsp://") ->
                RtspMediaSource.Factory().createMediaSource(mediaItem)
            forceHls || looksHls(cleanUrl) ->
                HlsMediaSource.Factory(httpFactory)
                    .setAllowChunklessPreparation(true)
                    .createMediaSource(mediaItem)
            l.contains(".mpd") ->
                DashMediaSource.Factory(httpFactory).createMediaSource(mediaItem)
            l.contains(".ism") ->
                SsMediaSource.Factory(httpFactory).createMediaSource(mediaItem)
            else ->
                DefaultMediaSourceFactory(httpFactory).createMediaSource(mediaItem)
        }
    }

    fun cacheFile(context: Context, url: String): File {
        val dir = File(context.cacheDir, "m3u_cache").apply { mkdirs() }
        return File(dir, "pl_${url.hashCode().toUInt()}.m3u")
    }

    fun readCache(file: File): String? = try {
        if (file.exists() && file.length() > 10L) file.readText() else null
    } catch (_: Exception) {
        null
    }

    fun writeCache(file: File, text: String) {
        try {
            if (text.length > 10) file.writeText(text)
        } catch (_: Exception) {}
    }

    fun downloadText(urlStr: String): String {
        var current = urlStr.trim()
        var conn: HttpURLConnection? = null
        for (i in 0 until 5) {
            conn = (URL(current).openConnection() as HttpURLConnection).apply {
                connectTimeout = 9000
                readTimeout = 15000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", DEFAULT_UA)
                setRequestProperty("Accept", "*/*")
            }
            val code = conn.responseCode
            val loc = conn.getHeaderField("Location")
            if (code in 300..399 && !loc.isNullOrEmpty()) {
                current = URL(URL(current), loc).toString()
                conn.disconnect()
            } else {
                break
            }
        }
        val active = conn ?: throw IllegalStateException("Bağlantı kurulamadı")
        return BufferedReader(InputStreamReader(active.inputStream, Charsets.UTF_8)).use { it.readText() }
    }

    private fun extractAttr(line: String, attr: String): String {
        val regex = Regex("""$attr="([^"]*)"""", RegexOption.IGNORE_CASE)
        return regex.find(line)?.groupValues?.getOrNull(1)?.trim() ?: ""
    }

    fun parseM3u(text: String, sourceName: String): List<StreamItem> {
        val list = mutableListOf<StreamItem>()
        val seenUrls = HashSet<String>()

        var curName = ""
        var curGroup = "Genel"
        var curLogo = ""
        var curUa = ""
        var curRef = ""
        var curTitleMissing = false

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    curLogo = extractAttr(line, "tvg-logo")
                    curGroup = extractAttr(line, "group-title").ifEmpty { "Genel" }
                    val attrUa = extractAttr(line, "http-user-agent")
                    if (attrUa.isNotEmpty()) curUa = attrUa
                    val attrRef = extractAttr(line, "http-referrer").ifEmpty { extractAttr(line, "http-referer") }
                    if (attrRef.isNotEmpty()) curRef = attrRef
                    val commaIdx = line.lastIndexOf(',')
                    val parsedName = if (commaIdx >= 0 && commaIdx < line.length - 1) {
                        line.substring(commaIdx + 1).trim()
                    } else {
                        ""
                    }
                    curTitleMissing = parsedName.isEmpty()
                    curName = parsedName.ifEmpty { "Kanal ${list.size + 1}" }
                }
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val opt = line.substringAfter(":")
                    val lOpt = opt.lowercase(Locale.ROOT)
                    if (lOpt.startsWith("http-user-agent=")) curUa = opt.substringAfter("=").trim()
                    else if (lOpt.startsWith("http-referrer=") || lOpt.startsWith("http-referer=")) curRef = opt.substringAfter("=").trim()
                }
                line.startsWith("#KODIPROP:", ignoreCase = true) -> {
                    val opt = line.substringAfter(":")
                    val lOpt = opt.lowercase(Locale.ROOT)
                    if (lOpt.contains("user-agent=")) curUa = opt.substringAfter("user-agent=").substringBefore("&").trim()
                    if (lOpt.contains("referer=")) curRef = opt.substringAfter("referer=").substringBefore("&").trim()
                }
                !line.startsWith("#") -> {
                    var streamUrl = line
                    var pipeUa = curUa
                    var pipeRef = curRef
                    if (streamUrl.contains("|")) {
                        val parts = streamUrl.split("|", limit = 2)
                        streamUrl = parts[0].trim()
                        val params = parts[1].split("&")
                        for (p in params) {
                            val kv = p.split("=", limit = 2)
                            if (kv.size == 2) {
                                val k = kv[0].trim().lowercase(Locale.ROOT)
                                val v = Uri.decode(kv[1].trim())
                                if (k == "user-agent") pipeUa = v
                                else if (k == "referer" || k == "referrer") pipeRef = v
                            }
                        }
                    }
                    if (streamUrl.startsWith("http://", ignoreCase = true) ||
                        streamUrl.startsWith("https://", ignoreCase = true) ||
                        streamUrl.startsWith("rtmp://", ignoreCase = true) ||
                        streamUrl.startsWith("rtsp://", ignoreCase = true)
                    ) {
                        if (seenUrls.add(streamUrl)) {
                            list.add(
                                StreamItem(
                                    name = curName.ifEmpty { "Kanal ${list.size + 1}" },
                                    url = streamUrl,
                                    sourceName = sourceName,
                                    group = curGroup,
                                    logo = curLogo,
                                    userAgent = pipeUa,
                                    referer = pipeRef,
                                    titleMissing = curTitleMissing
                                )
                            )
                        }
                    }
                    curName = ""; curGroup = "Genel"; curLogo = ""; curUa = ""; curRef = ""; curTitleMissing = false
                }
            }
        }
        return list
    }
}
