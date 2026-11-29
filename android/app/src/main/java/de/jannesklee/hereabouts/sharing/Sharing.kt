package de.jannesklee.hereabouts.sharing

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import de.jannesklee.hereabouts.HereaboutsApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the phone shares its location, and how the last send went.
 *
 * "Wanted" is stored, so sharing comes back after a restart of the phone, an
 * app update, or when Android stopped the service: [resumeIfWanted] runs at
 * boot, after updates and whenever the app is opened.
 */
class Sharing(private val app: Application) {
    /** How the latest attempt to send a position went. */
    data class Status(
        /** Wall-clock time of the last position the server accepted. */
        val lastSentAt: Long? = null,
        /** HTTP status of the last failed attempt (0 = no connection), null if it worked. */
        val lastError: Int? = null,
    )

    private val prefs = app.getSharedPreferences("sharing", Context.MODE_PRIVATE)
    private val running = MutableStateFlow(false)
    private val status = MutableStateFlow(Status())

    /** True while the sharing service runs. */
    val runningFlow: StateFlow<Boolean> = running.asStateFlow()
    val statusFlow: StateFlow<Status> = status.asStateFlow()

    val wanted: Boolean
        get() = prefs.getBoolean(KEY_WANTED, false)

    /** Starts sharing. The caller has asked for the permissions (see [canShare]). */
    fun start() {
        prefs.edit().putBoolean(KEY_WANTED, true).apply()
        startService()
    }

    fun stop() {
        prefs.edit().putBoolean(KEY_WANTED, false).apply()
        app.stopService(Intent(app, SharingService::class.java))
        running.value = false
        status.value = Status()
    }

    /** Starts the service again if sharing should be on but the service isn't running. */
    fun resumeIfWanted() {
        if (wanted && !running.value && canShare(app)) startService()
    }

    internal fun setRunning(value: Boolean) {
        running.value = value
    }

    internal fun reportSend(httpStatus: Int) {
        status.value = if (httpStatus in 200..299) {
            Status(lastSentAt = System.currentTimeMillis())
        } else {
            status.value.copy(lastError = httpStatus)
        }
    }

    private fun startService() {
        val config = (app as HereaboutsApp).configStore.config.value
        if (config?.isValid != true) return
        try {
            app.startForegroundService(Intent(app, SharingService::class.java))
        } catch (e: Exception) {
            // Android 12+ refuses this from the background, except in the
            // cases Android allows (boot, app update, the app being open)
            Log.w(TAG, "Couldn't start sharing", e)
        }
    }

    companion object {
        private const val TAG = "Hereabouts"
        private const val KEY_WANTED = "wanted"

        fun hasLocation(context: Context): Boolean =
            granted(context, Manifest.permission.ACCESS_FINE_LOCATION) ||
                granted(context, Manifest.permission.ACCESS_COARSE_LOCATION)

        /** "Allow all the time"; a permission of its own since Android 10. */
        fun hasBackgroundLocation(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                granted(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)

        /** Everything sharing needs; notifications are optional (Android 13+ only hides the notice). */
        fun canShare(context: Context): Boolean = hasLocation(context) && hasBackgroundLocation(context)

        fun granted(context: Context, permission: String): Boolean =
            context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    }
}
