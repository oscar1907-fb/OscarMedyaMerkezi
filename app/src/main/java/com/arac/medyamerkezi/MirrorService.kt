package com.arac.medyamerkezi

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.view.Surface

object ScreenMirrorManager {
    var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null

    fun isRunning(): Boolean = mediaProjection != null

    fun attachSurface(surface: Surface, width: Int, height: Int, densityDpi: Int) {
        val proj = mediaProjection ?: return
        if (width <= 0 || height <= 0) return
        virtualDisplay?.release()
        virtualDisplay = proj.createVirtualDisplay(
            "OscarMirror",
            width,
            height,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            surface,
            null,
            null
        )
    }

    fun detachSurface() {
        virtualDisplay?.release()
        virtualDisplay = null
    }

    fun stopAll() {
        virtualDisplay?.release()
        virtualDisplay = null
        mediaProjection?.stop()
        mediaProjection = null
    }
}

class MirrorService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val channelId = "arac_mirror_channel"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Araç Ekran Yansıtma",
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }

        val notification = Notification.Builder(this, channelId)
            .setContentTitle("Oscar Ekran Yansıtma")
            .setContentText("Telefon ekranı araç kokpitine yansıtılıyor.")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1001, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1001, notification)
        }

        val resultCode = intent?.getIntExtra("resultCode", Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val data: Intent? = intent?.getParcelableExtra("data")
        if (resultCode == Activity.RESULT_OK && data != null) {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            ScreenMirrorManager.stopAll()
            ScreenMirrorManager.mediaProjection = mpm.getMediaProjection(resultCode, data)
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        ScreenMirrorManager.stopAll()
    }
}
