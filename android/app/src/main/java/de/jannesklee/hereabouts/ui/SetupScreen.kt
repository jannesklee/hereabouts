package de.jannesklee.hereabouts.ui

import android.content.pm.ApplicationInfo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.jannesklee.hereabouts.LoginController
import de.jannesklee.hereabouts.LoginController.State
import de.jannesklee.hereabouts.R
import de.jannesklee.hereabouts.data.AppConfig
import de.jannesklee.hereabouts.data.AuthMode
import de.jannesklee.hereabouts.net.InviteLink
import de.jannesklee.hereabouts.net.parseInviteUrl
import kotlinx.coroutines.launch

/**
 * Connecting to a Nextcloud: through the browser login by default, or with an
 * app password typed in by hand for servers where the browser login doesn't
 * work. Or, without an account, joining a group as a guest with an invite
 * link (filled in when the app was opened from an invite).
 */
@Composable
fun SetupScreen(
    login: LoginController,
    initial: AppConfig?,
    pendingInvite: String?,
    onCancel: (() -> Unit)?,
    onDone: () -> Unit,
    onNotices: () -> Unit,
    /** Saves the guest setup; false if the invite didn't work. */
    onJoinAsGuest: suspend (invite: InviteLink, name: String, minutes: Int) -> Boolean,
) {
    val state by login.stateFlow.collectAsState()
    val error by login.errorFlow.collectAsState()
    val account = initial?.takeIf { it.mode == AuthMode.NEXTCLOUD }
    val scope = rememberCoroutineScope()

    var guest by rememberSaveable { mutableStateOf(pendingInvite != null) }
    var inviteLink by rememberSaveable { mutableStateOf(pendingInvite ?: "") }
    var guestName by rememberSaveable { mutableStateOf("") }
    var guestMinutes by rememberSaveable { mutableIntStateOf(60) }
    var guestBusy by remember { mutableStateOf(false) }
    var guestError by remember { mutableStateOf<Int?>(null) }

    // Opened from an invite (also while this screen is open): most likely a
    // guest, so show the guest form filled in. Logging in with an account
    // instead still works, and the invite is handled after that.
    LaunchedEffect(pendingInvite) {
        if (pendingInvite == null) return@LaunchedEffect
        guest = true
        inviteLink = pendingInvite
    }

    var server by rememberSaveable { mutableStateOf(account?.serverUrl ?: "") }
    var username by rememberSaveable { mutableStateOf(account?.username ?: "") }
    val appPassword = rememberTextFieldState()
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var manual by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state) {
        if (state == State.Done) {
            login.acknowledgeDone()
            onDone()
        }
    }

    val waiting = state as? State.Waiting
    val busy = state == State.Busy
    val canSubmit = server.isNotBlank() && (!manual || (username.isNotBlank() && appPassword.text.isNotBlank()))
    val debuggable = LocalContext.current.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (onCancel != null) {
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onNotices) { Text(stringResource(R.string.legal_notices)) }
            }
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                stringResource(if (guest) R.string.setup_subtitle_guest else R.string.setup_subtitle),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 24.dp),
            )

            if (waiting == null) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                    listOf(false to R.string.mode_account, true to R.string.mode_invite).forEachIndexed { i, (isGuest, label) ->
                        SegmentedButton(
                            selected = guest == isGuest,
                            onClick = { guest = isGuest },
                            shape = SegmentedButtonDefaults.itemShape(i, 2),
                            enabled = !busy && !guestBusy,
                            icon = {},
                        ) {
                            Text(stringResource(label))
                        }
                    }
                }
            }

            if (guest) {
                GuestForm(
                    inviteLink = inviteLink,
                    onInviteLinkChange = { inviteLink = it },
                    name = guestName,
                    onNameChange = { guestName = it },
                    minutes = guestMinutes,
                    onMinutesChange = { guestMinutes = it },
                    busy = guestBusy,
                    error = guestError?.let { stringResource(it) },
                    onJoin = {
                        val invite = parseInviteUrl(inviteLink)
                        if (invite == null) {
                            guestError = R.string.invalid_link_text
                        } else {
                            guestError = null
                            guestBusy = true
                            scope.launch {
                                val ok = onJoinAsGuest(invite, guestName.trim(), guestMinutes)
                                guestBusy = false
                                if (!ok) guestError = R.string.invite_failed_text
                            }
                        }
                    },
                )
                return@Column
            }

            OutlinedTextField(
                value = server,
                onValueChange = { server = it },
                label = { Text(stringResource(R.string.server_url)) },
                placeholder = { Text("https://cloud.example.com") },
                supportingText = { Text(stringResource(R.string.server_url_hint)) },
                singleLine = true,
                enabled = waiting == null && !busy,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    autoCorrectEnabled = false,
                    capitalization = KeyboardCapitalization.None,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            if (debuggable) {
                Text(
                    stringResource(R.string.dev_emulator_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            if (manual) {
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.username)) },
                    singleLine = true,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        capitalization = KeyboardCapitalization.None,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                )
                OutlinedSecureTextField(
                    state = appPassword,
                    label = { Text(stringResource(R.string.app_password)) },
                    supportingText = { Text(stringResource(R.string.app_password_hint)) },
                    enabled = !busy,
                    textObfuscationMode = if (showPassword) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
                    trailingIcon = {
                        TextButton(onClick = { showPassword = !showPassword }) {
                            Text(stringResource(if (showPassword) R.string.hide else R.string.show))
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }

            error?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }

            Spacer(Modifier.height(24.dp))
            if (waiting != null) {
                WaitingForBrowser(
                    onOpenAgain = { login.openLoginPage(waiting.loginUrl) },
                    onCancel = login::cancel,
                )
            } else {
                Button(
                    onClick = {
                        if (manual) {
                            login.loginWithAppPassword(server, username, appPassword.text.toString())
                        } else {
                            login.startBrowserLogin(server)
                        }
                    },
                    enabled = canSubmit && !busy,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(stringResource(if (manual) R.string.log_in else R.string.log_in_with_nextcloud))
                    }
                }
                TextButton(
                    onClick = {
                        login.clearError()
                        manual = !manual
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    Text(stringResource(if (manual) R.string.use_browser_instead else R.string.use_app_password_instead))
                }
            }
        }
    }
}

@Composable
private fun GuestForm(
    inviteLink: String,
    onInviteLinkChange: (String) -> Unit,
    name: String,
    onNameChange: (String) -> Unit,
    minutes: Int,
    onMinutesChange: (Int) -> Unit,
    busy: Boolean,
    error: String?,
    onJoin: () -> Unit,
) {
    OutlinedTextField(
        value = inviteLink,
        onValueChange = onInviteLinkChange,
        label = { Text(stringResource(R.string.invite_link)) },
        placeholder = { Text("https://cloud.example.com/apps/hereabouts/join/…") },
        supportingText = { Text(stringResource(R.string.invite_link_hint)) },
        singleLine = true,
        enabled = !busy,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Uri,
            autoCorrectEnabled = false,
            capitalization = KeyboardCapitalization.None,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = name,
        onValueChange = onNameChange,
        label = { Text(stringResource(R.string.guest_name)) },
        supportingText = { Text(stringResource(R.string.guest_name_hint)) },
        singleLine = true,
        enabled = !busy,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
    Text(
        stringResource(R.string.share_for),
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
    )
    DurationPicker(minutes, onSelect = onMinutesChange)
    error?.let {
        Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 16.dp))
    }
    Spacer(Modifier.height(24.dp))
    Button(
        onClick = onJoin,
        enabled = inviteLink.isNotBlank() && name.isNotBlank() && !busy,
        modifier = Modifier.fillMaxWidth().height(56.dp),
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.dp,
            )
        } else {
            Text(stringResource(R.string.join_and_share))
        }
    }
}

@Composable
private fun WaitingForBrowser(onOpenAgain: () -> Unit, onCancel: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(20.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator()
            Text(
                stringResource(R.string.waiting_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 16.dp),
            )
            Text(
                stringResource(R.string.waiting_text),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                TextButton(onClick = onOpenAgain) { Text(stringResource(R.string.open_login_again)) }
                TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
            }
        }
    }
}
