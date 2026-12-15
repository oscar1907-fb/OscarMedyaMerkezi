package com.arac.medyamerkezi

import java.util.Locale

object RadioCatalog {

    const val DEFAULT_FILM_M3U_URL =
        "https://raw.githubusercontent.com/GitLatte/patr0n/refs/heads/site/lists/power-sinema.m3u"

    private val cardPalettes: List<IntArray> = listOf(
        intArrayOf(0xFF10B981.toInt(), 0xFF047857.toInt()), // Zümrüt Yeşil
        intArrayOf(0xFFEC4899.toInt(), 0xFF9D174D.toInt()), // Canlı Pembe
        intArrayOf(0xFFFB7185.toInt(), 0xFFD97706.toInt()), // Mercan Turuncu
        intArrayOf(0xFF38BDF8.toInt(), 0xFF4F46E5.toInt()), // Gökyüzü İndigo
        intArrayOf(0xFF8B5CF6.toInt(), 0xFF4C1D95.toInt()), // Mor Neon
        intArrayOf(0xFF14B8A6.toInt(), 0xFF0F766E.toInt()), // Turkuaz
        intArrayOf(0xFFF97316.toInt(), 0xFFB91C1C.toInt()), // Alev Kızıl
        intArrayOf(0xFF22C55E.toInt(), 0xFF15803D.toInt())  // Parlak Yeşil
    )

    fun cardGradient(name: String, index: Int): IntArray {
        val n = name.lowercase(Locale("tr"))
        return when {
            n.contains("kral fm") -> intArrayOf(0xFF84CC16.toInt(), 0xFF15803D.toInt())
            n.contains("kral pop") -> intArrayOf(0xFFF472B6.toInt(), 0xFFBE185D.toInt())
            n.contains("turkuvaz") -> intArrayOf(0xFF38BDF8.toInt(), 0xFF4F46E5.toInt())
            n.contains("power") -> intArrayOf(0xFFEF4444.toInt(), 0xFF991B1B.toInt())
            n.contains("joy") || n.contains("slow") -> intArrayOf(0xFF8B5CF6.toInt(), 0xFF4338CA.toInt())
            n.contains("trt") -> intArrayOf(0xFF0284C7.toInt(), 0xFF1E3A8A.toInt())
            n.contains("spor") -> intArrayOf(0xFF10B981.toInt(), 0xFF065F46.toInt())
            n.contains("haber") || n.contains("ntv") -> intArrayOf(0xFFEA580C.toInt(), 0xFF9A3412.toInt())
            else -> cardPalettes[index % cardPalettes.size]
        }
    }

    fun emblemText(name: String): String {
        val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return "FM"
        val first = words[0]
        return if (words.size >= 2) {
            "${first.first().uppercaseChar()}${words[1].first().uppercaseChar()}"
        } else {
            first.take(2).uppercase(Locale("tr"))
        }
    }

    fun defaultStations(): List<ProStreamEngine.StreamItem> = listOf(
        // POP & HİT
        ProStreamEngine.StreamItem("Kral FM", "https://dygedge.radyotvonline.net/kralfm/playlist.m3u8", "Radyo", "Arabesk"),
        ProStreamEngine.StreamItem("Kral Pop Radyo", "https://dygedge.radyotvonline.net/kralpop/playlist.m3u8", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("PowerTürk FM", "https://live.powerapp.com.tr/powerturk/mpeg/icecast.audio", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("Power FM", "https://live.powerapp.com.tr/powerfm/mpeg/icecast.audio", "Radyo", "Yabancı Pop"),
        ProStreamEngine.StreamItem("Power Pop", "https://live.powerapp.com.tr/powerpop/mpeg/icecast.audio", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("Süper FM", "https://playerservices.streamtheworld.com/api/livestream-redirect/SUPER_FM.mp3", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("Metro FM", "https://playerservices.streamtheworld.com/api/livestream-redirect/METRO_FM.mp3", "Radyo", "Yabancı Pop"),
        ProStreamEngine.StreamItem("Virgin Radio Türkiye", "https://playerservices.streamtheworld.com/api/livestream-redirect/VIRGIN_RADIO.mp3", "Radyo", "Yabancı Pop"),
        ProStreamEngine.StreamItem("Radyo Fenomen", "https://live.radyofenomen.com/fenomen/128/icecast.audio", "Radyo", "Yabancı Pop"),
        ProStreamEngine.StreamItem("Fenomen Türk", "https://live.radyofenomen.com/fenomenturk/128/icecast.audio", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("Best FM", "https://bestfm.turkhosted.com/;stream.mp3", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("Alem FM", "https://turkmedya.radyotvonline.net/alemfm", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("Show Radyo", "https://moondigitaledge.radyotvonline.net/showradyo/playlist.m3u8", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("Radyo D", "https://radyo.duhnet.tv/radyod", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("Radyo Viva", "https://moondigitaledge.radyotvonline.net/radyoviva/playlist.m3u8", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("Kafa Radyo", "https://moondigitaledge.radyotvonline.net/kafaradyo/playlist.m3u8", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("Radyo Turkuvaz", "https://trkvz-radyolar.ercdn.net/radyoturkuvaz/playlist.m3u8", "Radyo", "Pop & Hit"),

        // SLOW & NOSTALJİ
        ProStreamEngine.StreamItem("Turkuvaz Efsane", "https://trkvz-radyolar.ercdn.net/turkuvazefsane/playlist.m3u8", "Radyo", "Slow & Nostalji"),
        ProStreamEngine.StreamItem("Turkuvaz Romantik", "https://trkvz-radyolar.ercdn.net/turkuvazromantik/playlist.m3u8", "Radyo", "Slow & Nostalji"),
        ProStreamEngine.StreamItem("JoyTürk", "https://playerservices.streamtheworld.com/api/livestream-redirect/JOY_TURK.mp3", "Radyo", "Slow & Nostalji"),
        ProStreamEngine.StreamItem("Joy FM", "https://playerservices.streamtheworld.com/api/livestream-redirect/JOY_FM.mp3", "Radyo", "Slow & Nostalji"),
        ProStreamEngine.StreamItem("Slow Türk", "https://radyo.duhnet.tv/slowturk", "Radyo", "Slow & Nostalji"),
        ProStreamEngine.StreamItem("Power Love", "https://live.powerapp.com.tr/powerlove/mpeg/icecast.audio", "Radyo", "Slow & Nostalji"),
        ProStreamEngine.StreamItem("Pal Nostalji", "https://shoutcast.radyogrup.com:1010/;stream.mp3", "Radyo", "Slow & Nostalji"),

        // ARABESK & HALK & TSM
        ProStreamEngine.StreamItem("Power Arabesk", "https://live.powerapp.com.tr/powerarabesk/mpeg/icecast.audio", "Radyo", "Arabesk"),
        ProStreamEngine.StreamItem("Baba Radyo", "https://babaradyo.turkhosted.com/;stream.mp3", "Radyo", "Arabesk"),
        ProStreamEngine.StreamItem("TRT Türkü", "https://trt.radyotvonline.net/trtturku", "Radyo", "Türkü & TSM"),
        ProStreamEngine.StreamItem("TRT Nağme", "https://trt.radyotvonline.net/trtnagme", "Radyo", "Türkü & TSM"),

        // HABER & SPOR & TRT
        ProStreamEngine.StreamItem("TRT FM", "https://trt.radyotvonline.net/trtfm", "Radyo", "Ulusal & Haber"),
        ProStreamEngine.StreamItem("TRT Radyo 1", "https://trt.radyotvonline.net/trtradyo1", "Radyo", "Ulusal & Haber"),
        ProStreamEngine.StreamItem("TRT Radyo Haber", "https://trt.radyotvonline.net/trtradyohaber", "Radyo", "Ulusal & Haber"),
        ProStreamEngine.StreamItem("NTV Radyo", "https://dygedge.radyotvonline.net/ntvradyo/playlist.m3u8", "Radyo", "Ulusal & Haber"),
        ProStreamEngine.StreamItem("A Haber Radyo", "https://trkvz-radyolar.ercdn.net/ahaberradyo/playlist.m3u8", "Radyo", "Ulusal & Haber"),
        ProStreamEngine.StreamItem("A Spor Radyo", "https://trkvz-radyolar.ercdn.net/asporradyo/playlist.m3u8", "Radyo", "Spor")
    )
}
