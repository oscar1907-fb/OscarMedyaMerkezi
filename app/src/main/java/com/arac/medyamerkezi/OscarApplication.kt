package com.arac.medyamerkezi

import android.app.Application

class OscarApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        BackgroundSyncWorker.ensureNotificationChannel(this)
        BackgroundSyncWorker.schedulePeriodic(this)
        LicenseManager(this).reportLaunchTelemetry()
    }
}
