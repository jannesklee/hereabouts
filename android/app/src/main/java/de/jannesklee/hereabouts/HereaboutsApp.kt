package de.jannesklee.hereabouts

import android.app.Application
import de.jannesklee.hereabouts.data.ConfigStore
import de.jannesklee.hereabouts.sharing.Sharing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Holds what the screens and the background sharing service share. */
class HereaboutsApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val configStore by lazy { ConfigStore(this) }
    val login by lazy { LoginController(this, configStore, scope) }
    val sharing by lazy { Sharing(this) }
}
