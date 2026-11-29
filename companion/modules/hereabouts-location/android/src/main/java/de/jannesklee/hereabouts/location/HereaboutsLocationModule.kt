package de.jannesklee.hereabouts.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import expo.modules.interfaces.taskManager.TaskManagerInterface
import expo.modules.kotlin.exception.CodedException
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition

/**
 * Background location for Hereabouts on Android, without Google Play services.
 *
 * expo-location gets background locations only from Google Play services
 * (com.google.android.gms:play-services-location, always included, also in
 * SDK 58). F-Droid doesn't allow that library, and on phones without Google
 * services (LineageOS, GrapheneOS, /e/OS) sharing wouldn't work. So on Android
 * expo-location is left out of autolinking (package.json) and this module
 * takes its place: the locations come from Android's own LocationManager
 * (LocationManagerTaskConsumer), which every phone has.
 *
 * The calls and the task data ({ locations: [...] }) are the same as
 * expo-location's, so src/locationTask.ts keeps its TaskManager.defineTask().
 * expo-task-manager (no Google code) still runs that JS task, also when the
 * app was closed.
 */
class HereaboutsLocationModule : Module() {
  private val taskManager: TaskManagerInterface by lazy {
    appContext.legacyModule<TaskManagerInterface>() ?: throw TaskManagerMissingException()
  }

  private val context: Context
    get() = appContext.reactContext ?: throw ContextMissingException()

  override fun definition() = ModuleDefinition {
    Name("HereaboutsLocation")

    // options: timeInterval (ms), distanceInterval (m), and foregroundService
    // { notificationTitle, notificationBody, notificationColor }
    AsyncFunction("startLocationUpdatesAsync") { taskName: String, options: Map<String, Any?> ->
      if (!hasLocationPermission()) {
        throw NoLocationPermissionException()
      }
      taskManager.registerTask(taskName, LocationManagerTaskConsumer::class.java, options.toMutableMap())
    }

    AsyncFunction("stopLocationUpdatesAsync") { taskName: String ->
      taskManager.unregisterTask(taskName, LocationManagerTaskConsumer::class.java)
    }

    AsyncFunction("hasStartedLocationUpdatesAsync") { taskName: String ->
      taskManager.taskHasConsumerOfClass(taskName, LocationManagerTaskConsumer::class.java)
    }
  }

  private fun hasLocationPermission(): Boolean =
    listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
      .any { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
}

private class TaskManagerMissingException : CodedException("expo-task-manager isn't available")

private class ContextMissingException : CodedException("The React context isn't available")

private class NoLocationPermissionException : CodedException("Location permission is missing")
