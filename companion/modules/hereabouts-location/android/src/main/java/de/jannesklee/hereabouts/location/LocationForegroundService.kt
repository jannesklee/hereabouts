// Based on LocationTaskService.kt from expo-location 55.1.13, MIT licence,
// Copyright (c) 2015-present 650 Industries, Inc. (aka Expo), see LICENSE-expo
// in this module. Changes: started with its notification texts in the intent
// instead of being bound, and calls startForeground() itself, with the
// "location" type (Android 10 and newer).
package de.jannesklee.hereabouts.location

import android.annotation.TargetApi
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.os.Build
import android.os.IBinder
import android.util.Log

/**
 * Keeps the app running while it shares the location, with the "Sharing your
 * location…" notification. Without it, Android delivers background locations
 * only a few times an hour.
 */
class LocationForegroundService : Service() {
  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    try {
      val notification = buildNotification(intent)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
      } else {
        startForeground(NOTIFICATION_ID, notification)
      }
    } catch (e: Exception) {
      // Refused, e.g. on Android 12 and newer while the app is in the background
      Log.w(TAG, "Couldn't run as a foreground service", e)
      stopSelf()
      return START_NOT_STICKY
    }
    return START_REDELIVER_INTENT
  }

  private fun buildNotification(intent: Intent?): Notification {
    val title = intent?.getStringExtra(EXTRA_TITLE) ?: applicationInfo.loadLabel(packageManager).toString()
    val body = intent?.getStringExtra(EXTRA_BODY)
    val color = intent?.getStringExtra(EXTRA_COLOR)?.let { runCatching { Color.parseColor(it) }.getOrNull() }

    val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      createChannel()
      Notification.Builder(this, CHANNEL_ID)
    } else {
      @Suppress("DEPRECATION")
      Notification.Builder(this)
    }
    builder
      .setContentTitle(title)
      .setSmallIcon(applicationInfo.icon)
      .setCategory(Notification.CATEGORY_SERVICE)
      .setOngoing(true)
    body?.let { builder.setContentText(it) }
    if (color != null) {
      builder.setColor(color)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) builder.setColorized(true)
    }

    // Tapping the notification opens the app
    packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
      launch.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
      val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
      builder.setContentIntent(PendingIntent.getActivity(this, 0, launch, flags))
    }
    return builder.build()
  }

  @TargetApi(Build.VERSION_CODES.O)
  private fun createChannel() {
    val manager = getSystemService(NotificationManager::class.java) ?: return
    if (manager.getNotificationChannel(CHANNEL_ID) != null) return
    val channel = NotificationChannel(CHANNEL_ID, "Location sharing", NotificationManager.IMPORTANCE_LOW)
    channel.description = "Shown while Hereabouts shares your location"
    manager.createNotificationChannel(channel)
  }

  companion object {
    private const val TAG = "HereaboutsLocation"
    private const val NOTIFICATION_ID = 481756
    private const val CHANNEL_ID = "location-sharing"
    const val EXTRA_TITLE = "notificationTitle"
    const val EXTRA_BODY = "notificationBody"
    const val EXTRA_COLOR = "notificationColor"
  }
}
