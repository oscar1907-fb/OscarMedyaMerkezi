package com.arac.medyamerkezi

import com.google.android.apps.auto.sdk.CarActivity
import com.google.android.apps.auto.sdk.CarActivityService

class FullScreenProjectionCarActivityService : CarActivityService() {
    override fun getCarActivity(): Class<out CarActivity> = MainCarActivity::class.java
}
