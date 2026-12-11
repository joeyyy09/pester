package com.harshith.nag

import android.app.Application
import com.harshith.nag.data.Store
import com.harshith.nag.engine.Alerts
import com.harshith.nag.engine.Clock

class NagApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Clock.init(this)
        Store.init(this)
        Alerts.createChannels(this)
    }
}
