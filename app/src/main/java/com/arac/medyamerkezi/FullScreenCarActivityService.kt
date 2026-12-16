package com.arac.medyamerkezi

import com.google.android.apps.auto.sdk.CarActivity
import com.google.android.apps.auto.sdk.CarActivityService

class FullScreenCarActivityService : CarActivityService() {
    override fun getCarActivity(): Class<out CarActivity> {
        return MainCarActivity::class.java
    }
}
