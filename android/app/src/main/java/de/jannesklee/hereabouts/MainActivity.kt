package de.jannesklee.hereabouts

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
import de.jannesklee.hereabouts.ui.HereaboutsTheme
import de.jannesklee.hereabouts.ui.HomeScreen
import de.jannesklee.hereabouts.ui.SetupScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as HereaboutsApp
        setContent {
            HereaboutsTheme { AppRoot(app) }
        }
    }

    override fun onResume() {
        super.onResume()
        // Sharing should be on but Android stopped it (or a restart of the
        // phone couldn't start it): the open app may start it again
        (application as HereaboutsApp).sharing.resumeIfWanted()
    }
}

/** Setup until there's a working login, then the home screen. */
@Composable
private fun AppRoot(app: HereaboutsApp) {
    val config by app.configStore.config.collectAsState()
    var switchingAccount by rememberSaveable { mutableStateOf(false) }
    val current = config

    if (current != null && current.isValid && !switchingAccount) {
        HomeScreen(app.sharing, current, onSwitchAccount = { switchingAccount = true })
    } else {
        val cancel = if (current?.isValid == true) {
            {
                app.login.cancel()
                switchingAccount = false
            }
        } else {
            null
        }
        BackHandler(enabled = cancel != null) { cancel?.invoke() }
        SetupScreen(
            login = app.login,
            initial = current,
            onCancel = cancel,
            onDone = { switchingAccount = false },
        )
    }
}
