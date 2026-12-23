package com.arac.medyamerkezi

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

object UpdateManager {

    private const val RELEASE_API_URL =
        "https://api.github.com/repos/oscar1907-fb/OscarMedya-Yayin/releases/latest"
    private const val PLAY_STORE_URL = "https://play.google.com/store/apps/details?id="

    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastAutoPromptedVersion = -1L

    data class ReleaseInfo(
        val versionCode: Long,
        val versionName: String,
        val releaseNotes: String
    )

    @Suppress("DEPRECATION")
    fun getCurrentVersionCode(context: Context): Long = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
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
        if (manualCheck) onStatusText?.invoke("⏳ Güncelleme kontrol ediliyor...")
        Thread {
            try {
                val release = fetchLatestRelease()
                val localCode = getCurrentVersionCode(context)
                val localName = getCurrentVersionName(context)
                mainHandler.post {
                    if (release == null) {
                        val message = "⚠ Sürüm sunucusuna ulaşılamadı. (Mevcut: v$localName)"
                        onStatusText?.invoke(message)
                        if (manualCheck) Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                        return@post
                    }

                    if (release.versionCode > localCode) {
                        val message = "🆕 Yeni sürüm hazır: ${release.versionName} (Mevcut: v$localName)"
                        onStatusText?.invoke(message)
                        if (manualCheck) {
                            showUpdateDialog(context, release, isPhoneDevice)
                        } else if (isPhoneDevice && lastAutoPromptedVersion != release.versionCode) {
                            lastAutoPromptedVersion = release.versionCode
                            showUpdateDialog(context, release, isPhoneDevice)
                        }
                    } else {
                        val message = "✅ Uygulamanız güncel (v$localName)"
                        onStatusText?.invoke(message)
                        if (manualCheck) Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (_: Exception) {
                mainHandler.post {
                    val message = "⚠ Güncelleme kontrolü başarısız oldu."
                    onStatusText?.invoke(message)
                    if (manualCheck) Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    private fun fetchLatestRelease(): ReleaseInfo? {
        val connection = URL(RELEASE_API_URL).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 7000
            connection.readTimeout = 7000
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "Oscar-Android")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null

            val body = BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use {
                it.readText()
            }
            val json = JSONObject(body)
            val tag = json.optString("tag_name", "").trim()
            val code = tag.substringAfterLast('.').toLongOrNull() ?: return null
            return ReleaseInfo(
                versionCode = code,
                versionName = tag.ifEmpty { "v1.0.$code" },
                releaseNotes = json.optString("body", "").trim()
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun showUpdateDialog(context: Context, release: ReleaseInfo, isPhoneDevice: Boolean) {
        val currentName = getCurrentVersionName(context)
        val details = buildString {
            append("Mevcut Sürüm: v$currentName\n")
            append("Yeni Sürüm: ${release.versionName}\n")
            if (release.releaseNotes.isNotEmpty()) {
                append("\nSürüm Notu:\n")
                append(release.releaseNotes.take(400))
            }
            if (isPhoneDevice) {
                append("\n\nGüncellemeyi Google Play Store üzerinden yükleyebilirsiniz.")
            } else {
                append("\n\nGoogle Play Store'dan güncellemek için telefonunuzdan Oscar'ı açın.")
            }
        }

        val builder = AlertDialog.Builder(context)
            .setTitle("🚀 Yeni Oscar Güncellemesi")
            .setMessage(details)
            .setNegativeButton("Sonra", null)

        if (isPhoneDevice) {
            builder.setPositiveButton("Google Play'de Aç") { _, _ ->
                openPlayStore(context)
            }
        } else {
            builder.setPositiveButton("Tamam", null)
        }
        builder.showSafely(context)
    }

    private fun openPlayStore(context: Context) {
        val packageName = context.packageName
        val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(marketIntent)
        } catch (_: Exception) {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("$PLAY_STORE_URL$packageName"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(webIntent)
            } catch (_: Exception) {
                Toast.makeText(context, "Google Play Store açılamadı.", Toast.LENGTH_LONG).show()
            }
        }
    }
}
