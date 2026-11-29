package de.jannesklee.hereabouts.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import de.jannesklee.hereabouts.R
import de.jannesklee.hereabouts.sharing.Sharing

/**
 * Asks for what sharing needs, one step after the other, then runs the action
 * that needed it: location access, then (Android 13+) notifications, then
 * location "All the time" (Android 10+; from Android 11 on, Android shows its
 * settings page for that). Notifications are optional: without them Android
 * only hides the "Sharing your location…" notice.
 */
class SharingPermissionFlow internal constructor(private val context: Context) {
    enum class Problem { LOCATION, BACKGROUND }

    var problem by mutableStateOf<Problem?>(null)
        private set

    private var pending: (() -> Unit)? = null
    internal lateinit var locationLauncher: ActivityResultLauncher<Array<String>>
    internal lateinit var notificationLauncher: ActivityResultLauncher<String>
    internal lateinit var backgroundLauncher: ActivityResultLauncher<String>

    /** Runs [action] once everything is granted; shows a dialog if something was refused. */
    fun run(action: () -> Unit) {
        pending = action
        if (Sharing.hasLocation(context)) {
            askNotifications()
        } else {
            locationLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            )
        }
    }

    fun dismiss() {
        problem = null
    }

    // "Approximate" (coarse only) is enough to share, just less precise
    internal fun onLocationResult(result: Map<String, Boolean>) {
        if (result.values.any { it }) askNotifications() else fail(Problem.LOCATION)
    }

    internal fun onNotificationResult() = askBackground()

    internal fun onBackgroundResult(granted: Boolean) {
        if (granted) done() else fail(Problem.BACKGROUND)
    }

    private fun askNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !Sharing.granted(context, Manifest.permission.POST_NOTIFICATIONS)
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            askBackground()
        }
    }

    private fun askBackground() {
        if (Sharing.hasBackgroundLocation(context)) {
            done()
        } else {
            backgroundLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
    }

    private fun done() {
        val action = pending
        pending = null
        action?.invoke()
    }

    private fun fail(reason: Problem) {
        pending = null
        problem = reason
    }
}

@Composable
fun rememberSharingPermissionFlow(): SharingPermissionFlow {
    val context = LocalContext.current
    val flow = remember { SharingPermissionFlow(context.applicationContext) }
    flow.locationLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { flow.onLocationResult(it) }
    flow.notificationLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { flow.onNotificationResult() }
    flow.backgroundLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { flow.onBackgroundResult(it) }

    flow.problem?.let { problem ->
        val (title, text) = when (problem) {
            SharingPermissionFlow.Problem.LOCATION -> R.string.permission_needed_title to R.string.permission_needed_text
            SharingPermissionFlow.Problem.BACKGROUND -> R.string.background_needed_title to R.string.background_needed_text
        }
        AlertDialog(
            onDismissRequest = flow::dismiss,
            title = { Text(stringResource(title)) },
            text = { Text(stringResource(text)) },
            confirmButton = {
                // Once refused twice, Android no longer asks; only the settings help then
                TextButton(onClick = {
                    flow.dismiss()
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                    )
                }) { Text(stringResource(R.string.open_settings)) }
            },
            dismissButton = { TextButton(onClick = flow::dismiss) { Text(stringResource(R.string.cancel)) } },
        )
    }
    return flow
}
