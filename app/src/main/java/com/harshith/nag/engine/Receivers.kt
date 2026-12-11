package com.harshith.nag.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.harshith.nag.data.Store

/** The only entry point the system wakes us through. Does its work in a few ms and exits. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // A throw here would kill the process mid-alarm; tick() re-arms on its own failures.
        runCatching {
            Store.init(context.applicationContext)
            when (intent.action) {
                ACTION_TEST -> Alerts.showTest(context)
                ACTION_DISMISS -> Engine.minimise(context)
                else -> Engine.tick(context)
            }
        }
    }

    companion object {
        const val ACTION_TICK = "com.harshith.nag.TICK"
        const val ACTION_MIDNIGHT = "com.harshith.nag.MIDNIGHT"
        const val ACTION_TEST = "com.harshith.nag.TEST"
        const val ACTION_DISMISS = "com.harshith.nag.DISMISS"
    }
}

/** Re-arms the alarm after a reboot, an app update, or a clock / time-zone change. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // LOCKED_BOOT_COMPLETED arrives before the user unlocks; our files live in
        // credential-protected storage, so wait for the normal BOOT_COMPLETED.
        if (intent.action == Intent.ACTION_LOCKED_BOOT_COMPLETED) return
        // The takeover notification didn't survive a reboot (or an update killed the process):
        // put an open one back up. A clock / time-zone change only re-arms.
        val repost = intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        // A throw here would crash the process; tick() re-arms on its own failures.
        runCatching {
            Store.init(context.applicationContext)
            Engine.tick(context, repost = repost)
        }
    }
}
