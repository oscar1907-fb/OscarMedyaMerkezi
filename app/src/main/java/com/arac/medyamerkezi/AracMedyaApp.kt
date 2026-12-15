package com.arac.medyamerkezi

import android.app.Application

class AracMedyaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        BackgroundSyncWorker.ensureNotificationChannel(this)
        BackgroundSyncWorker.schedulePeriodic(this)
    }
}
