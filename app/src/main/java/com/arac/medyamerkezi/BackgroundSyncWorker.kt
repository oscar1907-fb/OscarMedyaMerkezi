package com.arac.medyamerkezi

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

class BackgroundSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : Worker(appContext, workerParams) {

    companion object {
        private const val WORK_NAME = "AracMedya_BackgroundSync_Work"
        private const val CHANNEL_ID = "aracmedya_alerts"
        private const val NOTIF_ID_ANNOUNCEMENT = 4101
        private const val NOTIF_ID_UPDATE = 4102

        private const val DUYURU_URL =
            "https://bkmlojfiloyonetimi-gif.github.io/AracMedyaMerkezi/duyuru.json"
        private const val RELEASE_API_URL =
            "https://api.github.com/repos/bkmlojfiloyonetimi-gif/AracMedyaMerkezi/releases/latest"

        fun schedule(context: Context) {
            try {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val request = PeriodicWorkRequestBuilder<BackgroundSyncWorker>(15, TimeUnit.MINUTES)
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            } catch (_: Throwable) {}
        }
    }

    private fun syncPrefs() =
        applicationContext.getSharedPreferences("AracMedya_BackgroundSync", Context.MODE_PRIVATE)

    override fun doWork(): Result {
        checkAnnouncementInBackground()
        checkUpdateInBackground()
        return Result.success()
    }

    private fun checkAnnouncementInBackground() {
        try {
            val conn = (URL("$DUYURU_URL?t=${System.currentTimeMillis()}").openConnection() as HttpURLConnection).apply {
                connectTimeout = 7000
                readTimeout = 7000
                setRequestProperty("Cache-Control", "no-cache")
            }
            if (conn.responseCode != 200) return
            val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            val json = JSONObject(body)
            if (!json.optBoolean("aktif", false)) return

            val title = json.optString("baslik", "Yeni Duyuru").trim()
            val msg = json.optString("mesaj", "").trim()
            val bullets = mutableListOf<String>()
            val arr = json.optJSONArray("yenilikler")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i, "").trim()
                    if (item.isNotEmpty()) bullets.add(item)
                }
            }
            val explicitId = json.optString("id", "").trim()
            val annId = explicitId.ifEmpty { "${title}|${msg}|${bullets.joinToString(",")}".hashCode().toString() }

            if (!AnnouncementManager.hasUnread(applicationContext, annId)) return
            val lastNotifiedId = syncPrefs().getString("last_notified_ann_id", "") ?: ""
            if (lastNotifiedId == annId) return

            syncPrefs().edit().putString("last_notified_ann_id", annId).apply()

            val detailText = buildString {
                if (msg.isNotEmpty()) append(msg)
                if (bullets.isNotEmpty()) {
                    if (isNotEmpty()) append("\n")
                    append(bullets.joinToString("\n") { "• $it" })
                }
                if (isEmpty()) append("Yeni duyuru yayınlandı. Detayları görmek için dokunun.")
            }

            showSystemNotification(
                notifId = NOTIF_ID_ANNOUNCEMENT,
                title = "🔔 $title",
                shortText = msg.ifEmpty { "Yeni duyuru yayınlandı. Detaylar için dokunun." },
                expandedText = detailText
            )
        } catch (_: Throwable) {}
    }

    private fun checkUpdateInBackground() {
        try {
            val conn = (URL(RELEASE_API_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 7000
                readTimeout = 7000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "AracMedyaMerkezi")
            }
            if (conn.responseCode != 200) return
            val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name", "").trim()
            val remoteCode = tag.substringAfterLast('.').toLongOrNull() ?: return
            val localCode = UpdateManager.getCurrentVersionCode(applicationContext)

            if (remoteCode <= localCode) return
            val lastNotifiedVer = syncPrefs().getLong("last_notified_ver_code", -1L)
            if (lastNotifiedVer == remoteCode) return

            syncPrefs().edit().putLong("last_notified_ver_code", remoteCode).apply()

            val verLabel = tag.ifEmpty { "v1.0.$remoteCode" }
            showSystemNotification(
                notifId = NOTIF_ID_UPDATE,
                title = "🚀 Yeni Güncelleme Hazır ($verLabel)",
                shortText = "Uygulamayı silmeden güncellemek için dokunun.",
                expandedText = "Araç Medya Merkezi $verLabel sürümü yayınlandı. Ayarlarınız ve lisansınız korunarak doğrudan güncellemek için dokunun."
            )
        } catch (_: Throwable) {}
    }

    private fun showSystemNotification(
        notifId: Int,
        title: String,
        shortText: String,
        expandedText: String
    ) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Duyuru ve Güncelleme Bildirimleri",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Yeni sürüm ve yönetici duyuru bildirimleri"
                enableVibration(true)
            }
            nm.createNotificationChannel(channel)
        }

        val launchIntent = applicationContext.packageManager
            .getLaunchIntentForPackage(applicationContext.packageName)
            ?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            } ?: return

        val piFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getActivity(applicationContext, notifId, launchIntent, piFlags)

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_modern)
            .setContentTitle(title)
            .setContentText(shortText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(applicationContext).notify(notifId, notification)
    }
}
