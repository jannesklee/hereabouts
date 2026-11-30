package de.jannesklee.hereabouts.sharing

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import de.jannesklee.hereabouts.HereaboutsApp
import de.jannesklee.hereabouts.MainActivity
import de.jannesklee.hereabouts.R
import de.jannesklee.hereabouts.data.AuthMode
import de.jannesklee.hereabouts.data.EndReason
import de.jannesklee.hereabouts.data.GuestLink
import de.jannesklee.hereabouts.net.AccountApi
import de.jannesklee.hereabouts.net.GuestApi
import de.jannesklee.hereabouts.net.GuestSendResult
import de.jannesklee.hereabouts.net.Position
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Shares the phone's location while sharing is on: a foreground service of
 * type "location" with a "Sharing your location…" notification, which keeps
 * running when the app is closed or swiped away.
 *
 * Locations come from Android's own LocationManager, not from Google Play
 * services: on Android 12 and newer its "fused" provider (part of Android)
 * combines GPS and network location; older versions get GPS and network
 * location side by side.
 */
class SharingService : Service() {
    private val app: HereaboutsApp get() = application as HereaboutsApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Only the newest location waits; one send at a time. */
    private val toSend = Channel<Location>(Channel.CONFLATED)
    private var lastLocation: Location? = null
    private var lastAttempt = 0L
    private var started = false

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) = onLocation(location)

        // Android 10 and older call these and have no default for them
        override fun onProviderEnabled(provider: String) {}

        override fun onProviderDisabled(provider: String) {}

        @Deprecated("Still called by Android 10 and older")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!startInForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        val config = app.configStore.config.value
        if (config?.isValid != true || !app.sharing.wanted || !Sharing.hasLocation(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!started) {
            started = true
            requestLocationUpdates()
            scope.launch { sendLoop() }
            scope.launch { heartbeatLoop() }
        }
        app.sharing.setRunning(true)
        // If Android stops the service to free memory, it starts it again
        return START_STICKY
    }

    override fun onDestroy() {
        getSystemService(LocationManager::class.java)?.removeUpdates(listener)
        scope.cancel()
        app.sharing.setRunning(false)
        super.onDestroy()
    }

    private fun startInForeground(): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIFICATION_ID, notification())
        }
        true
    } catch (e: Exception) {
        // E.g. the location permission was taken away in the system settings
        Log.w(TAG, "Couldn't start as a foreground service", e)
        false
    }

    private fun requestLocationUpdates() {
        val manager = getSystemService(LocationManager::class.java) ?: return
        val providers = providers(manager)
        if (providers.isEmpty()) Log.w(TAG, "This phone has no location provider")
        for (provider in providers) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    // High accuracy: the older call below asks for "balanced",
                    // with which the fused provider leaves GPS off and uses
                    // network location only. Phones without Google services
                    // often have no network location, so they'd get nothing.
                    val request = LocationRequest.Builder(INTERVAL_MS)
                        .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY)
                        .build()
                    manager.requestLocationUpdates(provider, request, mainExecutor, listener)
                } else {
                    // GPS and network location are requested separately here
                    manager.requestLocationUpdates(provider, INTERVAL_MS, 0f, listener, Looper.getMainLooper())
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "Location permission is missing", e)
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Location provider $provider isn't available", e)
            }
        }
        // Start with the newest known position, if it's recent, instead of
        // waiting for the first fix
        val recent = providers
            .mapNotNull { provider ->
                try {
                    manager.getLastKnownLocation(provider)
                } catch (_: SecurityException) {
                    null
                }
            }
            .filter { System.currentTimeMillis() - it.time < RECENT_MS }
            .maxByOrNull { it.time }
        recent?.let(::onLocation)
    }

    private fun providers(manager: LocationManager): List<String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && manager.hasProvider(LocationManager.FUSED_PROVIDER)) {
            return listOf(LocationManager.FUSED_PROVIDER)
        }
        val available = manager.allProviders
        return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter { it in available }
    }

    private fun onLocation(location: Location) {
        if (!isBetter(location, lastLocation)) return
        lastLocation = location
        toSend.trySend(location)
    }

    private suspend fun sendLoop() {
        for (location in toSend) {
            lastAttempt = SystemClock.elapsedRealtime()
            val config = app.configStore.config.value ?: continue
            val position = location.toPosition()
            when (config.mode) {
                AuthMode.NEXTCLOUD -> app.sharing.reportSend(AccountApi(config).sendPosition(position))
                AuthMode.GUEST -> sendToGuestLinks(config.guestLinks.filter { it.enabled && it.ended == null }, position)
            }
        }
    }

    /**
     * One update per switched-on guest link, at the same time. Links the
     * server ended (owner removed this guest, group deleted) are switched
     * off and marked, instead of sending into them forever; sharing stops
     * when no link is left. A rejoin request ends once the server accepted
     * it, so a later removal isn't undone by accident.
     */
    private suspend fun sendToGuestLinks(links: List<GuestLink>, position: Position) {
        if (links.isEmpty()) return
        val results = coroutineScope {
            links.map { link -> async { link.token to GuestApi.sendPosition(link, position) } }.awaitAll()
        }.toMap()
        // The status line shows success if any group got the update
        val statuses = results.values.map { it.second }
        app.sharing.reportSend(statuses.firstOrNull { it in 200..299 } ?: statuses.last())

        val outcome = links.associate { (it.token to it.name) to results.getValue(it.token).first }
        val current = app.configStore.config.value?.guestLinks.orEmpty()
        if (applyGuestResults(current, outcome) == current) return
        val updated = app.configStore.update { it.copy(guestLinks = applyGuestResults(it.guestLinks, outcome)) }
        if (updated?.guestLinks?.none { it.enabled } != false) app.sharing.stop()
    }

    /**
     * Sends the last position again when no new one came for 30 seconds (no
     * GPS fix indoors, phone lying still), as the web app does. Without it
     * the server would show this person as inactive after 15 minutes.
     */
    private suspend fun heartbeatLoop() {
        while (true) {
            delay(HEARTBEAT_CHECK_MS)
            val last = lastLocation ?: continue
            if (SystemClock.elapsedRealtime() - lastAttempt >= HEARTBEAT_MS) toSend.trySend(last)
        }
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.channel_sharing), NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) },
        )
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(getColor(R.color.ic_launcher_background))
            // Android shows the app name above it already
            .setContentTitle(getString(R.string.sharing_notification))
            .setContentIntent(openApp)
            .setOngoing(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return builder.build()
    }

    private companion object {
        const val TAG = "Hereabouts"
        const val CHANNEL_ID = "sharing"
        const val NOTIFICATION_ID = 1
        const val INTERVAL_MS = 5_000L
        const val HEARTBEAT_MS = 30_000L
        const val HEARTBEAT_CHECK_MS = 5_000L
        const val RECENT_MS = 2 * 60_000L
    }
}

/**
 * Drops repeated and out-of-order fixes. With GPS and network location side
 * by side (Android 11 and older), also drops a fix from the other provider
 * that is less accurate than a recent one, so a rough network position
 * doesn't replace a good GPS position.
 */
internal fun isBetter(location: Location, previous: Location?): Boolean =
    previous == null || isBetterFix(location.fix(), previous.fix())

/** What [isBetter] looks at, without Android's Location class (for unit tests). */
internal data class Fix(val time: Long, val provider: String?, val accuracy: Float?)

internal fun isBetterFix(fix: Fix, previous: Fix): Boolean {
    if (fix.time <= previous.time) return false
    if (fix.provider == previous.provider) return true
    if (fix.time - previous.time > PREFER_ACCURATE_FOR_MS) return true
    return fix.accuracy == null || previous.accuracy == null || fix.accuracy <= previous.accuracy
}

private const val PREFER_ACCURATE_FOR_MS = 30_000L

private fun Location.fix() = Fix(time, provider, if (hasAccuracy()) accuracy else null)

private fun Location.toPosition() = Position(
    lat = latitude,
    lon = longitude,
    acc = if (hasAccuracy()) accuracy else null,
    alt = if (hasAltitude()) altitude else null,
    speed = if (hasSpeed()) speed else null,
    bearing = if (hasBearing()) bearing else null,
)

/**
 * What the server's answers to one round of guest updates change, keyed by
 * (invite token, guest name): links the server ended (owner removed this
 * guest, group deleted) are switched off and marked, and an accepted rejoin
 * is done. A link joined again under another name in the meantime is left
 * alone.
 */
internal fun applyGuestResults(links: List<GuestLink>, results: Map<Pair<String, String>, GuestSendResult>): List<GuestLink> =
    links.map { link ->
        when (results[link.token to link.name]) {
            GuestSendResult.REMOVED -> link.copy(enabled = false, ended = EndReason.REMOVED, rejoin = false)
            GuestSendResult.GONE -> link.copy(enabled = false, ended = EndReason.GONE, rejoin = false)
            GuestSendResult.OK -> if (link.rejoin) link.copy(rejoin = false) else link
            GuestSendResult.FAILED, null -> link
        }
    }
