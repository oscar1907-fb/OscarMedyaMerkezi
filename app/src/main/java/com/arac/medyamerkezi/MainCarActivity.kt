package com.arac.medyamerkezi

import android.os.Bundle
import android.view.View
import android.view.WindowManager
import com.google.android.apps.auto.sdk.CarActivity

class MainCarActivity : CarActivity() {

    private var controller: KokpitController? = null

    override fun onCreate(bundle: Bundle?) {
        super.onCreate(bundle)
        applyCarFullscreenUi()
        setContentView(R.layout.layout_tvbox_kokpit)
        val rootView = findViewById(android.R.id.content)
        controller = KokpitController(this, rootView)
        controller?.setup()
    }

    override fun onResume() {
        super.onResume()
        applyCarFullscreenUi()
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
            c().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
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
        super.onDestroy()
        controller?.release()
    }
}
