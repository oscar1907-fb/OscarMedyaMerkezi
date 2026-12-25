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
import android.net.Uri
import android.os.Build
import android.util.Log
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
        private const val PERIODIC_WORK_NAME = "Oscar_PeriodicSync_V3"
        private const val IMMEDIATE_WORK_NAME = "Oscar_ImmediateSync_V3"
        const val CHANNEL_ID = "oscar_announcements_v4"
        private const val UPDATE_CHANNEL_ID = "oscar_play_updates_v1"
        private const val NOTIF_ID_ANNOUNCEMENT = 4101
        private const val NOTIF_ID_PLAY_UPDATE = 4102
        private const val OBSOLETE_CHANNEL_ID = "oscar_heads_up_v3"

        private const val DUYURU_RAW_URL =
            "https://raw.githubusercontent.com/oscar1907-fb/OscarMedya-Yayin/main/duyuru.json"
        private const val DUYURU_API_URL =
            "https://api.github.com/repos/oscar1907-fb/OscarMedya-Yayin/contents/duyuru.json"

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
                nm.deleteNotificationChannel(OBSOLETE_CHANNEL_ID)
                val existingChannel = nm.getNotificationChannel(CHANNEL_ID)
                val channel = existingChannel ?: NotificationChannel(
                    CHANNEL_ID,
                    "Oscar Duyuruları",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                    enableLights(false)
                    enableVibration(false)
                    setSound(null, null)
                }
                channel.name = "Oscar Duyuruları"
                channel.description = "Oscar uygulama duyuruları"
                nm.createNotificationChannel(channel)
                nm.createNotificationChannel(
                    NotificationChannel(
                        UPDATE_CHANNEL_ID,
                        "Oscar Play Store güncellemeleri",
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply {
                        description = "Google Play'de bulunan uygulama güncellemeleri"
                        lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                        enableLights(false)
                        enableVibration(false)
                        setSound(null, null)
                    }
                )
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
                val periodic = PeriodicWorkRequestBuilder<BackgroundSyncWorker>(6, TimeUnit.HOURS)
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    PERIODIC_WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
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
        applicationContext.getSharedPreferences("Oscar_BackgroundSync", Context.MODE_PRIVATE)

    override fun doWork(): Result {
        if (!canPostNotifications(applicationContext)) {
            return Result.success()
        }
        ensureNotificationChannel(applicationContext)
        checkAnnouncementInBackground()
        checkPlayStoreUpdateInBackground()
        return Result.success()
    }

    private fun fetchAnnouncementJson(): String? {
        var rawConn: HttpURLConnection? = null
        try {
            rawConn = (URL("$DUYURU_RAW_URL?t=${System.currentTimeMillis()}").openConnection() as HttpURLConnection).apply {
                connectTimeout = 7000
                readTimeout = 7000
                setRequestProperty("Cache-Control", "no-cache")
            }
            if (rawConn.responseCode == 200) {
                return BufferedReader(InputStreamReader(rawConn.inputStream, Charsets.UTF_8)).use { it.readText() }
            }
        } catch (_: Throwable) {
        } finally {
            try { rawConn?.disconnect() } catch (_: Throwable) {}
        }

        var apiConn: HttpURLConnection? = null
        return try {
            apiConn = (URL(DUYURU_API_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 7000
                readTimeout = 7000
                setRequestProperty("Accept", "application/vnd.github.raw+json")
                setRequestProperty("User-Agent", "Oscar-Android")
                setRequestProperty("Cache-Control", "no-cache")
            }
            if (apiConn.responseCode == 200) {
                BufferedReader(InputStreamReader(apiConn.inputStream, Charsets.UTF_8)).use { it.readText() }
            } else null
        } catch (_: Throwable) {
            null
        } finally {
            try { apiConn?.disconnect() } catch (_: Throwable) {}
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

            val posted = showNotification(
                notifId = NOTIF_ID_ANNOUNCEMENT,
                title = title,
                shortText = msg.ifEmpty { "Yeni duyuru yayınlandı. Detaylar için dokunun." },
                expandedText = detailText
            )
            if (posted) {
                syncPrefs().edit().putString("last_notified_ann_id", annId).apply()
            }
        } catch (_: Throwable) {}
    }

    private fun buildPlayStoreIntent(): Intent? {
        val pkg = applicationContext.packageName
        val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (marketIntent.resolveActivity(applicationContext.packageManager) != null) {
            return marketIntent
        }
        return applicationContext.packageManager.getLaunchIntentForPackage(pkg)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
    }

    private fun checkPlayStoreUpdateInBackground() {
        val storeVersion = try {
            UpdateManager.getAvailablePlayStoreVersion(applicationContext)
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            Log.w("OscarUpdates", "Play Store güncelleme denetimi kesildi.", error)
            null
        } ?: return

        if (storeVersion.toLong() <= UpdateManager.getCurrentVersionCode(applicationContext)) return
        val lastNotifiedVersion = syncPrefs().getInt("last_notified_play_version", -1)
        if (lastNotifiedVersion == storeVersion) return

        val posted = showNotification(
            notifId = NOTIF_ID_PLAY_UPDATE,
            title = "Oscar güncellemesi",
            shortText = "Yeni bir sürüm Google Play'de kullanılabilir.",
            expandedText = "Oscar güncellemesini Google Play Store üzerinden yükleyebilirsiniz.",
            channelId = UPDATE_CHANNEL_ID,
            customIntent = buildPlayStoreIntent()
        )
        if (posted) {
            syncPrefs().edit().putInt("last_notified_play_version", storeVersion).apply()
        }
    }

    @SuppressLint("MissingPermission")
    private fun showNotification(
        notifId: Int,
        title: String,
        shortText: String,
        expandedText: String,
        channelId: String = CHANNEL_ID,
        customIntent: Intent? = null
    ): Boolean {
        if (!canPostNotifications(applicationContext)) return false

        ensureNotificationChannel(applicationContext)

        val launchIntent = customIntent ?: applicationContext.packageManager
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

        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(R.drawable.ic_notification_oscar)
            .setContentTitle(title)
            .setContentText(shortText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(applicationContext).notify(notifId, notification)
        return true
    }
}
