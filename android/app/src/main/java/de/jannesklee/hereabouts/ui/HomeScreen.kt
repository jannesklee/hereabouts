package de.jannesklee.hereabouts.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.jannesklee.hereabouts.R
import de.jannesklee.hereabouts.data.AppConfig
import de.jannesklee.hereabouts.net.AccountApi
import de.jannesklee.hereabouts.net.Group
import de.jannesklee.hereabouts.sharing.Sharing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/**
 * Stand-in for the home screen until milestone 3: sharing status, and per
 * group the "Share my location here" switch.
 *
 * As in the React Native app there's no separate on/off switch: sharing turns
 * on when you make yourself visible in a group, and off when you're visible
 * in none any more.
 */
@Composable
fun HomeScreen(sharing: Sharing, config: AppConfig, onSwitchAccount: () -> Unit) {
    val scope = rememberCoroutineScope()
    val api = remember(config) { AccountApi(config) }
    val running by sharing.runningFlow.collectAsState()
    val status by sharing.statusFlow.collectAsState()
    val permissions = rememberSharingPermissionFlow()

    var groups by remember { mutableStateOf<List<Group>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var busyGroup by remember { mutableStateOf<Int?>(null) }
    var confirmSwitch by remember { mutableStateOf(false) }

    // Reload every 15 seconds, as the React Native app does
    LaunchedEffect(config, attempt) {
        while (true) {
            val result = api.fetchGroups()
            failed = result == null && groups == null
            if (result != null) groups = result
            delay(15_000)
        }
    }

    suspend fun applyVisibility(group: Group, visible: Boolean) {
        busyGroup = group.id
        val ok = api.setGroupVisibility(group.id, visible)
        busyGroup = null
        if (!ok) return
        val updated = groups.orEmpty().map { if (it.id == group.id) it.copy(visible = visible) else it }
        groups = updated
        if (!visible && updated.none { it.visible }) sharing.stop()
    }

    fun setVisible(group: Group, visible: Boolean) {
        if (visible) {
            permissions.run {
                if (!running) sharing.start()
                scope.launch { applyVisibility(group, true) }
            }
        } else {
            scope.launch { applyVisibility(group, false) }
        }
    }

    val visibleSomewhere = groups.orEmpty().any { it.visible }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
        ) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                stringResource(R.string.logged_in_as, config.username, config.serverUrl),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            )

            SharingStatusCard(
                running = running,
                status = status,
                visibleSomewhere = visibleSomewhere,
                onStart = { permissions.run { sharing.start() } },
            )

            Text(
                stringResource(R.string.groups),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 24.dp, bottom = 8.dp),
            )
            val loaded = groups
            when {
                failed -> {
                    Text(stringResource(R.string.server_unreachable))
                    TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.retry)) }
                }
                loaded == null -> Text(stringResource(R.string.loading))
                else -> loaded.forEach { group ->
                    GroupRow(
                        group = group,
                        busy = busyGroup == group.id,
                        onVisibleChange = { setVisible(group, it) },
                    )
                }
            }

            OutlinedButton(
                onClick = { if (running) confirmSwitch = true else onSwitchAccount() },
                modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
            ) {
                Text(stringResource(R.string.switch_account))
            }
        }
    }

    if (confirmSwitch) {
        AlertDialog(
            onDismissRequest = { confirmSwitch = false },
            title = { Text(stringResource(R.string.switch_account)) },
            text = { Text(stringResource(R.string.switch_account_stops_sharing)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmSwitch = false
                    sharing.stop()
                    onSwitchAccount()
                }) { Text(stringResource(R.string.continue_)) }
            },
            dismissButton = { TextButton(onClick = { confirmSwitch = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun SharingStatusCard(
    running: Boolean,
    status: Sharing.Status,
    visibleSomewhere: Boolean,
    onStart: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(if (running) Color(0xFF16A34A) else Color(0xFF9CA3AF)),
                )
                Text(
                    stringResource(if (running) R.string.sharing_on else R.string.sharing_off),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
            val detail = when {
                !running && visibleSomewhere -> stringResource(R.string.sharing_off_but_visible)
                !running -> stringResource(R.string.sharing_off_hint)
                status.lastError == 0 -> stringResource(R.string.sharing_error_offline)
                status.lastError != null -> stringResource(R.string.sharing_error_http, status.lastError)
                status.lastSentAt != null -> stringResource(
                    R.string.sharing_last_sent,
                    DateFormat.getTimeInstance(DateFormat.MEDIUM).format(Date(status.lastSentAt)),
                )
                else -> stringResource(R.string.sharing_waiting)
            }
            Text(
                detail,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, start = 24.dp),
            )
            if (!running && visibleSomewhere) {
                Button(onClick = onStart, modifier = Modifier.padding(top = 12.dp, start = 24.dp)) {
                    Text(stringResource(R.string.start_sharing))
                }
            }
        }
    }
}

@Composable
private fun GroupRow(group: Group, busy: Boolean, onVisibleChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(group.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.share_here),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = group.visible, onCheckedChange = onVisibleChange, enabled = !busy)
    }
}
