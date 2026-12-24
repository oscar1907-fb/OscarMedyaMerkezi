package com.arac.medyamerkezi

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import com.google.android.apps.auto.sdk.CarActivity

class MainCarActivity : CarActivity() {

    private var controller: KokpitController? = null
    private val uiHandler = Handler(Looper.getMainLooper())
    private var lastWidth = 0
    private var lastHeight = 0

    private val resizeSyncRunnable = Runnable {
        applyCarFullscreenUi()
        controller?.onOrientationChanged()
    }

    override fun onCreate(bundle: Bundle?) {
        super.onCreate(bundle)
        applyCarFullscreenUi()
        setContentView(R.layout.layout_tvbox_kokpit)
        val rootView = findViewById(android.R.id.content)
        controller = KokpitController(this, rootView)
        controller?.setup()
        attachFullscreenWatcher(rootView)
    }

    override fun onResume() {
        super.onResume()
        applyCarFullscreenUi()
        uiHandler.postDelayed({
            applyCarFullscreenUi()
            controller?.resumeMediaAfterSurfaceRestored()
        }, 350)
    }

    override fun onPause() {
        controller?.pauseMediaForSurfaceLoss()
        super.onPause()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        return controller?.dispatchHardwareKeyEvent(event) == true || super.dispatchKeyEvent(event)
    }

    @Suppress("DEPRECATION")
    private fun attachFullscreenWatcher(rootView: View) {
        try {
            c().decorView.setOnSystemUiVisibilityChangeListener { visibility ->
                if ((visibility and View.SYSTEM_UI_FLAG_FULLSCREEN) == 0) {
                    applyCarFullscreenUi()
                }
            }
        } catch (_: Throwable) {}

        rootView.addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            val w = right - left
            val h = bottom - top
            if (w > 0 && h > 0 && (w != lastWidth || h != lastHeight)) {
                lastWidth = w
                lastHeight = h
                uiHandler.removeCallbacks(resizeSyncRunnable)
                uiHandler.postDelayed(resizeSyncRunnable, 180)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun applyCarFullscreenUi() {
        try {
            setIgnoreConfigChanges(0xFFFFFFFF.toInt())
        } catch (_: Throwable) {}

        try {
            val sb = carUiController.statusBarController
            sb.hideAppHeader()
            sb.hideTitle()
            sb.hideClock()
            sb.hideBatteryLevel()
            sb.hideConnectivityLevel()
            sb.hideMicButton()
            sb.setAppBarAlpha(0f)
        } catch (_: Throwable) {}

        try {
            carUiController.menuController.hideMenuButton()
        } catch (_: Throwable) {}

        try {
            c().addFlags(
                WindowManager.LayoutParams.FLAG_FULLSCREEN or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
            c().decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                )
        } catch (_: Throwable) {}
    }

    override fun onDestroy() {
        uiHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
        controller?.release()
    }
}
