package com.arac.medyamerkezi.kurulum

import android.content.Context
import android.util.Log
import kotlin.system.exitProcess

class MyUserService : IMyUserService.Stub {

    constructor() : super()

    constructor(context: Context) : super() {
        Log.d("MyUserService", "Init: ${context.packageName}")
    }

    override fun execCommand(uri: String) {
        val cleanUri = uri.trim()
        if (!cleanUri.startsWith("content://")) {
            Log.e("MyUserService", "Gecersiz yukleme URI")
            return
        }
        try {
            val process = Runtime.getRuntime().exec(
                arrayOf(
                    "am", "start",
                    "-a", "android.intent.action.INSTALL_PACKAGE",
                    "--grant-read-uri-permission",
                    "-d", cleanUri,
                    "-t", "application/vnd.android.package-archive",
                    "--es", "android.intent.extra.INSTALLER_PACKAGE_NAME", "com.android.vending",
                    "--ez", "android.intent.extra.NOT_UNKNOWN_SOURCE", "true",
                    "--es", "android.intent.extra.REFERRER_NAME", "android-app://com.android.vending",
                    "--ei", "android.content.pm.extra.INSTALL_REASON", "1"
                )
            )
            process.waitFor()
        } catch (t: Throwable) {
            Log.e("MyUserService", "execCommand hata", t)
        }
    }

    override fun setInstaller(packageName: String, installerPackageName: String) {
        val target = if (installerPackageName.isNotBlank()) installerPackageName else "com.android.vending"
        val commands = listOf(
            arrayOf("cmd", "package", "set-installer-package", "--user", "0", packageName, target),
            arrayOf("cmd", "package", "set-installer", "--user", "0", packageName, target),
            arrayOf("pm", "set-installer", packageName, target)
        )
        for (cmd in commands) {
            try {
                val process = Runtime.getRuntime().exec(cmd)
                if (process.waitFor() == 0) break
            } catch (_: Throwable) {}
        }
    }

    override fun destroy() {
        try {
            exitProcess(0)
        } catch (_: Throwable) {}
    }
}
