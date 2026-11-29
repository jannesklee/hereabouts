package de.jannesklee.hereabouts.sharing

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import de.jannesklee.hereabouts.HereaboutsApp

/**
 * Turns sharing back on after the phone restarted or the app was updated
 * (an update stops the running service). Both are moments in which Android
 * allows starting a location service from the background.
 */
class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED ->
                (context.applicationContext as HereaboutsApp).sharing.resumeIfWanted()
        }
    }
}
