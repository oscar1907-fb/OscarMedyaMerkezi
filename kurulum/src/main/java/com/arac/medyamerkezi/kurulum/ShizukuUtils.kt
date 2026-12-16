package com.arac.medyamerkezi.kurulum

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.util.Log
import rikka.shizuku.Shizuku
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

object ShizukuUtils {
    private const val TAG = "AracKurulum/Shizuku"

    @Volatile
    private var service: IMyUserService? = null

    fun isAvailable(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    fun hasPermission(): Boolean = try {
        isAvailable() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    fun ready() = isAvailable() && hasPermission()

    fun launchInstaller(context: Context, apk: File): Boolean {
        val uri = InstallUtils.contentUri(context, apk)
        InstallUtils.grantToInstallers(context, uri)
        val vending = InstallUtils.VENDING_PKG

        connect(context)
        val s = service
        if (s?.asBinder()?.pingBinder() == true) {
            try {
                s.execCommand(
                    "am start -a android.intent.action.INSTALL_PACKAGE --grant-read-uri-permission" +
                        " -d $uri -t application/vnd.android.package-archive" +
                        " --es android.intent.extra.INSTALLER_PACKAGE_NAME $vending" +
                        " --ez android.intent.extra.NOT_UNKNOWN_SOURCE true" +
                        " --es android.intent.extra.REFERRER_NAME android-app://$vending" +
                        " --ei android.content.pm.extra.INSTALL_REASON 1"
                )
                return true
            } catch (e: Exception) {
                Log.e(TAG, "UserService am start hata", e)
            }
        }
        return false
    }

    fun setInstaller(context: Context, pkg: String): Boolean {
        connect(context)
        val s = service ?: return false
        return try {
            s.setInstaller(pkg, InstallUtils.VENDING_PKG)
            true
        } catch (e: Exception) {
            Log.e(TAG, "setInstaller hata", e)
            false
        }
    }

    private fun args(context: Context) =
        Shizuku.UserServiceArgs(ComponentName(context.applicationContext, MyUserService::class.java))
            .tag("arac_medya_kurulum_service")
            .processNameSuffix("service")
            .daemon(false)
            .version(1)

    private fun connect(context: Context) {
        if (!ready()) return
        if (service?.asBinder()?.pingBinder() == true) return
        val latch = CountDownLatch(1)
        try {
            Shizuku.bindUserService(args(context), object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                    if (binder != null && binder.pingBinder()) service = IMyUserService.Stub.asInterface(binder)
                    latch.countDown()
                }
                override fun onServiceDisconnected(name: ComponentName?) {
                    service = null
                    latch.countDown()
                }
            })
            latch.await(3500, TimeUnit.MILLISECONDS)
        } catch (e: Throwable) {
            Log.e(TAG, "UserService baglanti hata", e)
        }
    }
}
