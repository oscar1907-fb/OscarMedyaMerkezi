package com.arac.medyamerkezi.kurulum

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

object Diag {
    private const val AA = "com.google.android.projection.gearhead"

    private fun oneUi(): String? = try {
        val m = Class.forName("android.os.SystemProperties").getMethod("get", String::class.java, String::class.java)
        val v = (m.invoke(null, "ro.build.version.oneui", "") as String).toIntOrNull()
        if (v == null || v <= 0) null else "One UI ${v / 10000}.${v % 10000 / 100}" + (if (v % 100 != 0) ".${v % 100}" else "")
    } catch (_: Throwable) { null }

    private fun autoBlocker(c: Context): Boolean? {
        val cr = c.contentResolver
        for (get in listOf(
            { Settings.Secure.getInt(cr, "auto_blocker_enabled", -1) },
            { Settings.Global.getInt(cr, "auto_blocker_enabled", -1) }
        )) {
            try { val v = get(); if (v >= 0) return v == 1 } catch (_: Throwable) {}
        }
        return null
    }

    fun build(c: Context, pkg: String?): String {
        val out = StringBuilder()
        val tips = mutableListOf<String>()
        fun line(ok: Boolean?, s: String) {
            out.append(if (ok == true) "✅ " else if (ok == false) "❌ " else "➖ ").append(s).append('\n')
        }

        out.append("📱 ${Build.MANUFACTURER} ${Build.MODEL}\n")
        out.append("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        oneUi()?.let { out.append(" · $it") }
        out.append("\n\n")

        val aaVer = try { c.packageManager.getPackageInfo(AA, 0).versionName } catch (_: Exception) { null }
        if (aaVer == null) {
            line(false, "Android Auto bu telefonda bulunamadı")
            tips += "Android Auto'yu Play Store'dan kurup güncelleyin."
        } else line(true, "Android Auto: $aaVer")

        var compatible = false
        if (pkg != null) when (InstallUtils.status(c, pkg)) {
            InstallUtils.AAStatus.NOT_INSTALLED -> {
                line(false, "Araç Medya kurulu değil")
                tips += "Önce YÜKLE düğmesine dokunun."
            }
            InstallUtils.AAStatus.COMPATIBLE -> {
                compatible = true
                line(true, "Araç Medya doğru kurulmuş (Yükleyen: Play Store)")
            }
            InstallUtils.AAStatus.INCOMPATIBLE -> {
                line(false, "Yükleyen Play Store görünmüyor, Android Auto uygulamayı gizler")
                out.append("     ").append(InstallUtils.sourceSummary(c, pkg).replace("\n", "\n     ")).append('\n')
                tips += "Araç Medya'yı silin, bu Kurulum aracından baştan YÜKLE'ye dokunun."
                tips += "Olmazsa aşağıdan Shizuku veya Root yöntemini deneyin."
            }
            InstallUtils.AAStatus.PENDING -> line(null, "Kurulum bilgisi henüz okunamadı, birkaç saniye sonra tekrar deneyin")
        }

        if (InstallUtils.isSamsung) {
            when (autoBlocker(c)) {
                true -> {
                    line(false, "Samsung Auto Blocker AÇIK")
                    tips += "Ayarlar → Güvenlik ve gizlilik → Auto Blocker'ı kapatıp yeniden kurun."
                }
                false -> line(true, "Samsung Auto Blocker kapalı")
                null -> {
                    line(null, "Samsung Auto Blocker durumu okunamadı")
                    tips += "Ayarlar → Güvenlik ve gizlilik → Auto Blocker açıksa kapatıp tekrar deneyin."
                }
            }
        }

        val cr = c.contentResolver
        fun g(key: String): Int = try { Settings.Global.getInt(cr, key, -1) } catch (_: Throwable) { -1 }
        val mgr = InstallUtils.shizukuManagerPackage(c)
        val shizukuOk = ShizukuUtils.ready()
        when {
            shizukuOk -> line(true, "Shizuku çalışıyor ve izin verilmiş")
            ShizukuUtils.isAvailable() -> {
                line(false, "Shizuku çalışıyor ama izin verilmemiş")
                tips += "Aşağıdaki 'Shizuku izni ver' düğmesine dokunup onaylayın."
            }
            mgr != null -> {
                line(false, "Shizuku kurulu ama çalışmıyor")
                tips += "Shizuku'yu açıp 'Başlat'a dokunun, sonra buraya dönün."
            }
            else -> line(null, "Shizuku kurulu değil" + if (InstallUtils.isSamsung) " (Samsung'da gerekmez)" else " (Android 14/15'te gerekir)")
        }

        if (!shizukuOk && !InstallUtils.isSamsung) {
            val dev = g(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)
            if (dev == 0) {
                line(false, "Geliştirici seçenekleri kapalı")
                tips += "Ayarlar → Telefon hakkında → Derleme numarasına 7 kez dokunun."
            } else if (dev == 1) line(true, "Geliştirici seçenekleri açık")
            if (Build.VERSION.SDK_INT >= 30) {
                val wd = g("adb_wifi_enabled")
                if (wd == 0) {
                    line(false, "Kablosuz hata ayıklama kapalı")
                    tips += "Geliştirici seçenekleri → 'Kablosuz hata ayıklama'yı açın."
                } else if (wd == 1) line(true, "Kablosuz hata ayıklama açık")
            }
        }

        val canInstall = try { c.packageManager.canRequestPackageInstalls() } catch (_: Exception) { true }
        line(canInstall, "Bilinmeyen uygulama yükleme izni " + if (canInstall) "açık" else "kapalı")
        if (!canInstall) tips += "YÜKLE'ye dokunup 'Bu kaynaktan izin ver'i açın."

        if (pkg != null && InstallUtils.isInstalled(c, pkg)) try {
            val pm = c.getSystemService(Context.POWER_SERVICE) as PowerManager
            val free = pm.isIgnoringBatteryOptimizations(pkg)
            line(null, "Araç Medya pil ayarı: " + if (free) "kısıtsız" else "optimize ediliyor")
            if (!free) tips += "Ayarlar → Uygulamalar → Araç Medya → Pil → 'Kısıtlama yok' yapın."
        } catch (_: Exception) {}

        out.append('\n')
        if (compatible) {
            out.append("SONUÇ: Kurulum kusursuz! Android Auto Geliştirici Ayarları > Bilinmeyen Kaynaklar açık olmalı.\n")
        } else if (pkg != null && InstallUtils.status(c, pkg) != InstallUtils.AAStatus.NOT_INSTALLED) {
            out.append("SONUÇ: Kurulum yöntemi nedeniyle Android Auto uygulamayı gizliyor.\n")
        } else {
            out.append("SONUÇ: Önce uygulamayı kurun.\n")
        }

        if (tips.isNotEmpty()) {
            out.append("\nYapılacaklar:\n")
            tips.forEachIndexed { i, t -> out.append("${i + 1}. $t\n") }
        }
        return out.toString().trimEnd()
    }
}
