package com.arac.medyamerkezi

import android.os.Bundle
import com.google.android.apps.auto.sdk.CarActivity

class MainCarActivity : CarActivity() {

    private var controller: KokpitController? = null

    override fun onCreate(bundle: Bundle?) {
        super.onCreate(bundle)
        try {
            setIgnoreConfigChanges(0xFFFFFFFF.toInt())
            carUiController.statusBarController.hideAppHeader()
            carUiController.menuController.hideMenuButton()
        } catch (_: Throwable) {}
        setContentView(R.layout.layout_tvbox_kokpit)
        val rootView = findViewById(android.R.id.content)
        controller = KokpitController(this, rootView)
        controller?.setup()
    }

    override fun onDestroy() {
        super.onDestroy()
        controller?.release()
    }
}
