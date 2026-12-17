package com.arac.medyamerkezi

import android.app.AlertDialog
import android.content.Context
import android.view.WindowManager
import android.widget.Toast

private const val INVALID_DIALOG_WINDOW_MESSAGE = "Bu ekranda iletişim kutusu açılamıyor."

fun AlertDialog.Builder.showSafely(context: Context): AlertDialog? = try {
    show()
} catch (_: WindowManager.BadTokenException) {
    Toast.makeText(
        context.applicationContext,
        INVALID_DIALOG_WINDOW_MESSAGE,
        Toast.LENGTH_SHORT
    ).show()
    null
}

fun AlertDialog.showSafely(context: Context): Boolean = try {
    show()
    true
} catch (_: WindowManager.BadTokenException) {
    Toast.makeText(
        context.applicationContext,
        INVALID_DIALOG_WINDOW_MESSAGE,
        Toast.LENGTH_SHORT
    ).show()
    false
}
