// Based on LocationTaskConsumer.kt from expo-location 55.1.13, MIT licence,
// Copyright (c) 2015-present 650 Industries, Inc. (aka Expo), see LICENSE-expo
// in this module. Changes: the locations come from Android's LocationManager
// instead of Google Play services' FusedLocationProviderClient; no deferred
// batching (Hereabouts never used it); the foreground service is started
// with its texts in the intent instead of being bound; high accuracy on
// Android 12+ (GPS), also without Google services.
package de.jannesklee.hereabouts.location

import android.app.PendingIntent
import android.app.job.JobParameters
import android.app.job.JobService
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.location.LocationRequest
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.util.Log
import expo.modules.interfaces.taskManager.TaskConsumer
import expo.modules.interfaces.taskManager.TaskConsumerInterface
import expo.modules.interfaces.taskManager.TaskExecutionCallback
import expo.modules.interfaces.taskManager.TaskInterface
import expo.modules.interfaces.taskManager.TaskManagerUtilsInterface

/**
 * Feeds a JS task (expo-task-manager) with locations from Android's own
 * LocationManager.
 *
 * LocationManager delivers each location as a broadcast to expo-task-manager's
 * PendingIntent, the same way Google's fused provider did for expo-location.
 * That also works while the app is closed: the broadcast starts the app's
 * process, expo-task-manager restores the task, and didReceiveBroadcast()
 * schedules the JS task with the location.
 */
class LocationManagerTaskConsumer(context: Context, taskManagerUtils: TaskManagerUtilsInterface?) :
  TaskConsumer(context, taskManagerUtils),
  TaskConsumerInterface {

  private var task: TaskInterface? = null
  private var pendingIntent: PendingIntent? = null
  private var lastLocation: Location? = null

  private val locationManager: LocationManager?
    get() = context?.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

  override fun taskType(): String = "location"

  override fun didRegister(task: TaskInterface) {
    this.task = task
    startLocationUpdates()
    startForegroundService()
  }

  override fun didUnregister() {
    stopLocationUpdates()
    stopForegroundService()
    task = null
    pendingIntent = null
    lastLocation = null
  }

  override fun setOptions(options: Map<String, Any>) {
    super.setOptions(options)
    stopLocationUpdates()
    startLocationUpdates()
    startForegroundService()
  }

  override fun didReceiveBroadcast(intent: Intent) {
    val task = task ?: return
    // The same broadcast also arrives, without a location, when a location
    // provider is switched on or off
    val location = locationFrom(intent) ?: return
    if (!isBetter(location, lastLocation)) return
    lastLocation = location
    val context = context?.applicationContext ?: return
    taskManagerUtils.scheduleJob(context, task, listOf(toBundle(location)))
  }

  override fun didExecuteJob(jobService: JobService, params: JobParameters): Boolean {
    val locations = ArrayList<Bundle>()
    for (persistable in taskManagerUtils.extractDataFromJobParams(params)) {
      if (persistable == null) continue
      val location = Bundle()
      location.putAll(persistable)
      persistable.getPersistableBundle("coords")?.let { coords ->
        location.putBundle("coords", Bundle().apply { putAll(coords) })
      }
      locations.add(location)
    }

    val task = task
    if (locations.isEmpty() || task == null) {
      jobService.jobFinished(params, false)
      return true
    }
    val data = Bundle().apply { putParcelableArrayList("locations", locations) }
    task.execute(data, null, TaskExecutionCallback { jobService.jobFinished(params, false) })
    // The job runs on asynchronously until the callback above calls jobFinished()
    return true
  }

  private fun startLocationUpdates() {
    val context = context ?: return
    val manager = locationManager ?: return
    val task = task ?: return
    val interval = (task.options["timeInterval"] as? Number)?.toLong() ?: DEFAULT_INTERVAL_MS
    val distance = (task.options["distanceInterval"] as? Number)?.toFloat() ?: 0f
    val intent = taskManagerUtils.createTaskIntent(context, task)
    pendingIntent = intent

    val providers = providersFor(manager)
    if (providers.isEmpty()) {
      Log.w(TAG, "This device has no location provider")
      return
    }
    for (provider in providers) {
      try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          // High accuracy: the older call below asks for "balanced", with
          // which the fused provider leaves GPS off and uses network location
          // only. Phones without Google services often have no network
          // location, so they'd get nothing.
          val request = LocationRequest.Builder(interval)
            .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY)
            .setMinUpdateDistanceMeters(distance)
            .build()
          manager.requestLocationUpdates(provider, request, intent)
        } else {
          manager.requestLocationUpdates(provider, interval, distance, intent)
        }
      } catch (e: SecurityException) {
        Log.w(TAG, "Location permission is missing", e)
      } catch (e: IllegalArgumentException) {
        Log.w(TAG, "Location provider $provider isn't available", e)
      }
    }
  }

  private fun stopLocationUpdates() {
    val context = context ?: return
    val intent = pendingIntent ?: task?.let { taskManagerUtils.createTaskIntent(context, it) } ?: return
    locationManager?.removeUpdates(intent)
    intent.cancel()
  }

  /**
   * Android 12 and newer have a fused provider of their own (part of Android,
   * not of Google Play services) that combines GPS and network location.
   * Older versions get GPS and network location side by side.
   */
  private fun providersFor(manager: LocationManager): List<String> {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && manager.hasProvider(LocationManager.FUSED_PROVIDER)) {
      return listOf(LocationManager.FUSED_PROVIDER)
    }
    val available = manager.allProviders
    return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter { it in available }
  }

  /**
   * Drops repeated and out-of-order fixes. With GPS and network location side
   * by side (Android 11 and older), also drops a fix from the other provider
   * that is less accurate than a recent one, so a rough network position
   * doesn't replace a good GPS position.
   */
  private fun isBetter(location: Location, previous: Location?): Boolean {
    if (previous == null) return true
    if (location.time <= previous.time) return false
    if (location.provider == previous.provider) return true
    if (location.time - previous.time > PREFER_ACCURATE_FOR_MS) return true
    return !location.hasAccuracy() || !previous.hasAccuracy() || location.accuracy <= previous.accuracy
  }

  private fun locationFrom(intent: Intent): Location? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      intent.getParcelableExtra(LocationManager.KEY_LOCATION_CHANGED, Location::class.java)
    } else {
      @Suppress("DEPRECATION")
      intent.getParcelableExtra(LocationManager.KEY_LOCATION_CHANGED)
    }

  /**
   * Same shape as expo-location's LocationObject. Values the provider doesn't
   * have (e.g. altitude from network location) are left out, so they arrive
   * as undefined instead of 0.
   */
  private fun toBundle(location: Location): PersistableBundle {
    val coords = PersistableBundle().apply {
      putDouble("latitude", location.latitude)
      putDouble("longitude", location.longitude)
      if (location.hasAltitude()) putDouble("altitude", location.altitude)
      if (location.hasAccuracy()) putDouble("accuracy", location.accuracy.toDouble())
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && location.hasVerticalAccuracy()) {
        putDouble("altitudeAccuracy", location.verticalAccuracyMeters.toDouble())
      }
      if (location.hasBearing()) putDouble("heading", location.bearing.toDouble())
      if (location.hasSpeed()) putDouble("speed", location.speed.toDouble())
    }
    return PersistableBundle().apply {
      putPersistableBundle("coords", coords)
      putDouble("timestamp", location.time.toDouble())
      putBoolean("mocked", isMock(location))
    }
  }

  private fun isMock(location: Location): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      location.isMock
    } else {
      @Suppress("DEPRECATION")
      location.isFromMockProvider
    }

  private fun startForegroundService() {
    val context = context ?: return
    val options = task?.options?.get(FOREGROUND_SERVICE_KEY) as? Map<*, *> ?: return
    val intent = Intent(context, LocationForegroundService::class.java).apply {
      putExtra(LocationForegroundService.EXTRA_TITLE, options["notificationTitle"] as? String)
      putExtra(LocationForegroundService.EXTRA_BODY, options["notificationBody"] as? String)
      putExtra(LocationForegroundService.EXTRA_COLOR, options["notificationColor"] as? String)
    }
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    } catch (e: Exception) {
      // Android 12 and newer refuse this while the app is in the background,
      // e.g. when a location broadcast restarted the closed app. Locations
      // still arrive, only less often, until the app is opened again.
      Log.w(TAG, "Couldn't start the foreground service", e)
    }
  }

  private fun stopForegroundService() {
    val context = context ?: return
    context.stopService(Intent(context, LocationForegroundService::class.java))
  }

  companion object {
    private const val TAG = "HereaboutsLocation"
    private const val FOREGROUND_SERVICE_KEY = "foregroundService"
    private const val DEFAULT_INTERVAL_MS = 5000L
    private const val PREFER_ACCURATE_FOR_MS = 30_000L
  }
}
