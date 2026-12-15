package com.arac.medyamerkezi

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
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
        private const val PERIODIC_WORK_NAME = "AracMedya_PeriodicSync_V3"
        private const val IMMEDIATE_WORK_NAME = "AracMedya_ImmediateSync_V3"
        const val CHANNEL_ID = "aracmedya_heads_up_v2"
        private const val NOTIF_ID_ANNOUNCEMENT = 4101
        private const val NOTIF_ID_UPDATE = 4102

        private const val DUYURU_API_URL =
            "https://api.github.com/repos/bkmlojfiloyonetimi-gif/AracMedyaMerkezi/contents/docs/duyuru.json"
        private const val DUYURU_RAW_URL =
            "https://raw.githubusercontent.com/bkmlojfiloyonetimi-gif/AracMedyaMerkezi/main/docs/duyuru.json"
        private const val RELEASE_API_URL =
            "https://api.github.com/repos/bkmlojfiloyonetimi-gif/AracMedyaMerkezi/releases/latest"

        fun canPostNotifications(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
            return NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

        fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    val audioAttrs = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "Duyuru ve Güncelleme Uyarıları",
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = "Uygulama kapalıyken ekranın üstünden açılan duyuru ve güncelleme bildirimleri"
                        enableLights(true)
                        enableVibration(true)
                        vibrationPattern = longArrayOf(0L, 250L, 150L, 250L)
                        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                        setSound(soundUri, audioAttrs)
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }

        fun schedule(context: Context) {
            schedulePeriodic(context)
        }

        fun scheduleAll(context: Context) {
            schedulePeriodic(context)
        }

        fun schedulePeriodic(context: Context) {
            try {
                ensureNotificationChannel(context)
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val periodic = PeriodicWorkRequestBuilder<BackgroundSyncWorker>(15, TimeUnit.MINUTES)
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    PERIODIC_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    periodic
                )
            } catch (_: Throwable) {}
        }

        fun triggerImmediateCheck(context: Context) {
            if (!canPostNotifications(context)) return
            try {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val immediate = OneTimeWorkRequestBuilder<BackgroundSyncWorker>()
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                    IMMEDIATE_WORK_NAME,
                    ExistingWorkPolicy.REPLACE,
                    immediate
                )
            } catch (_: Throwable) {}
        }
    }

    private fun syncPrefs() =
        applicationContext.getSharedPreferences("AracMedya_BackgroundSync", Context.MODE_PRIVATE)

    override fun doWork(): Result {
        if (!canPostNotifications(applicationContext)) {
            return Result.success()
        }
        ensureNotificationChannel(applicationContext)
        checkAnnouncementInBackground()
        checkUpdateInBackground()
        return Result.success()
    }

    private fun fetchAnnouncementJson(): String? {
        try {
            val apiConn = (URL(DUYURU_API_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 7000
                readTimeout = 7000
                setRequestProperty("Accept", "application/vnd.github.raw+json")
                setRequestProperty("User-Agent", "AracMedyaMerkezi")
                setRequestProperty("Cache-Control", "no-cache")
            }
            if (apiConn.responseCode == 200) {
                return BufferedReader(InputStreamReader(apiConn.inputStream, Charsets.UTF_8)).use { it.readText() }
            }
        } catch (_: Throwable) {}

        return try {
            val rawConn = (URL("$DUYURU_RAW_URL?t=${System.currentTimeMillis()}").openConnection() as HttpURLConnection).apply {
                connectTimeout = 7000
                readTimeout = 7000
                setRequestProperty("Cache-Control", "no-cache")
            }
            if (rawConn.responseCode == 200) {
                BufferedReader(InputStreamReader(rawConn.inputStream, Charsets.UTF_8)).use { it.readText() }
            } else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun checkAnnouncementInBackground() {
        try {
            val body = fetchAnnouncementJson() ?: return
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

            val detailText = buildString {
                if (msg.isNotEmpty()) append(msg)
                if (bullets.isNotEmpty()) {
                    if (isNotEmpty()) append("\n")
                    append(bullets.joinToString("\n") { "• $it" })
                }
                if (isEmpty()) append("Yeni duyuru yayınlandı. Detayları görmek için dokunun.")
            }

            val posted = showHeadsUpNotification(
                notifId = NOTIF_ID_ANNOUNCEMENT,
                title = "🔔 $title",
                shortText = msg.ifEmpty { "Yeni duyuru yayınlandı. Detaylar için dokunun." },
                expandedText = detailText
            )
            if (posted) {
                syncPrefs().edit().putString("last_notified_ann_id", annId).apply()
            }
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

            val verLabel = tag.ifEmpty { "v1.0.$remoteCode" }
            val posted = showHeadsUpNotification(
                notifId = NOTIF_ID_UPDATE,
                title = "🚀 Yeni Güncelleme Hazır ($verLabel)",
                shortText = "Uygulamayı doğrudan güncellemek için dokunun.",
                expandedText = "Araç Medya Merkezi $verLabel sürümü yayınlandı. Verileriniz ve lisansınız korunarak uygulama içinden güncellemek için dokunun."
            )
            if (posted) {
                syncPrefs().edit().putLong("last_notified_ver_code", remoteCode).apply()
            }
        } catch (_: Throwable) {}
    }

    @SuppressLint("MissingPermission")
    private fun showHeadsUpNotification(
        notifId: Int,
        title: String,
        shortText: String,
        expandedText: String
    ): Boolean {
        if (!canPostNotifications(applicationContext)) return false

        ensureNotificationChannel(applicationContext)

        val launchIntent = applicationContext.packageManager
            .getLaunchIntentForPackage(applicationContext.packageName)
            ?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            } ?: return false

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
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(applicationContext).notify(notifId, notification)
        return true
    }
}
