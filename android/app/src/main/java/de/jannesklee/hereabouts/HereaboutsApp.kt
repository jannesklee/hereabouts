package de.jannesklee.hereabouts

import android.app.Application
import de.jannesklee.hereabouts.data.ConfigStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Holds what the screens and (later) the background sharing service share. */
class HereaboutsApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val configStore by lazy { ConfigStore(this) }
    val login by lazy { LoginController(this, configStore, scope) }
}
