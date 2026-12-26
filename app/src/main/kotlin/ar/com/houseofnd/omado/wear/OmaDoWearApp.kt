package ar.com.houseofnd.omado.wear

import android.app.Application
import android.util.Log
import androidx.wear.phone.interactions.notifications.BridgingConfig
import androidx.wear.phone.interactions.notifications.BridgingManager
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class OmaDoWearApp : Application() {

    override fun onCreate() {
        super.onCreate()
        disableOsNotificationBridging()
    }

    private fun disableOsNotificationBridging() {
        try {
            val config = BridgingConfig.Builder(this, false).build()
            BridgingManager.fromContext(this).setConfig(config)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Unable to disable Wear OS notification bridging at startup", e)
        }
    }

    private companion object {
        const val TAG = "OmaDoWearApp"
    }
}
