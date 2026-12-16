package com.arac.medyamerkezi.kurulum

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import kotlin.concurrent.thread

class AdbPairingService : Service() {

    companion object {
        const val CHANNEL_ID = "adb_pairing_channel"
        const val NOTIF_ID = 7401
        const val KEY_PAIRING_CODE = "adb_pairing_code"

        const val ACTION_START = "com.arac.medyamerkezi.kurulum.ADB_START"
        const val ACTION_STOP = "com.arac.medyamerkezi.kurulum.ADB_STOP"
        const val ACTION_REPLY_CODE = "com.arac.medyamerkezi.kurulum.ADB_REPLY_CODE"
        const val ACTION_STATUS = "com.arac.medyamerkezi.kurulum.ADB_STATUS"

        const val EXTRA_STATE = "state"
        const val EXTRA_MESSAGE = "message"
        const val EXTRA_CONNECT_PORT = "connect_port"

        const val STATE_SEARCHING = "SEARCHING"
        const val STATE_PAIR_READY = "PAIR_READY"
        const val STATE_PAIRING = "PAIRING"
        const val STATE_CONNECTED = "CONNECTED"
        const val STATE_ERROR = "ERROR"

        @Volatile
        var lastConnectPort: Int = -1
    }

    private var nsdManager: NsdManager? = null
    private var pairingPort: Int = -1
    private var pairingListener: NsdManager.DiscoveryListener? = null
    private var connectListener: NsdManager.DiscoveryListener? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        nsdManager = getSystemService(Context.NSD_SERVICE) as NsdManager
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopDiscovery()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_REPLY_CODE -> {
                val results = RemoteInput.getResultsFromIntent(intent)
                val code = results?.getCharSequence(KEY_PAIRING_CODE)?.toString()?.trim() ?: ""
                if (code.length == 6 && pairingPort > 0) {
                    performPairing(code)
                } else {
                    updateNotification("6 haneli kod veya port eksik. Tekrar deneyin.", allowReply = pairingPort > 0)
                    broadcastStatus(STATE_ERROR, "Geçersiz 6 haneli kod veya eşleştirme portu bulunamadı.")
                }
                return START_STICKY
            }
            else -> {
                startForeground(
                    NOTIF_ID,
                    buildNotification("Kablosuz Hata Ayıklama bekleniyor… Geliştirici Seçenekleri'ni açın.", allowReply = false)
                )
                broadcastStatus(STATE_SEARCHING, "Eşleştirme servisi aranıyor…")
                startDiscovery()
                return START_STICKY
            }
        }
    }

    override fun onDestroy() {
        stopDiscovery()
        super.onDestroy()
    }

    private fun startDiscovery() {
        stopDiscovery()
        val mgr = nsdManager ?: return

        pairingListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                try {
                    @Suppress("DEPRECATION")
                    mgr.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(si: NsdServiceInfo, errorCode: Int) {}
                        override fun onServiceResolved(si: NsdServiceInfo) {
                            if (si.port > 0) {
                                pairingPort = si.port
                                updateNotification(
                                    "Eşleştirme portu bulundu (${si.port}). 6 haneli kodu buraya girin:",
                                    allowReply = true
                                )
                                broadcastStatus(STATE_PAIR_READY, "Eşleştirme portu bulundu (${si.port}). Üst bildirimden 6 haneli kodu girin.")
                            }
                        }
                    })
                } catch (_: Throwable) {}
            }
        }

        connectListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                try {
                    @Suppress("DEPRECATION")
                    mgr.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(si: NsdServiceInfo, errorCode: Int) {}
                        override fun onServiceResolved(si: NsdServiceInfo) {
                            if (si.port > 0) {
                                lastConnectPort = si.port
                            }
                        }
                    })
                } catch (_: Throwable) {}
            }
        }

        try {
            mgr.discoverServices("_adb-tls-pairing._tcp.", NsdManager.PROTOCOL_DNS_SD, pairingListener)
            mgr.discoverServices("_adb-tls-connect._tcp.", NsdManager.PROTOCOL_DNS_SD, connectListener)
        } catch (t: Throwable) {
            broadcastStatus(STATE_ERROR, "mDNS başlatılamadı: ${t.message}")
        }
    }

    private fun stopDiscovery() {
        val mgr = nsdManager ?: return
        pairingListener?.let { try { mgr.stopServiceDiscovery(it) } catch (_: Throwable) {} }
        connectListener?.let { try { mgr.stopServiceDiscovery(it) } catch (_: Throwable) {} }
        pairingListener = null
        connectListener = null
    }

    private fun performPairing(code: String) {
        updateNotification("Eşleştiriliyor…", allowReply = false)
        broadcastStatus(STATE_PAIRING, "6 haneli kod doğrulanıyor…")
        thread {
            try {
                val adb = AdbManager.getInstance(this)
                val paired = adb.pair("127.0.0.1", pairingPort, code)
                if (!paired) {
                    updateNotification("❌ Eşleştirme başarısız. Kodu kontrol edip tekrar deneyin.", allowReply = true)
                    broadcastStatus(STATE_ERROR, "Eşleştirme reddedildi. Yeni 6 haneli kodla tekrar deneyin.")
                    return@thread
                }

                // Bağlantı portunun yakalanması için kısa bekleme
                var tries = 0
                while (lastConnectPort <= 0 && tries < 20) {
                    Thread.sleep(250)
                    tries++
                }

                val connected = if (lastConnectPort > 0) {
                    adb.connect("127.0.0.1", lastConnectPort)
                } else {
                    adb.autoConnect(this, 5000)
                }

                if (connected) {
                    updateNotification("✅ Eşleştirme başarılı! Kurulum uygulamasına dönebilirsiniz.", allowReply = false)
                    broadcastStatus(STATE_CONNECTED, "✅ Kablosuz ADB hazır! Kurulumu başlatabilirsiniz.", lastConnectPort)
                } else {
                    updateNotification("⚠ Eşleşti ama bağlantı kurulamadı. Kablosuz Hata Ayıklama açık mı?", allowReply = false)
                    broadcastStatus(STATE_ERROR, "Eşleşti ancak yerel ADB portuna bağlanılamadı.")
                }
            } catch (t: Throwable) {
                updateNotification("❌ Hata: ${t.message}", allowReply = true)
                broadcastStatus(STATE_ERROR, "Eşleştirme hatası: ${t.message}")
            }
        }
    }

    private fun broadcastStatus(state: String, msg: String, port: Int = -1) {
        val i = Intent(ACTION_STATUS).apply {
            setPackage(packageName)
            putExtra(EXTRA_STATE, state)
            putExtra(EXTRA_MESSAGE, msg)
            putExtra(EXTRA_CONNECT_PORT, port)
        }
        sendBroadcast(i)
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Kablosuz Kurulum Eşleştirme",
                NotificationManager.IMPORTANCE_HIGH
            )
            nm.createNotificationChannel(ch)
        }
    }

    private fun updateNotification(text: String, allowReply: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, buildNotification(text, allowReply))
    }

    private fun buildNotification(text: String, allowReply: Boolean): Notification {
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Araç Medya Kablosuz Kurulum")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        if (allowReply) {
            val remoteInput = RemoteInput.Builder(KEY_PAIRING_CODE)
                .setLabel("6 Haneli Eşleştirme Kodu")
                .build()
            val replyIntent = Intent(this, AdbPairingService::class.java).apply {
                action = ACTION_REPLY_CODE
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val replyPi = PendingIntent.getService(this, 101, replyIntent, flags)
            val action = NotificationCompat.Action.Builder(
                android.R.drawable.ic_menu_send,
                "6 Haneli Kodu Gir",
                replyPi
            ).addRemoteInput(remoteInput).build()
            builder.addAction(action)
        }

        val stopIntent = Intent(this, AdbPairingService::class.java).apply { action = ACTION_STOP }
        val stopFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val stopPi = PendingIntent.getService(this, 102, stopIntent, stopFlags)
        builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Durdur", stopPi)

        return builder.build()
    }
}
