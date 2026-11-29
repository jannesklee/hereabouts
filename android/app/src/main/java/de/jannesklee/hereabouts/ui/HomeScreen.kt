package de.jannesklee.hereabouts.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.jannesklee.hereabouts.R
import de.jannesklee.hereabouts.data.AppConfig
import de.jannesklee.hereabouts.net.AccountApi
import de.jannesklee.hereabouts.net.Group

/**
 * Milestone 1 stand-in for the home screen: shows that the login works by
 * listing the user's groups. Sharing, the map and group settings come in
 * milestones 2 and 3.
 */
@Composable
fun HomeScreen(config: AppConfig, onSwitchAccount: () -> Unit) {
    var groups by remember { mutableStateOf<List<Group>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(config, attempt) {
        failed = false
        groups = null
        val result = AccountApi(config).fetchGroups()
        if (result == null) failed = true else groups = result
    }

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
                modifier = Modifier.padding(top = 4.dp, bottom = 24.dp),
            )

            Text(stringResource(R.string.groups), style = MaterialTheme.typography.titleMedium)
            val loaded = groups
            when {
                failed -> {
                    Text(stringResource(R.string.server_unreachable), modifier = Modifier.padding(top = 8.dp))
                    TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.retry)) }
                }
                loaded == null -> Text(stringResource(R.string.loading), modifier = Modifier.padding(top = 8.dp))
                else -> {
                    Text(
                        pluralStringResource(R.plurals.group_count, loaded.size, loaded.size),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                    )
                    loaded.forEach { Text("• ${it.name}", modifier = Modifier.padding(vertical = 2.dp)) }
                }
            }

            OutlinedButton(
                onClick = onSwitchAccount,
                modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
            ) {
                Text(stringResource(R.string.switch_account))
            }
        }
    }
}
