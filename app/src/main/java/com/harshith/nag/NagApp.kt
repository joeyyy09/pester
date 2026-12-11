package com.harshith.nag

import android.app.Application
import com.harshith.nag.data.Store
import com.harshith.nag.engine.Alerts

class NagApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Alerts.createChannels(this)
    }
}
