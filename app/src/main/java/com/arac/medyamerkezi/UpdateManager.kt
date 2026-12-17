package com.arac.medyamerkezi

import android.app.AlertDialog
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent: Intent? = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try {
                        context.startActivity(confirmIntent)
                    } catch (_: Exception) {}
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                Toast.makeText(context, "✅ Araç Medya başarıyla güncellendi!", Toast.LENGTH_LONG).show()
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                Toast.makeText(context, "Güncelleme iptal edildi.", Toast.LENGTH_SHORT).show()
            }
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Bilinmeyen hata"
                Toast.makeText(context, "Güncelleme tamamlanamadı: $msg", Toast.LENGTH_LONG).show()
            }
        }
    }
}

object UpdateManager {

    private const val RELEASE_API_URL =
        "https://api.github.com/repos/bkmlojfiloyonetimi-gif/AracMedya-Yayin/releases/latest"
    private const val PORTAL_URL =
        "https://bkmlojfiloyonetimi-gif.github.io/AracMedya-Yayin/"
    private const val KURULUM_PKG = "com.arac.medyamerkezi.yukleyici"
    private const val KURULUM_ACTIVITY = "com.arac.medyamerkezi.kurulum.MainActivity"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastAutoPromptedVersion = -1L

    data class ReleaseInfo(
        val versionCode: Long,
        val versionName: String,
        val apkUrl: String,
        val apkName: String,
        val releaseNotes: String
    )

    @Suppress("DEPRECATION")
    fun getCurrentVersionCode(context: Context): Long = try {
        val pi = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
    } catch (_: Exception) {
        1L
    }

    fun getCurrentVersionName(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
    } catch (_: Exception) {
        "1.0"
    }

    private fun isKurulumInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(KURULUM_PKG, 0)
        true
    } catch (_: Exception) {
        false
    }

    fun checkForUpdate(
        context: Context,
        manualCheck: Boolean,
        isPhoneDevice: Boolean,
        onStatusText: ((String) -> Unit)? = null
    ) {
        if (manualCheck) {
            onStatusText?.invoke("⏳ Güncelleme kontrol ediliyor...")
        }
        Thread {
            try {
                val rel = fetchLatestRelease()
                val localCode = getCurrentVersionCode(context)
                val localName = getCurrentVersionName(context)

                mainHandler.post {
                    if (rel == null) {
                        val msg = "⚠ Sürüm sunucusuna ulaşılamadı. (Mevcut: v$localName)"
                        onStatusText?.invoke(msg)
                        if (manualCheck) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        return@post
                    }

                    if (rel.versionCode > localCode) {
                        val msg = "🆕 Yeni sürüm hazır: ${rel.versionName} (Mevcut: v$localName)"
                        onStatusText?.invoke(msg)
                        if (manualCheck) {
                            showUpdateDialog(context, rel, isPhoneDevice)
                        } else if (isPhoneDevice && lastAutoPromptedVersion != rel.versionCode) {
                            lastAutoPromptedVersion = rel.versionCode
                            showUpdateDialog(context, rel, isPhoneDevice)
                        }
                    } else {
                        val msg = "✅ Uygulamanız güncel (v$localName)"
                        onStatusText?.invoke(msg)
                        if (manualCheck) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (_: Exception) {
                mainHandler.post {
                    val msg = "⚠ Güncelleme kontrolü başarısız oldu."
                    onStatusText?.invoke(msg)
                    if (manualCheck) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    private fun fetchLatestRelease(): ReleaseInfo? {
        val conn = URL(RELEASE_API_URL).openConnection() as HttpURLConnection
        conn.connectTimeout = 7000
        conn.readTimeout = 7000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "AracMedyaMerkezi")
        if (conn.responseCode != 200) return null

        val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
        val json = JSONObject(body)
        val tag = json.optString("tag_name", "").trim()
        val remoteCode = tag.substringAfterLast('.').toLongOrNull() ?: return null
        val releaseBody = json.optString("body", "").trim()

        var directUrl = ""
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                val name = a.optString("name", "")
                val dl = a.optString("browser_download_url", "")
                if (name.equals("AracMedya.apk", ignoreCase = true)) {
                    directUrl = dl
                    break
                }
            }
        }
        val finalUrl = directUrl.ifEmpty { PORTAL_URL }

        return ReleaseInfo(
            versionCode = remoteCode,
            versionName = tag.ifEmpty { "v1.0.$remoteCode" },
            apkUrl = finalUrl,
            apkName = "AracMedya.apk",
            releaseNotes = releaseBody
        )
    }

    private fun showUpdateDialog(context: Context, rel: ReleaseInfo, isPhoneDevice: Boolean) {
        val localName = getCurrentVersionName(context)
        val details = buildString {
            append("Mevcut Sürüm: v$localName\n")
            append("Yeni Sürüm: ${rel.versionName}\n")
            if (rel.releaseNotes.isNotEmpty()) {
                append("\nSürüm Notu:\n")
                append(rel.releaseNotes.take(400))
            }
            if (isPhoneDevice) {
                append("\n\nUygulama verileriniz ve Android Auto görünürlüğünüz korunarak güncellenecektir.")
            } else {
                append("\n\nNot: Güncelleme için telefonunuzdan uygulamayı açıp 'Şimdi Güncelle'ye dokunun.")
            }
        }

        val builder = AlertDialog.Builder(context)
            .setTitle("🚀 Yeni Güncelleme Mevcut!")
            .setMessage(details)
            .setNegativeButton("Sonra", null)

        if (isPhoneDevice) {
            builder.setPositiveButton("⬇ Şimdi Güncelle") { _, _ ->
                downloadAndInstallApk(context, rel.apkUrl, rel.apkName)
            }
        } else {
            builder.setPositiveButton("Tamam", null)
        }
        builder.showSafely(context)
    }

    private fun downloadAndInstallApk(context: Context, urlStr: String, fileName: String) {
        if (!urlStr.endsWith(".apk", ignoreCase = true)) {
            Toast.makeText(context, "APK indirme bağlantısı bulunamadı.", Toast.LENGTH_LONG).show()
            return
        }

        val hasKurulum = isKurulumInstalled(context)
        if (!hasKurulum && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(context)
                .setTitle("Yükleme İzni Gerekli")
                .setMessage("Uygulamanın güncellenebilmesi için 'Bu kaynaktan izin ver' seçeneğini açın, ardından tekrar 'Şimdi Güncelle'ye basın.")
                .setPositiveButton("İzni Aç") { _, _ ->
                    try {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (_: Exception) {}
                }
                .setNegativeButton("İptal", null)
                .showSafely(context)
            return
        }

        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 24)
        }
        val tvStatus = TextView(context).apply { text = "$fileName indiriliyor… %0" }
        val bar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = false
            max = 100
            progress = 0
        }
        box.addView(tvStatus)
        box.addView(bar)

        val dlg = AlertDialog.Builder(context)
            .setTitle("⬇ Güncelleme İndiriliyor")
            .setView(box)
            .setCancelable(false)
            .showSafely(context) ?: return

        Thread {
            try {
                val dir = File(context.cacheDir, "updates").apply { mkdirs() }
                val outFile = File(dir, fileName)
                if (outFile.exists()) outFile.delete()

                var address = urlStr
                var conn: HttpURLConnection? = null
                for (i in 0 until 5) {
                    conn = URL(address).openConnection() as HttpURLConnection
                    conn.connectTimeout = 10000
                    conn.readTimeout = 20000
                    conn.instanceFollowRedirects = false
                    val code = conn.responseCode
                    val loc = conn.getHeaderField("Location")
                    if (code in 300..399 && !loc.isNullOrEmpty()) {
                        address = URL(URL(address), loc).toString()
                        conn.disconnect()
                    } else {
                        break
                    }
                }
                val activeConn = conn ?: throw IllegalStateException("Bağlantı yok")
                val total = activeConn.contentLengthLong
                var downloaded = 0L
                val buf = ByteArray(16 * 1024)

                activeConn.inputStream.use { inp ->
                    FileOutputStream(outFile).use { fos ->
                        var read: Int
                        while (inp.read(buf).also { read = it } != -1) {
                            fos.write(buf, 0, read)
                            downloaded += read
                            if (total > 0) {
                                val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                                mainHandler.post {
                                    bar.progress = pct
                                    tvStatus.text = "$fileName indiriliyor… %$pct"
                                }
                            }
                        }
                    }
                }
                if (downloaded <= 0L) throw IllegalStateException("İndirilen APK boş")
                validateDownloadedApk(context, outFile)

                mainHandler.post {
                    dlg.dismiss()
                    if (!handoffToKurulum(context, outFile)) {
                        installWithPackageInstallerSession(context, outFile)
                    }
                }
            } catch (e: Exception) {
                mainHandler.post {
                    dlg.dismiss()
                    Toast.makeText(context, "İndirme başarısız: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun validateDownloadedApk(context: Context, apkFile: File) {
        val info = if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getPackageArchiveInfo(
                apkFile.absolutePath,
                PackageManager.PackageInfoFlags.of(0L)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
        } ?: throw IllegalStateException("İndirilen dosya geçerli bir APK değil")

        val remoteCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        if (info.packageName != context.packageName) {
            throw IllegalStateException("APK paket adı beklenen uygulama ile eşleşmiyor")
        }
        if (remoteCode < getCurrentVersionCode(context)) {
            throw IllegalStateException("İndirilen APK mevcut sürümden eski")
        }
    }

    private fun handoffToKurulum(context: Context, apkFile: File): Boolean {
        if (!isKurulumInstalled(context)) return false
        return try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            context.grantUriPermission(KURULUM_PKG, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setClassName(KURULUM_PKG, KURULUM_ACTIVITY)
                setDataAndType(uri, "application/vnd.android.package-archive")
                clipData = ClipData.newRawUri("AracMedyaUpdate", uri)
                putExtra("auto_install", true)
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                )
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun installWithPackageInstallerSession(context: Context, apkFile: File) {
        try {
            val packageInstaller = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setInstallReason(PackageManager.INSTALL_REASON_USER)
                if (Build.VERSION.SDK_INT >= 31) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                if (Build.VERSION.SDK_INT >= 33) {
                    setPackageSource(PackageInstaller.PACKAGE_SOURCE_STORE)
                }
            }
            val sessionId = packageInstaller.createSession(params)
            val session = packageInstaller.openSession(sessionId)

            FileInputStream(apkFile).use { input ->
                session.openWrite("aracmedya_self_update", 0, apkFile.length()).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }

            val intent = Intent(context, UpdateInstallReceiver::class.java).apply {
                action = "com.arac.medyamerkezi.ACTION_INSTALL_COMMIT"
            }
            val flags = if (Build.VERSION.SDK_INT >= 31) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getBroadcast(context, sessionId, intent, flags)
            session.commit(pendingIntent.intentSender)
            session.close()
        } catch (e: Exception) {
            Toast.makeText(context, "Güncelleme başlatılamadı: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
