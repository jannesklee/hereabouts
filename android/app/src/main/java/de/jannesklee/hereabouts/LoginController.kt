package de.jannesklee.hereabouts

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import de.jannesklee.hereabouts.data.AppConfig
import de.jannesklee.hereabouts.data.AuthMode
import de.jannesklee.hereabouts.data.ConfigStore
import de.jannesklee.hereabouts.net.AccountApi
import de.jannesklee.hereabouts.net.LoginFlow
import de.jannesklee.hereabouts.net.withScheme
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Logging in with a Nextcloud account, in the browser (Login Flow v2) or
 * with an app password typed in by hand. Lives as long as the app, not the
 * screen, so a login waiting for the browser survives the screen being
 * recreated (rotating the phone, coming back from the browser).
 */
class LoginController(
    private val app: Application,
    private val store: ConfigStore,
    private val scope: CoroutineScope,
) {
    sealed interface State {
        data object Idle : State

        /** Talking to the server; the button shows a spinner. */
        data object Busy : State

        /** The login page is open in the browser; asking the server every second. */
        data class Waiting(val loginUrl: String) : State

        /** Logged in and saved. The screen moves on and calls [acknowledgeDone]. */
        data object Done : State
    }

    private val state = MutableStateFlow<State>(State.Idle)
    private val error = MutableStateFlow<String?>(null)
    private var job: Job? = null

    val stateFlow: StateFlow<State> = state.asStateFlow()
    val errorFlow: StateFlow<String?> = error.asStateFlow()

    fun startBrowserLogin(serverInput: String) {
        if (state.value != State.Idle) return
        val server = withScheme(serverInput)
        error.value = null
        state.value = State.Busy
        job = scope.launch {
            val pending = try {
                LoginFlow.start(server)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Login flow start failed", e)
                fail(app.getString(R.string.error_no_nextcloud, server))
                return@launch
            }
            val startedAt = SystemClock.elapsedRealtime()
            state.value = State.Waiting(pending.loginUrl)
            openLoginPage(pending.loginUrl)
            while (true) {
                delay(POLL_INTERVAL_MS)
                if (SystemClock.elapsedRealtime() - startedAt > LoginFlow.TIMEOUT_MS) {
                    fail(app.getString(R.string.error_login_expired))
                    return@launch
                }
                val credentials = try {
                    LoginFlow.poll(pending)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Short network drops while the user is in the browser are expected
                    Log.w(TAG, "Login poll failed", e)
                    null
                }
                if (credentials != null) {
                    // The poll answer also names the server, built from the
                    // server's own settings (overwritehost etc.). The address
                    // the user typed is the one this phone just reached, so
                    // keep that.
                    finish(
                        AppConfig(AuthMode.NEXTCLOUD, server, credentials.loginName, credentials.appPassword),
                        R.string.error_no_hereabouts,
                    )
                    return@launch
                }
            }
        }
    }

    fun loginWithAppPassword(serverInput: String, username: String, appPassword: String) {
        if (state.value != State.Idle) return
        error.value = null
        state.value = State.Busy
        job = scope.launch {
            finish(
                AppConfig(AuthMode.NEXTCLOUD, withScheme(serverInput), username.trim(), appPassword.trim()),
                R.string.error_app_password,
            )
        }
    }

    fun openLoginPage(url: String) {
        try {
            app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No browser for the login page", e)
            error.value = app.getString(R.string.error_no_browser)
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        state.value = State.Idle
    }

    fun acknowledgeDone() {
        if (state.value == State.Done) state.value = State.Idle
    }

    fun clearError() {
        error.value = null
    }

    /** Checks the login by asking for the user's groups, then saves it. */
    private suspend fun finish(candidate: AppConfig, errorText: Int) {
        state.value = State.Busy
        if (AccountApi(candidate).fetchGroups() == null) {
            fail(app.getString(errorText))
            return
        }
        store.save(candidate)
        state.value = State.Done
    }

    private fun fail(message: String) {
        error.value = message
        state.value = State.Idle
    }

    private companion object {
        const val TAG = "Hereabouts"
        const val POLL_INTERVAL_MS = 1000L
    }
}
