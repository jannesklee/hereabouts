package de.jannesklee.hereabouts

import android.app.Application
import de.jannesklee.hereabouts.data.ConfigStore
import de.jannesklee.hereabouts.data.NicknameStore
import de.jannesklee.hereabouts.sharing.Sharing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow

/** Holds what the screens and the background sharing service share. */
class HereaboutsApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val configStore by lazy { ConfigStore(this) }
    val login by lazy { LoginController(this, configStore, scope) }
    val sharing by lazy { Sharing(this) }
    val nicknames by lazy { NicknameStore(this) }

    /**
     * Invite link the app was opened with (the web invite page's "Open in the
     * Hereabouts app"), until a screen has dealt with it. Setup only fills it
     * into the guest form and leaves it here, so it's still handled after
     * logging in with an account.
     */
    val pendingInvite = MutableStateFlow<String?>(null)
}
