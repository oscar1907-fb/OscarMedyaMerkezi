package com.arac.medyamerkezi

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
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
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

object UpdateManager {

    private const val RELEASE_API_URL =
        "https://api.github.com/repos/bkmlojfiloyonetimi-gif/AracMedyaMerkezi/releases/latest"
    private const val DUYURU_URL =
        "https://bkmlojfiloyonetimi-gif.github.io/AracMedyaMerkezi/duyuru.json"
    private const val PORTAL_URL =
        "https://bkmlojfiloyonetimi-gif.github.io/AracMedyaMerkezi/"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastAutoPromptedVersion = -1L

    data class ReleaseInfo(
        val versionCode: Long,
        val versionName: String,
        val apkUrl: String,
        val apkName: String,
        val notes: String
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
                        if (manualCheck || lastAutoPromptedVersion != rel.versionCode) {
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

        var directUrl = ""
        var kurulumUrl = ""
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                val name = a.optString("name", "")
                val dl = a.optString("browser_download_url", "")
                if (name.equals("AracMedya.apk", ignoreCase = true)) directUrl = dl
                else if (name.equals("AracMedya-Kurulum.apk", ignoreCase = true)) kurulumUrl = dl
            }
        }
        // Uygulama içi güncellemede doğrudan ana APK indirilir (silmeden tek adımda üstüne kurar)
        val finalUrl = directUrl.ifEmpty { kurulumUrl }.ifEmpty { PORTAL_URL }
        val finalName = if (directUrl.isNotEmpty()) "AracMedya.apk" else "AracMedya-Kurulum.apk"
        val notes = fetchReleaseNotes()

        return ReleaseInfo(
            versionCode = remoteCode,
            versionName = tag.ifEmpty { "v1.0.$remoteCode" },
            apkUrl = finalUrl,
            apkName = finalName,
            notes = notes
        )
    }

    private fun fetchReleaseNotes(): String {
        return try {
            val conn = URL("$DUYURU_URL?t=${System.currentTimeMillis()}").openConnection() as HttpURLConnection
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            if (conn.responseCode != 200) return ""
            val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            val json = JSONObject(body)
            val sb = StringBuilder()
            val msg = json.optString("mesaj", "").trim()
            if (msg.isNotEmpty()) sb.append(msg).append("\n\n")
            val arr = json.optJSONArray("yenilikler")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i, "").trim()
                    if (item.isNotEmpty()) sb.append("• ").append(item).append("\n")
                }
            }
            sb.toString().trim()
        } catch (_: Exception) {
            ""
        }
    }

    private fun showUpdateDialog(context: Context, rel: ReleaseInfo, isPhoneDevice: Boolean) {
        val localName = getCurrentVersionName(context)
        val details = buildString {
            append("Mevcut Sürüm: v$localName\n")
            append("Yeni Sürüm: ${rel.versionName}\n")
            if (rel.notes.isNotEmpty()) {
                append("\nYenilikler:\n")
                append(rel.notes)
            }
            if (!isPhoneDevice) {
                append("\n\nNot: Güncelleme kurulumu için telefonunuzdan uygulamayı açıp 'Şimdi Güncelle'ye dokunabilirsiniz.")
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
            builder.setNeutralButton("🌐 Portaldan İndir") { _, _ ->
                openPortal(context)
            }
        } else {
            builder.setPositiveButton("Tamam", null)
        }
        builder.show()
    }

    private fun openPortal(context: Context) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(PORTAL_URL)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {}
    }

    private fun downloadAndInstallApk(context: Context, urlStr: String, fileName: String) {
        if (!urlStr.endsWith(".apk", ignoreCase = true)) {
            openPortal(context)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(context)
                .setTitle("Yükleme İzni Gerekli")
                .setMessage("Güncellemeyi otomatik kurabilmek için 'Bu kaynaktan izin ver' seçeneğini açın, ardından tekrar 'Güncelle'ye basın.")
                .setPositiveButton("İzni Aç") { _, _ ->
                    try {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (_: Exception) { openPortal(context) }
                }
                .setNegativeButton("İptal", null)
                .show()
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
            .show()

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

                mainHandler.post {
                    dlg.dismiss()
                    launchApkInstaller(context, outFile)
                }
            } catch (e: Exception) {
                mainHandler.post {
                    dlg.dismiss()
                    Toast.makeText(context, "İndirme başarısız: ${e.message}. Portal açılıyor.", Toast.LENGTH_LONG).show()
                    openPortal(context)
                }
            }
        }.start()
    }

    private fun launchApkInstaller(context: Context, apkFile: File) {
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "Yükleyici açılamadı, web portalına yönlendiriliyor.", Toast.LENGTH_LONG).show()
            openPortal(context)
        }
    }
}
