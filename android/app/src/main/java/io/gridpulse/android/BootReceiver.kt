package io.gridpulse.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Resumes monitoring after a reboot, if the user had it switched on. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && Prefs(context).monitoring) {
            PowerMonitorService.start(context)
        }
    }
}
