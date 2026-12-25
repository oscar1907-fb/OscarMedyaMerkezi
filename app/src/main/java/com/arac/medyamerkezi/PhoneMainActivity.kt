package com.arac.medyamerkezi

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class PhoneMainActivity : AppCompatActivity() {

    private var controller: KokpitController? = null
    private val REQ_MEDIA_PERMS = 2001
    private val REQ_SCREEN_MIRROR = 2002
    private var lastHomeBackPressMs = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        setContentView(R.layout.layout_tvbox_kokpit)
        hideSystemBars()
        window.decorView.post { hideSystemBars() }
        window.decorView.postDelayed({ hideSystemBars() }, 350L)

        findViewById<View>(R.id.rootKokpitFrame)?.let { root ->
            ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
                view.setPadding(0, 0, 0, 0)
                insets
            }
            root.setPadding(0, 0, 0, 0)
            ViewCompat.requestApplyInsets(root)
        }

        controller = KokpitController(this, window.decorView.rootView)
        controller?.setup()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val authGate = findViewById<View>(R.id.panelAuthGate)
                if (authGate != null && authGate.visibility == View.VISIBLE) {
                    val switchBtn = findViewById<Button>(R.id.btnGateSwitchEmail)
                    if (switchBtn != null && switchBtn.text?.toString()?.contains("Ayarlar", ignoreCase = true) == true) {
                        switchBtn.performClick()
                    } else {
                        finish()
                    }
                    return
                }

                val workspace = findViewById<View>(R.id.panelWorkspace)
                if (workspace != null && workspace.visibility == View.VISIBLE) {
                    findViewById<View>(R.id.btnGlobalBack)?.performClick()
                    return
                }

                val now = SystemClock.elapsedRealtime()
                if (now - lastHomeBackPressMs <= 2000L) {
                    finish()
                } else {
                    lastHomeBackPressMs = now
                    Toast.makeText(
                        this@PhoneMainActivity,
                        "Çıkmak için tekrar geri basın.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        })
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
            window.decorView.post { hideSystemBars() }
        }
    }

    override fun onPause() {
        controller?.pauseMediaForSurfaceLoss()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        window.decorView.post { hideSystemBars() }
        controller?.resumeMediaAfterSurfaceRestored()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        return controller?.dispatchHardwareKeyEvent(event) == true || super.dispatchKeyEvent(event)
    }

    private fun hideSystemBars() {
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    fun applyOrientationMode(mode: String) {
        requestedOrientation = when (mode) {
            "portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            "landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        hideSystemBars()
        window.decorView.post { hideSystemBars() }
        findViewById<View>(R.id.rootKokpitFrame)?.let { root ->
            root.setPadding(0, 0, 0, 0)
            ViewCompat.requestApplyInsets(root)
        }
        controller?.onOrientationChanged()
    }

    fun requestMediaPermissions() {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_IMAGES
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        ActivityCompat.requestPermissions(this, perms, REQ_MEDIA_PERMS)
    }

    fun requestScreenMirrorStart() {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_SCREEN_MIRROR)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SCREEN_MIRROR) {
            if (resultCode == Activity.RESULT_OK && data != null) {
                val svcIntent = Intent(this, MirrorService::class.java)
                svcIntent.putExtra("resultCode", resultCode)
                svcIntent.putExtra("data", data)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(svcIntent)
                } else {
                    startService(svcIntent)
                }
                Toast.makeText(this, "Ekran yansıtma başlatıldı! Araç ekranından izleyebilirsiniz.", Toast.LENGTH_LONG).show()
                controller?.refreshMirrorUi()
            } else {
                Toast.makeText(this, "Ekran yansıtma izni verilmedi.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MEDIA_PERMS) {
            controller?.reloadGallery()
        }
        if (requestCode == 709 &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            grantResults.any { it == PackageManager.PERMISSION_GRANTED }
        ) {
            BackgroundSyncWorker.triggerImmediateCheck(this)
            controller?.refreshNotificationState()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        controller?.release()
    }
}
