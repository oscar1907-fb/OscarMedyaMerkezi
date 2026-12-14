package com.arac.medyamerkezi

object RadioCatalog {

    const val DEFAULT_FILM_M3U_URL =
        "https://raw.githubusercontent.com/GitLatte/patr0n/refs/heads/site/lists/power-sinema.m3u"

    fun defaultStations(): List<ProStreamEngine.StreamItem> = listOf(
        // POP & HİT
        ProStreamEngine.StreamItem("PowerTürk FM", "https://live.powerapp.com.tr/powerturk/mpeg/icecast.audio", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("Power FM", "https://live.powerapp.com.tr/powerfm/mpeg/icecast.audio", "Radyo", "Yabancı Pop"),
        ProStreamEngine.StreamItem("Power Pop", "https://live.powerapp.com.tr/powerpop/mpeg/icecast.audio", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("Süper FM", "https://playerservices.streamtheworld.com/api/livestream-redirect/SUPER_FM.mp3", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("Metro FM", "https://playerservices.streamtheworld.com/api/livestream-redirect/METRO_FM.mp3", "Radyo", "Yabancı Pop"),
        ProStreamEngine.StreamItem("Virgin Radio Türkiye", "https://playerservices.streamtheworld.com/api/livestream-redirect/VIRGIN_RADIO.mp3", "Radyo", "Yabancı Pop"),
        ProStreamEngine.StreamItem("Kral Pop Radyo", "https://dygedge.radyotvonline.net/kralpop/playlist.m3u8", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("Radyo Fenomen", "https://live.radyofenomen.com/fenomen/128/icecast.audio", "Radyo", "Yabancı Pop"),
        ProStreamEngine.StreamItem("Fenomen Türk", "https://live.radyofenomen.com/fenomenturk/128/icecast.audio", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("Best FM", "https://bestfm.turkhosted.com/;stream.mp3", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("Alem FM", "https://turkmedya.radyotvonline.net/alemfm", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("Show Radyo", "https://moondigitaledge.radyotvonline.net/showradyo/playlist.m3u8", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("Radyo D", "https://radyo.duhnet.tv/radyod", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("Radyo Viva", "https://moondigitaledge.radyotvonline.net/radyoviva/playlist.m3u8", "Radyo", "Pop & Hit"),
        ProStreamEngine.StreamItem("Kafa Radyo", "https://moondigitaledge.radyotvonline.net/kafaradyo/playlist.m3u8", "Radyo", "Pop & Hit"),

        // SLOW & NOSTALJİ
        ProStreamEngine.StreamItem("JoyTürk", "https://playerservices.streamtheworld.com/api/livestream-redirect/JOY_TURK.mp3", "Radyo", "Slow & Nostalji"),
        ProStreamEngine.StreamItem("Joy FM", "https://playerservices.streamtheworld.com/api/livestream-redirect/JOY_FM.mp3", "Radyo", "Slow & Nostalji"),
        ProStreamEngine.StreamItem("Slow Türk", "https://radyo.duhnet.tv/slowturk", "Radyo", "Slow & Nostalji"),
        ProStreamEngine.StreamItem("Power Love", "https://live.powerapp.com.tr/powerlove/mpeg/icecast.audio", "Radyo", "Slow & Nostalji"),
        ProStreamEngine.StreamItem("Pal Nostalji", "https://shoutcast.radyogrup.com:1010/;stream.mp3", "Radyo", "Slow & Nostalji"),

        // ARABESK & HALK & TSM
        ProStreamEngine.StreamItem("Kral FM", "https://dygedge.radyotvonline.net/kralfm/playlist.m3u8", "Radyo", "Arabesk"),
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
