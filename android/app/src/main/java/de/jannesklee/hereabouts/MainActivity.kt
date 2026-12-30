package de.jannesklee.hereabouts

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import de.jannesklee.hereabouts.data.AppConfig
import de.jannesklee.hereabouts.data.AuthMode
import de.jannesklee.hereabouts.data.GuestLink
import de.jannesklee.hereabouts.net.GuestApi
import de.jannesklee.hereabouts.net.inviteFromAppLink
import de.jannesklee.hereabouts.net.parseInviteUrl
import de.jannesklee.hereabouts.sharing.Sharing
import de.jannesklee.hereabouts.ui.GuestHomeScreen
import de.jannesklee.hereabouts.ui.HereaboutsTheme
import de.jannesklee.hereabouts.ui.HomeScreen
import de.jannesklee.hereabouts.ui.LegalNoticesScreen
import de.jannesklee.hereabouts.ui.SetupScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as HereaboutsApp
        // Not again when the activity is recreated (e.g. turning the phone)
        if (savedInstanceState == null) takeInvite(intent)
        setContent {
            HereaboutsTheme { AppRoot(app) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeInvite(intent)
    }

    private fun takeInvite(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        inviteFromAppLink(intent.dataString)?.let { (application as HereaboutsApp).pendingInvite.value = it }
    }

    override fun onResume() {
        super.onResume()
        // Sharing should be on but Android stopped it (or a restart of the
        // phone couldn't start it): the open app may start it again
        (application as HereaboutsApp).sharing.resumeIfWanted()
    }
}

/** Setup until there's a working login (or guest link), then the home screen. */
@Composable
private fun AppRoot(app: HereaboutsApp) {
    val config by app.configStore.config.collectAsState()
    val pendingInvite by app.pendingInvite.collectAsState()
    var switchingAccount by rememberSaveable { mutableStateOf(false) }
    // Sharing pauses while the setup is open; going back without a new setup resumes it
    var resumeOnCancel by rememberSaveable { mutableStateOf(false) }
    val openSetup = {
        resumeOnCancel = app.sharing.runningFlow.value
        app.sharing.stop()
        switchingAccount = true
    }
    // Set after joining as a guest in the setup: the home screen starts sharing
    var startGuestSharing by rememberSaveable { mutableStateOf(false) }
    var noticesOpen by rememberSaveable { mutableStateOf(false) }
    val current = config

    if (noticesOpen) {
        LegalNoticesScreen(onBack = { noticesOpen = false })
    } else if (current != null && current.isValid && !switchingAccount) {
        when (current.mode) {
            AuthMode.NEXTCLOUD -> HomeScreen(app, current, onSwitchAccount = openSetup, onNotices = { noticesOpen = true })
            AuthMode.GUEST -> GuestHomeScreen(
                app,
                current,
                startSharing = startGuestSharing,
                onSharingStarted = { startGuestSharing = false },
                onChangeSetup = openSetup,
                onNotices = { noticesOpen = true },
            )
        }
    } else {
        val cancel = if (current?.isValid == true) {
            {
                app.login.cancel()
                switchingAccount = false
                if (resumeOnCancel && Sharing.canShare(app)) app.sharing.start()
                resumeOnCancel = false
            }
        } else {
            null
        }
        BackHandler(enabled = cancel != null) { cancel?.invoke() }
        SetupScreen(
            login = app.login,
            initial = current,
            pendingInvite = pendingInvite,
            onCancel = cancel,
            onDone = {
                switchingAccount = false
                resumeOnCancel = false
            },
            onNotices = { noticesOpen = true },
            onJoinAsGuest = { invite, name, minutes ->
                val info = GuestApi.fetchGroupInfo(invite.server, invite.token)
                if (info != null) {
                    // Replaces an account: one mode at a time
                    app.configStore.save(
                        AppConfig(
                            mode = AuthMode.GUEST,
                            serverUrl = invite.server,
                            guestLinks = listOf(
                                GuestLink(
                                    token = invite.token,
                                    server = invite.server,
                                    name = name,
                                    groupName = info.name,
                                    duration = minutes,
                                    enabled = true,
                                ),
                            ),
                        ),
                    )
                    // This invite is done; another one would still be handled
                    if (pendingInvite?.let { parseInviteUrl(it)?.token } == invite.token) app.pendingInvite.value = null
                    startGuestSharing = true
                    switchingAccount = false
                    resumeOnCancel = false
                }
                info != null
            },
        )
    }
}
