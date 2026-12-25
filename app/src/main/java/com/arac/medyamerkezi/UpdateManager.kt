package com.arac.medyamerkezi

import android.app.Activity
import android.content.Context
import android.util.Log
import android.widget.Toast
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

object UpdateManager {

    const val UPDATE_REQUEST_CODE = 8250
    private const val UPDATE_CHECK_TIMEOUT_SECONDS = 10L
    private var lastAutoPromptedVersion = -1
    private var activeFlexibleManager: AppUpdateManager? = null
    private var activeFlexibleListener: InstallStateUpdatedListener? = null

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

    private fun clearFlexibleListener() {
        val mgr = activeFlexibleManager
        val listener = activeFlexibleListener
        if (mgr != null && listener != null) {
            try {
                mgr.unregisterListener(listener)
            } catch (_: Exception) {}
        }
        activeFlexibleManager = null
        activeFlexibleListener = null
    }

    private fun registerFlexibleCompletionListener(context: Context, manager: AppUpdateManager) {
        clearFlexibleListener()
        val appContext = context.applicationContext
        val listener = InstallStateUpdatedListener { state ->
            when (state.installStatus()) {
                InstallStatus.DOWNLOADED -> {
                    clearFlexibleListener()
                    Toast.makeText(
                        appContext,
                        "Güncelleme indirildi, yükleme tamamlanıyor...",
                        Toast.LENGTH_LONG
                    ).show()
                    try {
                        manager.completeUpdate()
                    } catch (error: Exception) {
                        Log.w("OscarUpdates", "İndirilen güncelleme tamamlanamadı.", error)
                    }
                }
                InstallStatus.INSTALLED,
                InstallStatus.FAILED,
                InstallStatus.CANCELED -> {
                    clearFlexibleListener()
                }
                else -> {}
            }
        }
        activeFlexibleManager = manager
        activeFlexibleListener = listener
        manager.registerListener(listener)
    }

    fun checkForUpdate(context: Context, manualCheck: Boolean, isPhoneDevice: Boolean) {
        val manager = try {
            AppUpdateManagerFactory.create(context.applicationContext)
        } catch (error: Exception) {
            Log.w("OscarUpdates", "Google Play güncelleme denetimi başlatılamadı.", error)
            if (manualCheck) {
                Toast.makeText(context, "Google Play güncellemeleri kontrol edilemedi.", Toast.LENGTH_LONG).show()
            }
            return
        }
        manager.appUpdateInfo
            .addOnSuccessListener { info ->
                if (info.installStatus() == InstallStatus.DOWNLOADED) {
                    Toast.makeText(
                        context.applicationContext,
                        "İndirilen güncelleme yükleniyor...",
                        Toast.LENGTH_LONG
                    ).show()
                    try {
                        manager.completeUpdate()
                    } catch (error: Exception) {
                        Log.w("OscarUpdates", "İndirilen güncelleme yüklenemedi.", error)
                    }
                    return@addOnSuccessListener
                }

                val updateInProgress =
                    info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
                val updateAvailable = info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE
                if (!updateAvailable && !updateInProgress) {
                    if (manualCheck) {
                        Toast.makeText(context, "Google Play'de yeni güncelleme yok.", Toast.LENGTH_SHORT).show()
                    }
                    return@addOnSuccessListener
                }

                val activity = context as? Activity
                if (!isPhoneDevice || activity == null || activity.isFinishing || activity.isDestroyed) {
                    if (manualCheck) {
                        Toast.makeText(
                            context,
                            "Google Play güncellemesini telefonunuzdan başlatın.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    return@addOnSuccessListener
                }

                val versionCode = info.availableVersionCode()
                if (!manualCheck && lastAutoPromptedVersion == versionCode && !updateInProgress) {
                    return@addOnSuccessListener
                }

                val updateType = when {
                    info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) -> AppUpdateType.IMMEDIATE
                    info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) -> AppUpdateType.FLEXIBLE
                    else -> {
                        if (manualCheck) {
                            Toast.makeText(
                                context,
                                "Google Play güncellemesi şu anda başlatılamıyor.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        return@addOnSuccessListener
                    }
                }
                lastAutoPromptedVersion = versionCode
                if (updateType == AppUpdateType.FLEXIBLE) {
                    registerFlexibleCompletionListener(context, manager)
                }
                try {
                    val flowStarted = manager.startUpdateFlowForResult(
                        info,
                        activity,
                        AppUpdateOptions.newBuilder(updateType).build(),
                        UPDATE_REQUEST_CODE
                    )
                    if (!flowStarted) {
                        clearFlexibleListener()
                        Log.w("OscarUpdates", "Google Play güncelleme akışı başlatılamadı.")
                        if (manualCheck) {
                            Toast.makeText(context, "Google Play güncellemesi başlatılamadı.", Toast.LENGTH_LONG).show()
                        }
                    }
                } catch (error: Exception) {
                    clearFlexibleListener()
                    Log.w("OscarUpdates", "Google Play uygulama güncelleme akışı başlatılamadı.", error)
                    if (manualCheck) {
                        Toast.makeText(context, "Google Play güncellemesi başlatılamadı.", Toast.LENGTH_LONG).show()
                    }
                }
            }
            .addOnFailureListener { error ->
                Log.w("OscarUpdates", "Google Play güncelleme durumu alınamadı.", error)
                if (manualCheck) {
                    Toast.makeText(context, "Google Play güncellemeleri kontrol edilemedi.", Toast.LENGTH_LONG).show()
                }
            }
    }

    fun getAvailablePlayStoreVersion(context: Context): Int? {
        val result = AtomicReference<Int?>()
        val failure = AtomicReference<Exception?>()
        val completed = CountDownLatch(1)

        try {
            AppUpdateManagerFactory.create(context.applicationContext)
                .appUpdateInfo
                .addOnSuccessListener { info ->
                    if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                        (info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) ||
                            info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE))
                    ) {
                        result.set(info.availableVersionCode())
                    }
                    completed.countDown()
                }
                .addOnFailureListener { error ->
                    failure.set(error)
                    completed.countDown()
                }
        } catch (error: Exception) {
            Log.w("OscarUpdates", "Google Play güncelleme denetimi başlatılamadı.", error)
            return null
        }

        if (!completed.await(UPDATE_CHECK_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            Log.w("OscarUpdates", "Google Play güncelleme denetimi zaman aşımına uğradı.")
            return null
        }
        failure.get()?.let {
            Log.w("OscarUpdates", "Google Play güncelleme durumu alınamadı.", it)
        }
        return result.get()
    }
}
