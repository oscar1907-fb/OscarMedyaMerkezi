package com.arac.medyamerkezi.kurulum

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import rikka.shizuku.Shizuku
import java.io.File
import kotlin.concurrent.thread

@Suppress("DEPRECATION")
class MainActivity : Activity() {

    enum class Method(val title: String) { CLASSIC("Normal yöntem"), SHIZUKU("Shizuku"), ROOT("Root") }

    companion object {
        const val SHIZUKU_REQ = 41
        const val SHIZUKU_NEXT_URL = "https://github.com/rushiranpise/Shizuku-Next/releases"
        const val TARGET_PKG = "com.arac.medyamerkezi"
        const val BG = 0xFF0F172A.toInt()
        const val CARD = 0xFF1E293B.toInt()
        const val ACCENT = 0xFF0284C7.toInt()
        const val SUB = 0xFF94A3B8.toInt()
        const val GREEN = 0xFF10B981.toInt()
        const val RED = 0xFFEF4444.toInt()
        const val ORANGE = 0xFFF59E0B.toInt()
    }

    private val ui = Handler(Looper.getMainLooper())
    private var apk: File? = null
    private var info: InstallUtils.ApkInfo? = null
    private val tried = linkedSetOf<Method>()
    private var lastMethod: Method? = null
    private var waiting = false
    private var fixTried = false
    private var pendingClassic = false
    private var checkGen = 0

    private lateinit var scroll: ScrollView
    private lateinit var titleTv: TextView
    private lateinit var stateTv: TextView
    private lateinit var installBtn: Button
    private lateinit var hintTv: TextView
    private lateinit var resultCard: LinearLayout
    private lateinit var helpCard: LinearLayout
    private lateinit var resultTv: TextView
    private lateinit var altBox: LinearLayout
    private lateinit var shizukuCard: LinearLayout
    private lateinit var shizukuTv: TextView
    private lateinit var shizukuBtn: Button
    private lateinit var aaCard: LinearLayout
    private lateinit var diagTv: TextView
    private lateinit var diagBtn: Button
    private lateinit var copyBtn: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()

        val f = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(this, packageReceiver, f, ContextCompat.RECEIVER_EXPORTED)

        Shizuku.addRequestPermissionResultListener(shizukuPermission)
        Shizuku.addBinderReceivedListenerSticky(shizukuChanged)
        Shizuku.addBinderDeadListener(shizukuDead)

        prepare(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent?.data != null) {
            prepare(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        if (pendingClassic && packageManager.canRequestPackageInstalls()) {
            pendingClassic = false
            install(Method.CLASSIC)
            return
        }
        pendingClassic = false
        if (waiting && info?.let { InstallUtils.status(this, it.pkg) } != InstallUtils.AAStatus.PENDING) {
            ui.postDelayed({ if (waiting && !isFinishing) { waiting = false; refresh() } }, 2500)
        }
        refresh()
    }

    override fun onDestroy() {
        try { unregisterReceiver(packageReceiver) } catch (_: Exception) {}
        Shizuku.removeRequestPermissionResultListener(shizukuPermission)
        Shizuku.removeBinderReceivedListener(shizukuChanged)
        Shizuku.removeBinderDeadListener(shizukuDead)
        ui.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun prepare(sourceIntent: Intent?) {
        val incomingUri = sourceIntent?.data
        val autoInstall = sourceIntent?.getBooleanExtra("auto_install", false) == true
        sourceIntent?.removeExtra("auto_install")

        stateTv.text = if (incomingUri != null) "Güncel sürüm alınıyor…" else "Kurulum paketi hazırlanıyor…"
        installBtn.isEnabled = false
        thread {
            val dir = File(filesDir, "apk").apply { mkdirs() }
            val embedded = File(dir, "app.apk")
            val prefs = getSharedPreferences("k", MODE_PRIVATE)
            val stamp = try { packageManager.getPackageInfo(packageName, 0).lastUpdateTime } catch (_: Exception) { 0L }
            var err: String? = null
            var loadedFromIncoming = false

            if (incomingUri != null) {
                val tmp = File(dir, "incoming.tmp")
                try {
                    val stream = contentResolver.openInputStream(incomingUri)
                    if (stream != null) {
                        stream.use { inp -> tmp.outputStream().use { out -> inp.copyTo(out) } }
                        val tmpInfo = InstallUtils.apkInfo(this, tmp)
                        if (tmpInfo != null && tmpInfo.pkg == TARGET_PKG) {
                            tmp.copyTo(embedded, overwrite = true)
                            prefs.edit().putLong("stamp", stamp).apply()
                            loadedFromIncoming = true
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    if (tmp.exists()) tmp.delete()
                }
            }

            if (!loadedFromIncoming) {
                try {
                    if (!embedded.exists() || prefs.getLong("stamp", 0) != stamp) {
                        assets.open("app.apk").use { i -> embedded.outputStream().use { o -> i.copyTo(o) } }
                        prefs.edit().putLong("stamp", stamp).apply()
                    }
                } catch (_: Exception) {
                    err = "Gömülü APK (assets/app.apk) bulunamadı."
                }
            }

            val chosenInfo = if (err == null) InstallUtils.apkInfo(this, embedded) else null
            if (chosenInfo == null && err == null) err = "APK dosyası okunamadı."
            ui.post {
                if (isFinishing) return@post
                if (err != null) {
                    stateTv.text = err
                    stateTv.setTextColor(RED)
                    return@post
                }
                apk = embedded
                info = chosenInfo
                tried.clear()
                waiting = false
                refresh()
                if (loadedFromIncoming && autoInstall) {
                    install(null)
                }
            }
        }
    }

    private fun chooseMethod(): Method = when {
        InstallUtils.isSamsung -> Method.CLASSIC
        ShizukuUtils.ready() -> Method.SHIZUKU
        InstallUtils.isXiaomi && InstallUtils.looksRooted() -> Method.ROOT
        else -> Method.CLASSIC
    }

    private fun available(m: Method) = when (m) {
        Method.CLASSIC -> true
        Method.SHIZUKU -> !InstallUtils.isSamsung
        Method.ROOT -> InstallUtils.looksRooted()
    }

    private fun install(method: Method?) {
        val f = apk ?: return
        val m = method ?: chooseMethod()
        if (m == Method.SHIZUKU && !ShizukuUtils.ready()) { showShizukuCard(); scrollTo(shizukuCard); return }

        lastMethod = m
        tried += m
        fixTried = false
        waiting = true
        altBox.visibility = View.GONE
        resultCard.visibility = View.GONE
        setHint("${m.title} ile yükleyici açılıyor…\nAçılan ekranda \"Yükle\" / \"Güncelle\"ye dokunun.", ORANGE)

        when (m) {
            Method.CLASSIC -> {
                if (!packageManager.canRequestPackageInstalls()) {
                    waiting = false
                    pendingClassic = true
                    AlertDialog.Builder(this)
                        .setTitle("Bir Kerelik İzin")
                        .setMessage("Açılacak ekranda \"Bu kaynaktan izin ver\" seçeneğini açıp geri dönün.")
                        .setPositiveButton("Tamam") { _, _ ->
                            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                        }
                        .setNegativeButton("İptal") { _, _ -> pendingClassic = false; refresh() }
                        .show()
                    return
                }
                try {
                    InstallUtils.grantToInstallers(this, InstallUtils.contentUri(this, f))
                    startActivityForResult(InstallUtils.classicIntent(this, f), 100)
                } catch (e: Exception) {
                    failed("Yükleyici açılamadı: ${e.message}")
                }
            }
            Method.SHIZUKU -> thread {
                val ok = ShizukuUtils.launchInstaller(this, f)
                ui.post { if (!ok) failed("Shizuku ile yükleyici açılamadı. Shizuku'nun çalıştığından emin olun.") }
            }
            Method.ROOT -> thread {
                val uri = InstallUtils.contentUri(this, f)
                InstallUtils.grantToInstallers(this, uri)
                val (ok, _) = RootUtils.launchInstallerAsShell(uri.toString())
                ui.post { if (!ok) failed("Root izni verilmedi veya yükleyici açılamadı.") }
            }
        }
    }

    private fun failed(msg: String) {
        waiting = false
        setHint(msg, RED)
        refresh()
        showDiag()
        scrollTo(helpCard)
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val pkg = i.data?.schemeSpecificPart ?: return
            if (pkg == info?.pkg) startCheck()
        }
    }

    private fun startCheck() {
        val pkg = info?.pkg ?: return
        val gen = ++checkGen
        setHint("Kurulum doğrulanıyor…", ORANGE)
        thread {
            val start = System.currentTimeMillis()
            var delay = 100L
            var st = InstallUtils.status(this, pkg)
            while (st == InstallUtils.AAStatus.PENDING && System.currentTimeMillis() - start < 6000) {
                Thread.sleep(delay)
                delay = (delay * 2).coerceAtMost(600)
                st = InstallUtils.status(this, pkg)
            }
            if (st == InstallUtils.AAStatus.INCOMPATIBLE && !fixTried) {
                fixTried = true
                val fixed = when {
                    lastMethod == Method.ROOT -> RootUtils.setInstaller(pkg)
                    ShizukuUtils.ready() -> ShizukuUtils.setInstaller(this, pkg)
                    else -> false
                }
                if (fixed) {
                    Thread.sleep(1200)
                    st = InstallUtils.status(this, pkg)
                }
            }
            val result = st
            ui.post {
                if (gen != checkGen || isFinishing) return@post
                waiting = false
                refresh()
                when (result) {
                    InstallUtils.AAStatus.COMPATIBLE -> {
                        setHint("Kurulum tamam! Android Auto'da görünmeye hazır.", GREEN)
                        scrollTo(aaCard)
                    }
                    InstallUtils.AAStatus.INCOMPATIBLE -> {
                        val next = Method.values().firstOrNull { it !in tried && available(it) }
                        setHint(
                            if (next != null) "Kuruldu ama Play Store kimliği alınamadı. Aşağıdan \"${next.title} ile dene\"ye basın."
                            else "Denenen yöntemler yetmedi. Aşağıdaki teşhis raporuna bakın.",
                            RED
                        )
                        scrollTo(resultCard)
                    }
                    else -> {}
                }
            }
        }
    }

    private fun refresh() {
        val i = info ?: return
        installBtn.isEnabled = !waiting
        titleTv.text = "Araç Medya  v${i.versionName}"
        val st = InstallUtils.status(this, i.pkg)
        val installed = InstallUtils.installedVersion(this, i.pkg)
        when {
            st == InstallUtils.AAStatus.NOT_INSTALLED -> {
                stateTv.text = "Henüz kurulu değil"
                installBtn.text = "YÜKLE"
            }
            installed < i.versionCode -> {
                stateTv.text = "Kurulu · yeni sürüm hazır"
                installBtn.text = "GÜNCELLE"
            }
            else -> {
                stateTv.text = "Kurulu (güncel sürüm)"
                installBtn.text = "TEKRAR YÜKLE"
            }
        }
        stateTv.setTextColor(SUB)
        if (waiting) installBtn.text = "BEKLENİYOR…"

        resultCard.visibility = if (st == InstallUtils.AAStatus.NOT_INSTALLED) View.GONE else View.VISIBLE
        when (st) {
            InstallUtils.AAStatus.COMPATIBLE -> {
                resultTv.text = "✅  Android Auto'da görünecek (Play Store kimliği onaylı)"
                resultTv.setTextColor(GREEN)
            }
            InstallUtils.AAStatus.INCOMPATIBLE -> {
                resultTv.text = "❌  Android Auto bu kurulumu kabul etmiyor\n\n" + InstallUtils.sourceSummary(this, i.pkg)
                resultTv.setTextColor(RED)
            }
            InstallUtils.AAStatus.PENDING -> {
                resultTv.text = "Kontrol ediliyor…"
                resultTv.setTextColor(ORANGE)
            }
            else -> {}
        }

        diagBtn.visibility = View.VISIBLE
        diagBtn.text = if (diagTv.visibility == View.VISIBLE) "🔎 Yeniden Kontrol Et" else "🔎 Telefonumu Kontrol Et"
        if (st == InstallUtils.AAStatus.INCOMPATIBLE) showDiag()

        altBox.removeAllViews()
        if (st == InstallUtils.AAStatus.INCOMPATIBLE && !waiting) {
            val order = Method.values().sortedBy { if (it in tried) 1 else 0 }
            for (m in order) if (available(m)) altBox.addView(button("${m.title} ile dene", 0xFF334155.toInt()) { install(m) })
            altBox.visibility = View.VISIBLE
        } else altBox.visibility = View.GONE

        if (st == InstallUtils.AAStatus.INCOMPATIBLE && !InstallUtils.isSamsung) showShizukuCard()
        else if (shizukuCard.visibility == View.VISIBLE) showShizukuCard()

        aaCard.visibility = if (st == InstallUtils.AAStatus.COMPATIBLE) View.VISIBLE else View.GONE
    }

    private fun showDiag() {
        if (!InstallUtils.isSamsung) showShizukuCard()
        diagTv.text = Diag.build(this, info?.pkg)
        diagTv.visibility = View.VISIBLE
        copyBtn.visibility = View.VISIBLE
    }

    private fun showShizukuCard() {
        shizukuCard.visibility = View.VISIBLE
        val xiaomi = if (InstallUtils.isXiaomi)
            "\n\nXiaomi / POCO / Redmi: Geliştirici seçeneklerinde \"USB ile yükle\" ve \"USB hata ayıklama (Güvenlik ayarları)\" açık olmalı. Bu cihazlarda çoğu zaman root gerekir." else ""
        val mgr = InstallUtils.shizukuManagerPackage(this)
        when {
            ShizukuUtils.ready() -> {
                shizukuTv.text = "✅  Shizuku hazır! Yukarıdan \"Shizuku ile dene\"ye dokunun.$xiaomi"
                shizukuBtn.visibility = View.GONE
            }
            ShizukuUtils.isAvailable() -> {
                shizukuTv.text = "Shizuku çalışıyor ama izin verilmemiş.$xiaomi"
                shizukuBtn.text = "Shizuku İzni Ver"
                shizukuBtn.visibility = View.VISIBLE
                shizukuBtn.setOnClickListener { try { Shizuku.requestPermission(SHIZUKU_REQ) } catch (_: Throwable) {} }
            }
            mgr != null -> {
                shizukuTv.text = "Shizuku kurulu ama çalışmıyor. Shizuku'yu açıp başlatın, sonra buraya dönün.$xiaomi"
                shizukuBtn.text = "Shizuku'yu Aç"
                shizukuBtn.visibility = View.VISIBLE
                shizukuBtn.setOnClickListener { packageManager.getLaunchIntentForPackage(mgr)?.let { startActivity(it) } }
            }
            else -> {
                shizukuTv.text = "Android 14/15 cihazlarda (Samsung hariç) Shizuku gerekir. Shizuku-Next'i indirip Kablosuz Hata Ayıklama ile başlatın.$xiaomi"
                shizukuBtn.text = "Shizuku-Next İndir"
                shizukuBtn.visibility = View.VISIBLE
                shizukuBtn.setOnClickListener { openUrl(SHIZUKU_NEXT_URL) }
            }
        }
    }

    private val shizukuPermission = Shizuku.OnRequestPermissionResultListener { code, _ ->
        if (code == SHIZUKU_REQ) ui.post { refresh(); showShizukuCard() }
    }
    private val shizukuChanged = Shizuku.OnBinderReceivedListener { ui.post { if (shizukuCard.visibility == View.VISIBLE) showShizukuCard() } }
    private val shizukuDead = Shizuku.OnBinderDeadListener { ui.post { if (shizukuCard.visibility == View.VISIBLE) showShizukuCard() } }

    private fun openAndroidAutoSettings() {
        val aa = "com.google.android.projection.gearhead"
        try {
            startActivity(Intent("$aa.SETTINGS").setPackage(aa).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            try {
                startActivity(Intent().setClassName(aa, "$aa.companion.settings.DefaultSettingsActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
                setHint("Android Auto bu telefonda bulunamadı.", RED)
            }
        }
    }

    private fun openUrl(u: String) = try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) } catch (_: Exception) {}

    private fun setHint(s: String, color: Int) {
        hintTv.text = s
        hintTv.setTextColor(color)
        hintTv.visibility = if (s.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun scrollTo(v: View) = scroll.post { scroll.smoothScrollTo(0, v.top) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun round(color: Int, r: Int = 16) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }

    private fun text(s: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setLineSpacing(0f, 1.18f)
    }

    private fun button(s: String, color: Int, big: Boolean = false, click: () -> Unit) = Button(this).apply {
        text = s; isAllCaps = false; textSize = if (big) 20f else 15f
        setTextColor(Color.WHITE)
        if (big) typeface = Typeface.DEFAULT_BOLD
        background = round(color, if (big) 18 else 12)
        stateListAnimator = null
        setOnClickListener { click() }
        layoutParams = LinearLayout.LayoutParams(-1, dp(if (big) 64 else 48)).apply { topMargin = dp(10) }
    }

    private fun card(title: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = round(CARD)
        setPadding(dp(16), dp(14), dp(16), dp(16))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        if (title.isNotEmpty()) addView(text(title, 16f, 0xFF38BDF8.toInt(), bold = true))
    }

    private fun buildUi() {
        window.statusBarColor = BG
        window.navigationBarColor = BG
        scroll = ScrollView(this).apply { setBackgroundColor(BG); isFillViewport = true }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        scroll.addView(col)
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val b = insets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(b.left, b.top, b.right, b.bottom)
            }
            insets
        }

        col.addView(text("Android 15 Uyumlu Kurulum", 13f, 0xFF38BDF8.toInt(), bold = true))
        titleTv = text("Araç Medya", 26f, bold = true)
        col.addView(titleTv)

        val c1 = card("1 · Tek Dokunuşla Yükle")
        stateTv = text("Hazırlanıyor…", 15f, SUB)
        c1.addView(stateTv)
        installBtn = button("YÜKLE", ACCENT, big = true) { install(null) }
        c1.addView(installBtn)
        hintTv = text("", 14f).apply { visibility = View.GONE; setPadding(0, dp(10), 0, 0) }
        c1.addView(hintTv)
        col.addView(c1)

        resultCard = card("2 · Kurulum Sonucu").apply { visibility = View.GONE }
        resultTv = text("", 15f, bold = true).apply { setPadding(0, dp(8), 0, 0) }
        resultCard.addView(resultTv)
        altBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        resultCard.addView(altBox)
        col.addView(resultCard)

        helpCard = card("🔎 Telefon Teşhis Aracı")
        helpCard.addView(text("Uygulama Android Auto'da görünmezse telefonunuzu buradan tarayıp eksik ayarı anında görebilirsiniz.", 13f, SUB).apply { setPadding(0, dp(6), 0, 0) })
        diagBtn = button("🔎 Telefonumu Kontrol Et", ACCENT) { showDiag(); scrollTo(helpCard) }
        helpCard.addView(diagBtn)
        diagTv = text("", 14f).apply { visibility = View.GONE; setPadding(0, dp(10), 0, 0); setTextIsSelectable(true) }
        helpCard.addView(diagTv)
        copyBtn = button("Raporu Kopyala", 0xFF334155.toInt()) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Araç Medya Rapor", diagTv.text))
            Toast.makeText(this, "Rapor kopyalandı", Toast.LENGTH_SHORT).show()
        }
        copyBtn.visibility = View.GONE
        helpCard.addView(copyBtn)
        col.addView(helpCard)

        shizukuCard = card("Shizuku (Android 14/15)").apply { visibility = View.GONE }
        shizukuTv = text("", 14f).apply { setPadding(0, dp(6), 0, 0) }
        shizukuCard.addView(shizukuTv)
        shizukuBtn = button("", ACCENT) {}
        shizukuCard.addView(shizukuBtn)
        shizukuCard.addView(text(
            "Shizuku nasıl başlatılır (Android 11 ve üstü, Wi-Fi gerekir):\n" +
                "1. Ayarlar → Telefon hakkında → \"Derleme numarası\"na 7 kez dokunun.\n" +
                "2. Geliştirici seçenekleri → \"Kablosuz hata ayıklama\"yı açın.\n" +
                "3. Shizuku'yu açın → \"Kablosuz hata ayıklama ile başlat\" → eşleştirme kodunu girin.\n" +
                "4. Shizuku \"çalışıyor\" yazınca buraya dönüp \"Shizuku İzni Ver\"e dokunun.",
            13f, SUB
        ).apply { setPadding(0, dp(10), 0, 0) })
        shizukuCard.addView(button("Geliştirici Seçeneklerini Aç", 0xFF334155.toInt()) {
            try { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
            catch (_: Exception) { try { startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) } catch (_: Exception) {} }
        })
        col.addView(shizukuCard)

        aaCard = card("3 · Android Auto Ayarı (Bir Kerelik)").apply { visibility = View.GONE }
        aaCard.addView(text(
            "1. Aşağıdaki düğmeyle Android Auto ayarlarını açın.\n" +
                "2. En alttaki \"Sürüm\" satırına 10 kez dokunup Geliştirici Modunu onaylayın.\n" +
                "3. Sağ üstteki ⋮ → Geliştirici ayarları → \"Bilinmeyen kaynaklar\"ı açın.\n" +
                "4. Telefonu araca bağlayın; görünmezse Android Auto ayarlarında \"Başlatıcıyı özelleştir\"den işaretleyin.",
            14f
        ).apply { setPadding(0, dp(8), 0, 0) })
        aaCard.addView(button("Android Auto Ayarlarını Aç", ACCENT) { openAndroidAutoSettings() })
        aaCard.addView(button("Araç Medya'yı Aç", GREEN) {
            info?.pkg?.let { p -> packageManager.getLaunchIntentForPackage(p)?.let { startActivity(it) } }
        })
        col.addView(aaCard)

        val faqCard = card("🛠 Sorun Çözümleri")
        faqCard.addView(text(
            "• Android Auto'da hiç görünmüyor\n" +
                "   Uygulamayı silip Kurulum'dan baştan yükleyin. Ayarlar → Uygulamalar → Araç Medya'da en altta \"Yükleyen\" satırı Play Store olmalı.\n\n" +
                "• Samsung (A serisi dahil) açılmıyor / görünmüyor\n" +
                "   Ayarlar → Güvenlik ve gizlilik → Auto Blocker'ı kapatın, uygulamayı silip yeniden kurun. Pil ayarını \"Kısıtlama yok\" yapın.\n\n" +
                "• Kuruldu ama listede yok\n" +
                "   Android Auto → sürüm satırına 10 kez dokun → ⋮ → Geliştirici ayarları → \"Bilinmeyen kaynaklar\" açık olsun. Android Auto önbelleğini temizleyip arabaya yeniden bağlanın.\n\n" +
                "• Başlatıcıda gizli\n" +
                "   Android Auto → Ayarlar → Başlatıcıyı özelleştir'de Araç Medya işaretli olsun.\n\n" +
                "• Bildirim veya güncelleme gelmiyor\n" +
                "   Ayarlar → Uygulamalar → Araç Medya → Pil ayarını \"Kısıtlama yok\" yapın ve Bildirimler kanalının açık olduğundan emin olun. Kurulum uygulaması telefonda kurulu kalmalıdır.\n\n" +
                "• Hâlâ olmuyor\n" +
                "   Yukarıdaki \"Telefonumu Kontrol Et\" → \"Raporu Kopyala\" ile raporu paylaşın.",
            13f, SUB
        ).apply { setPadding(0, dp(8), 0, 0) })
        col.addView(faqCard)

        col.addView(text(
            "Bu kurulum aracı KingInstaller (GPL-3.0) kodu temel alınarak hazırlanmıştır.",
            11f, SUB
        ).apply { setPadding(0, dp(18), 0, 0); gravity = Gravity.CENTER })

        setContentView(scroll)
    }
}
