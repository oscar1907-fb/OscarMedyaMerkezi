package com.arac.medyamerkezi.kurulum

import android.content.Context
import android.util.Log
import kotlin.system.exitProcess

class MyUserService : IMyUserService.Stub {

    constructor() : super()

    constructor(context: Context) : super() {
        Log.d("MyUserService", "Init: ${context.packageName}")
    }

    override fun execCommand(command: String) {
        try {
            val process = Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
            process.waitFor()
        } catch (t: Throwable) {
            Log.e("MyUserService", "execCommand hata: $command", t)
        }
    }

    override fun setInstaller(packageName: String, installerPackageName: String) {
        val target = if (installerPackageName.isNotBlank()) installerPackageName else "com.android.vending"
        val commands = listOf(
            "cmd package set-installer-package --user 0 $packageName $target",
            "cmd package set-installer --user 0 $packageName $target",
            "pm set-installer $packageName $target"
        )
        for (cmd in commands) {
            try {
                val process = Runtime.getRuntime().exec(arrayOf("sh", "-c", cmd))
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
