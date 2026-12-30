package de.jannesklee.hereabouts.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import de.jannesklee.hereabouts.HereaboutsApp
import de.jannesklee.hereabouts.R
import de.jannesklee.hereabouts.data.AppConfig
import de.jannesklee.hereabouts.data.EndReason
import de.jannesklee.hereabouts.data.GuestLink
import de.jannesklee.hereabouts.net.GuestApi
import de.jannesklee.hereabouts.net.GuestPositions
import de.jannesklee.hereabouts.net.Member
import de.jannesklee.hereabouts.net.parseInviteUrl
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A guest link that's switched on and that the server hasn't ended. */
private val GuestLink.active: Boolean get() = enabled && ended == null

/**
 * Home screen without an account: the groups joined with invite links, each
 * with its own name, duration and switch, and the form to join one more.
 *
 * Guests see the others only while they share there themselves (the server
 * requires it), so a switched-off group has no map.
 */
@Composable
fun GuestHomeScreen(
    app: HereaboutsApp,
    config: AppConfig,
    /** Just joined in the setup: start sharing right away. */
    startSharing: Boolean,
    onSharingStarted: () -> Unit,
    onChangeSetup: () -> Unit,
    onNotices: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sharing = app.sharing
    val store = app.configStore
    val running by sharing.runningFlow.collectAsState()
    val status by sharing.statusFlow.collectAsState()
    val permissions = rememberSharingPermissionFlow()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val links = config.guestLinks

    val positions = remember { mutableStateMapOf<String, GuestPositions>() }
    var openToken by rememberSaveable { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var message by remember { mutableStateOf<Pair<String, String>?>(null) }
    var settingsDialog by remember { mutableStateOf(false) }

    var joinLink by rememberSaveable { mutableStateOf("") }
    var joinName by rememberSaveable { mutableStateOf("") }
    var joinMinutes by rememberSaveable { mutableIntStateOf(60) }
    var joining by remember { mutableStateOf(false) }
    val nameFocus = remember { FocusRequester() }

    fun failed(title: Int, text: Int = R.string.check_connection) {
        message = context.getString(title) to context.getString(text)
    }

    fun setLinks(change: (List<GuestLink>) -> List<GuestLink>) =
        store.update { it.copy(guestLinks = change(it.guestLinks)) }

    /** Stops sharing when no group is left to share to. */
    fun stopIfUnneeded(updated: AppConfig?) {
        if (updated?.guestLinks?.none { it.active } != false) sharing.stop()
    }

    LaunchedEffect(startSharing) {
        if (!startSharing) return@LaunchedEffect
        onSharingStarted()
        if (links.any { it.active }) permissions.run { if (!sharing.runningFlow.value) sharing.start() }
    }

    // Who is in each group, every 15 seconds while the list is on screen.
    // Only for switched-on links: the server shows the others only then.
    val linksKey = links.joinToString { "${it.server}|${it.token}|${it.name}|${it.enabled}|${it.ended}" }
    LaunchedEffect(linksKey, openToken == null) {
        if (openToken != null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val results = coroutineScope {
                    links.filter { it.active }.map { link -> async { link.token to GuestApi.fetchPositions(link) } }.awaitAll()
                }
                // A failed request keeps what the row showed before
                results.forEach { (token, result) -> if (result != GuestPositions.Failed) positions[token] = result }
                delay(15_000)
            }
        }
    }

    // Group names for links saved without one (the lookup failed when joining)
    val missingNames = links.filter { it.groupName == null }.map { it.token to it.server }
    LaunchedEffect(missingNames) {
        missingNames.forEach { (token, server) ->
            val info = GuestApi.fetchGroupInfo(server, token) ?: return@forEach
            setLinks { list -> list.map { if (it.token == token) it.copy(groupName = info.name) else it } }
        }
    }

    fun toggle(link: GuestLink, on: Boolean) {
        if (on) {
            permissions.run {
                setLinks { list -> list.map { if (it.token == link.token) it.copy(enabled = true) else it } }
                if (!sharing.runningFlow.value) sharing.start()
            }
        } else {
            scope.launch { GuestApi.stop(link) }
            positions.remove(link.token)
            stopIfUnneeded(setLinks { list -> list.map { if (it.token == link.token) it.copy(enabled = false) else it } })
        }
    }

    fun remove(link: GuestLink) {
        val drop = {
            if (link.ended == null) scope.launch { GuestApi.stop(link) }
            positions.remove(link.token)
            stopIfUnneeded(setLinks { list -> list.filter { it.token != link.token } })
        }
        // Already not sharing there: just take it off the list
        if (link.ended != null) return drop()
        confirm = Confirm(
            context.getString(R.string.leave_group),
            context.getString(R.string.guest_leave_text, link.groupName ?: context.getString(R.string.unnamed_group)),
            context.getString(R.string.leave),
            destructive = true,
        ) { drop() }
    }

    fun join() {
        val invite = parseInviteUrl(joinLink) ?: return failed(R.string.invalid_link, R.string.invalid_link_text)
        val name = joinName.trim()
        val existing = links.firstOrNull { it.token == invite.token }
        if (existing != null && existing.ended == null) return failed(R.string.already_joined, R.string.already_joined_text)
        joining = true
        scope.launch {
            val info = GuestApi.fetchGroupInfo(invite.server, invite.token)
            joining = false
            if (info == null) return@launch failed(R.string.invite_failed, R.string.invite_failed_text)
            permissions.run {
                val link = GuestLink(
                    token = invite.token,
                    server = invite.server,
                    name = name,
                    groupName = info.name,
                    duration = joinMinutes,
                    enabled = true,
                    // Joining again on purpose after the owner removed you,
                    // like the web join form: the server lets you back in
                    rejoin = existing?.ended == EndReason.REMOVED,
                )
                setLinks { list -> list.filter { it.token != invite.token } + link }
                if (!sharing.runningFlow.value) sharing.start()
                joinLink = ""
                joinName = ""
            }
        }
    }

    // Opened from an invite link: a group joined already opens its map,
    // otherwise the join form is filled in and waits for a name
    val pendingInvite by app.pendingInvite.collectAsState()
    LaunchedEffect(pendingInvite) {
        val link = pendingInvite ?: return@LaunchedEffect
        // Clearing it restarts this effect, so the rest runs on its own
        app.pendingInvite.value = null
        val invite = parseInviteUrl(link) ?: return@LaunchedEffect
        val existing = links.firstOrNull { it.token == invite.token && it.ended == null }
        if (existing != null) {
            openToken = existing.token
            return@LaunchedEffect
        }
        openToken = null
        joinLink = link
        scope.launch {
            // Once the list is back on screen
            delay(300)
            try {
                nameFocus.requestFocus()
            } catch (_: IllegalStateException) {
            }
        }
    }

    // Closes by itself when the server ends the link while it's open (and
    // stays closed if the guest joins that group again)
    val openLink = links.firstOrNull { it.token == openToken && it.ended == null }
    LaunchedEffect(openLink == null) {
        if (openLink == null) openToken = null
    }
    if (openLink != null) {
        GuestMap(openLink, onBack = { openToken = null })
    } else {
        Scaffold(topBar = { Header(onAccount = { settingsDialog = true }, onNotices = onNotices) }) { padding ->
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                SharingStatusCard(
                    running = running,
                    status = status,
                    needed = links.any { it.active },
                    offHint = stringResource(R.string.sharing_off_hint_guest),
                    neededHint = stringResource(R.string.sharing_off_but_on_guest),
                    onStart = { permissions.run { sharing.start() } },
                )
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SectionLabel(stringResource(R.string.groups))
                        Note(stringResource(R.string.guest_groups_note))
                        if (links.isEmpty()) Text(stringResource(R.string.no_groups_title), modifier = Modifier.padding(vertical = 8.dp))
                        links.forEachIndexed { i, link ->
                            if (i > 0) HorizontalDivider()
                            val seen = positions[link.token]
                            val locked = when {
                                link.ended != null -> null
                                !link.enabled -> stringResource(R.string.turn_on_to_see)
                                seen == GuestPositions.NotSharing -> stringResource(R.string.sharing_waiting)
                                else -> null
                            }
                            val ended = when (link.ended) {
                                EndReason.REMOVED -> stringResource(R.string.ended_removed)
                                EndReason.GONE -> stringResource(R.string.ended_gone)
                                null -> null
                            }
                            val title = link.groupName ?: stringResource(R.string.unnamed_group)
                            GroupRow(
                                title = title,
                                members = if (ended != null || locked != null) emptyList() else (seen as? GuestPositions.Members)?.members,
                                shareLabel = stringResource(R.string.share_as, link.name),
                                shareValue = link.enabled,
                                busy = false,
                                onShareChange = { toggle(link, it) },
                                onOpen = if (ended != null || locked != null) null else ({ openToken = link.token }),
                                onLeave = { remove(link) },
                                leaveDescription = stringResource(
                                    if (ended != null) R.string.remove_from_list else R.string.leave_named,
                                    title,
                                ),
                                note = ended ?: locked,
                                ended = ended != null,
                            )
                        }

                        SectionLabel(stringResource(R.string.join_another), Modifier.padding(top = 16.dp))
                        OutlinedTextField(
                            value = joinLink,
                            onValueChange = { joinLink = it },
                            placeholder = { Text(stringResource(R.string.join_placeholder)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                autoCorrectEnabled = false,
                                capitalization = KeyboardCapitalization.None,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = joinName,
                            onValueChange = { joinName = it },
                            placeholder = { Text(stringResource(R.string.guest_name_placeholder)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).focusRequester(nameFocus),
                        )
                        DurationPicker(joinMinutes, onSelect = { joinMinutes = it }, modifier = Modifier.padding(top = 12.dp))
                        Button(
                            onClick = ::join,
                            enabled = joinLink.isNotBlank() && joinName.isNotBlank() && !joining,
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        ) {
                            Text(stringResource(R.string.join_group))
                        }
                    }
                }
            }
        }
    }

    confirm?.let { c ->
        ConfirmDialog(c.title, c.text, c.button, c.destructive, onConfirm = c.action, onDismiss = { confirm = null })
    }
    message?.let { (title, text) -> MessageDialog(title, text, onDismiss = { message = null }) }
    if (settingsDialog) {
        ConfirmDialog(
            title = stringResource(R.string.account),
            text = stringResource(R.string.guest_mode_text) +
                if (running) "\n\n" + stringResource(R.string.switch_account_stops_sharing) else "",
            confirm = stringResource(R.string.change),
            onConfirm = {
                onChangeSetup()
            },
            onDismiss = { settingsDialog = false },
        )
    }
}

/**
 * The map of a group joined as a guest. No settings: a guest has no
 * ownership, nickname or invite to pass on. Refreshes every 10 seconds, as
 * the web join page does.
 */
@Composable
private fun GuestMap(link: GuestLink, onBack: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var members by remember(link.token) { mutableStateOf<List<Member>>(emptyList()) }
    var loaded by remember(link.token) { mutableStateOf(false) }
    // The server shows the others only once it has a recent position from
    // this guest: not yet right after switching on, or after 15 minutes
    // without a location
    var waiting by remember(link.token) { mutableStateOf(false) }

    LaunchedEffect(link.token, link.server, link.name) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                when (val result = GuestApi.fetchPositions(link)) {
                    is GuestPositions.Members -> {
                        members = result.members
                        waiting = false
                    }
                    GuestPositions.NotSharing -> {
                        members = emptyList()
                        waiting = true
                    }
                    // A failed request keeps the last map
                    GuestPositions.Failed -> {}
                }
                loaded = true
                delay(10_000)
            }
        }
    }

    GroupMapScreen(
        title = link.groupName ?: stringResource(R.string.unnamed_group),
        members = members,
        loaded = loaded,
        onBack = onBack,
        notice = if (waiting) stringResource(R.string.guest_waiting) else null,
    )
}
