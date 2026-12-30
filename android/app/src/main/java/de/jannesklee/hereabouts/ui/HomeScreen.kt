package de.jannesklee.hereabouts.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import de.jannesklee.hereabouts.HereaboutsApp
import de.jannesklee.hereabouts.R
import de.jannesklee.hereabouts.data.AppConfig
import de.jannesklee.hereabouts.net.AccountApi
import de.jannesklee.hereabouts.net.GuestApi
import de.jannesklee.hereabouts.net.Group
import de.jannesklee.hereabouts.net.Member
import de.jannesklee.hereabouts.net.Share
import de.jannesklee.hereabouts.net.normalizeUrl
import de.jannesklee.hereabouts.net.parseInviteUrl
import de.jannesklee.hereabouts.sharing.Sharing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** Share link and guest durations in minutes; 0 = until stopped. */
internal val DURATIONS = listOf(15 to "15m", 60 to "1h", 240 to "4h", 0 to "∞")

/** Something to confirm before doing it. */
internal data class Confirm(
    val title: String,
    val text: String,
    val button: String,
    val destructive: Boolean,
    val action: () -> Unit,
)

/**
 * Home screen with an account: sharing status, groups (each opens its map),
 * joining and creating groups, and share links.
 *
 * As in the React Native app there's no separate on/off switch: sharing turns
 * on when you make yourself visible in a group or create a share link, and
 * off when you're visible in no group and have no share link any more.
 */
@Composable
fun HomeScreen(app: HereaboutsApp, config: AppConfig, onSwitchAccount: () -> Unit, onNotices: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sharing = app.sharing
    val api = remember(config) { AccountApi(config) }
    val home = remember(config) { AccountHome(api) }
    remember(config) { app.nicknames.use(config) }
    val nicknames by app.nicknames.nicknames.collectAsState()
    val running by sharing.runningFlow.collectAsState()
    val status by sharing.statusFlow.collectAsState()
    val permissions = rememberSharingPermissionFlow()
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    var openGroupId by rememberSaveable { mutableStateOf<Int?>(null) }
    var busyGroup by remember { mutableStateOf<Int?>(null) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var message by remember { mutableStateOf<Pair<String, String>?>(null) }
    var accountDialog by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }

    // Every 15 seconds while the app is on screen, as the React Native app does
    LaunchedEffect(home, attempt) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                home.refresh()
                delay(15_000)
            }
        }
    }

    fun nameOf(group: Group) = nicknames[group.id] ?: group.name

    fun failed(title: Int, text: Int = R.string.check_connection) {
        message = context.getString(title) to context.getString(text)
    }

    /** Starts sharing (asking for permissions first) if it isn't on yet, then runs [then]. */
    fun withSharing(then: () -> Unit) = permissions.run {
        if (!sharing.runningFlow.value) sharing.start()
        then()
    }

    /** Stops sharing once nothing needs it any more. */
    fun stopIfUnneeded() {
        if (!home.needsSharing) sharing.stop()
    }

    fun setVisible(group: Group, visible: Boolean) {
        val apply = {
            scope.launch {
                busyGroup = group.id
                val ok = api.setGroupVisibility(group.id, visible)
                busyGroup = null
                if (!ok) return@launch failed(R.string.change_failed)
                home.setVisible(group.id, visible)
                if (!visible) stopIfUnneeded()
            }
            Unit
        }
        if (visible) withSharing(apply) else apply()
    }

    fun invite(group: Group) =
        shareText(context, group.inviteUrl, context.getString(R.string.invite_title, nameOf(group)))

    fun removeMember(group: Group, member: Member) {
        confirm = Confirm(
            context.getString(R.string.remove_member_title),
            context.getString(R.string.remove_member_text, member.displayName),
            context.getString(R.string.remove),
            destructive = true,
        ) {
            scope.launch {
                if (api.removeMember(group.id, member.userId)) {
                    home.removeMember(group.id, member.userId)
                } else {
                    failed(R.string.change_failed)
                }
            }
        }
    }

    fun deleteOrLeave(group: Group) {
        val owner = group.isOwner
        confirm = Confirm(
            context.getString(if (owner) R.string.delete_group else R.string.leave_group),
            context.getString(if (owner) R.string.delete_group_text else R.string.leave_group_text, nameOf(group)),
            context.getString(if (owner) R.string.delete else R.string.leave),
            destructive = true,
        ) {
            scope.launch {
                val ok = if (owner) api.deleteGroup(group.id) else api.leaveGroup(group.id)
                if (!ok) return@launch failed(if (owner) R.string.delete_failed else R.string.leave_failed)
                home.removeGroup(group.id)
                openGroupId = null
                stopIfUnneeded()
            }
        }
    }

    fun createShare(minutes: Int, onDone: () -> Unit) = withSharing {
        scope.launch {
            val share = api.createShare(minutes)
            onDone()
            if (share == null) return@launch failed(R.string.share_create_failed)
            home.addShare(share)
            shareText(context, share.url, context.getString(R.string.share_link_title))
        }
    }

    fun revoke(share: Share) {
        confirm = Confirm(
            context.getString(R.string.revoke_title),
            context.getString(R.string.revoke_text),
            context.getString(R.string.stop),
            destructive = true,
        ) {
            scope.launch {
                if (!api.revokeShare(share.id)) return@launch failed(R.string.change_failed)
                home.removeShare(share.id)
                stopIfUnneeded()
            }
        }
    }

    /**
     * Opened from an invite link. Nothing happens without the user agreeing:
     * a group the user is in already opens, otherwise the app asks first.
     * Invites only work on the server the app is logged in to.
     */
    suspend fun handleInvite(link: String) {
        val invite = parseInviteUrl(link) ?: return
        openGroupId = null
        if (normalizeUrl(invite.server).lowercase() != normalizeUrl(config.serverUrl).lowercase()) {
            confirm = Confirm(
                context.getString(R.string.other_server_title),
                context.getString(R.string.other_server_text, invite.server, config.serverUrl),
                context.getString(R.string.open_in_browser),
                destructive = false,
            ) {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: ActivityNotFoundException) {
                }
            }
            return
        }
        if (home.groups == null) home.refresh()
        home.groups?.firstOrNull { it.group.token == invite.token }?.let {
            openGroupId = it.group.id
            return
        }
        val info = GuestApi.fetchGroupInfo(invite.server, invite.token)
        confirm = Confirm(
            if (info != null) context.getString(R.string.join_named, info.name) else context.getString(R.string.join_unnamed),
            (if (info != null) context.getString(R.string.invited_by, info.ownerDisplayName) + " " else "") +
                context.getString(R.string.join_explained),
            context.getString(R.string.join),
            destructive = false,
        ) {
            scope.launch {
                if (!api.joinGroup(invite.token)) return@launch failed(R.string.join_failed)
                home.refresh()
                home.groups?.firstOrNull { it.group.token == invite.token }?.let { openGroupId = it.group.id }
            }
        }
    }

    val pendingInvite by app.pendingInvite.collectAsState()
    LaunchedEffect(pendingInvite) {
        val link = pendingInvite ?: return@LaunchedEffect
        // Clearing it restarts this effect, so the handling runs on its own
        app.pendingInvite.value = null
        scope.launch { handleInvite(link) }
    }

    // A group that's gone (deleted, left, removed by the owner) closes its map
    val openEntry = openGroupId?.let { home.entry(it) }
    if (openEntry != null) {
        val group = openEntry.group
        GroupMapScreen(
            title = nameOf(group),
            members = openEntry.members.orEmpty(),
            loaded = openEntry.members != null,
            onBack = { openGroupId = null },
            settings = {
                GroupSettings(
                    group = group,
                    members = openEntry.members,
                    nickname = nicknames[group.id] ?: "",
                    busy = busyGroup == group.id,
                    onVisibleChange = { setVisible(group, it) },
                    onSetNickname = { app.nicknames.set(group.id, it) },
                    onInvite = { invite(group) },
                    onRemoveMember = { removeMember(group, it) },
                    onDelete = { deleteOrLeave(group) },
                    onLeave = { deleteOrLeave(group) },
                )
            },
        )
    } else {
        Scaffold(topBar = { Header(onAccount = { accountDialog = true }, onNotices = onNotices) }) { padding ->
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
                    needed = home.needsSharing,
                    onStart = { permissions.run { sharing.start() } },
                )
                // Share links before groups, as in the React Native app
                ShareLinksCard(shares = home.shares, onCreate = ::createShare, onShare = {
                    shareText(context, it.url, context.getString(R.string.share_link_title))
                }, onRevoke = ::revoke)
                GroupsCard(
                    home = home,
                    nameOf = ::nameOf,
                    busyGroup = busyGroup,
                    onRetry = { attempt++ },
                    onOpen = { openGroupId = it.id },
                    onInvite = ::invite,
                    onVisibleChange = ::setVisible,
                    onJoin = { link, done ->
                        val invite = parseInviteUrl(link)
                        if (invite == null) {
                            done(false)
                            failed(R.string.invalid_link, R.string.invalid_link_text)
                        } else {
                            scope.launch {
                                val ok = api.joinGroup(invite.token)
                                done(ok)
                                if (ok) home.refresh() else failed(R.string.join_failed, R.string.join_failed_text)
                            }
                        }
                    },
                    onCreate = { name, done ->
                        scope.launch {
                            val group = api.createGroup(name)
                            done(group != null)
                            if (group == null) return@launch failed(R.string.create_failed)
                            home.addGroup(group)
                            home.refresh()
                        }
                    },
                )
            }
        }
    }

    confirm?.let { c ->
        ConfirmDialog(c.title, c.text, c.button, c.destructive, onConfirm = c.action, onDismiss = { confirm = null })
    }
    message?.let { (title, text) -> MessageDialog(title, text, onDismiss = { message = null }) }
    if (accountDialog) {
        ConfirmDialog(
            title = stringResource(R.string.account),
            text = stringResource(R.string.logged_in_as, config.username, config.serverUrl) +
                if (running) "\n\n" + stringResource(R.string.switch_account_stops_sharing) else "",
            confirm = stringResource(R.string.switch_account),
            onConfirm = {
                onSwitchAccount()
            },
            onDismiss = { accountDialog = false },
        )
    }
}

@Composable
internal fun Header(onAccount: () -> Unit, onNotices: () -> Unit) {
    Surface(color = HeaderBlue, contentColor = Color.White) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .fillMaxWidth()
                .height(60.dp)
                .padding(start = 4.dp, end = 4.dp),
        ) {
            Image(
                painterResource(R.mipmap.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.size(52.dp),
            )
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onNotices) {
                Icon(AppIcons.Info, contentDescription = stringResource(R.string.legal_notices))
            }
            IconButton(onClick = onAccount) {
                Icon(AppIcons.Account, contentDescription = stringResource(R.string.account))
            }
        }
    }
}

@Composable
internal fun SharingStatusCard(
    running: Boolean,
    status: Sharing.Status,
    needed: Boolean,
    onStart: () -> Unit,
    offHint: String = stringResource(R.string.sharing_off_hint),
    neededHint: String = stringResource(R.string.sharing_off_but_visible),
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(if (running) Color(0xFF16A34A) else IdleGrey),
                )
                Text(
                    stringResource(if (running) R.string.sharing_on else R.string.sharing_off),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
            val detail = when {
                !running && needed -> neededHint
                !running -> offHint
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
            if (!running && needed) {
                Button(onClick = onStart, modifier = Modifier.padding(top = 12.dp, start = 24.dp)) {
                    Text(stringResource(R.string.start_sharing))
                }
            }
        }
    }
}

@Composable
private fun GroupsCard(
    home: AccountHome,
    nameOf: (Group) -> String,
    busyGroup: Int?,
    onRetry: () -> Unit,
    onOpen: (Group) -> Unit,
    onInvite: (Group) -> Unit,
    onVisibleChange: (Group, Boolean) -> Unit,
    /** Calls back with whether it worked. */
    onJoin: (String, (Boolean) -> Unit) -> Unit,
    onCreate: (String, (Boolean) -> Unit) -> Unit,
) {
    var joinLink by rememberSaveable { mutableStateOf("") }
    var joining by remember { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            SectionLabel(stringResource(R.string.groups))
            Note(stringResource(R.string.groups_note))
            val groups = home.groups
            when {
                groups == null && home.failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.server_unreachable), modifier = Modifier.weight(1f))
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
                }
                groups == null -> Text(stringResource(R.string.loading), modifier = Modifier.padding(vertical = 8.dp))
                groups.isEmpty() -> Column(Modifier.padding(vertical = 8.dp)) {
                    Text(stringResource(R.string.no_groups_title), fontWeight = FontWeight.SemiBold)
                    Note(stringResource(R.string.no_groups_text))
                }
                else -> groups.forEachIndexed { i, entry ->
                    if (i > 0) HorizontalDivider()
                    GroupRow(
                        title = nameOf(entry.group),
                        members = entry.members,
                        shareLabel = stringResource(R.string.share_here),
                        shareValue = entry.group.visible,
                        busy = busyGroup == entry.group.id,
                        onShareChange = { onVisibleChange(entry.group, it) },
                        onOpen = { onOpen(entry.group) },
                        onInvite = { onInvite(entry.group) },
                    )
                }
            }

            InputRow(
                value = joinLink,
                onValueChange = { joinLink = it },
                placeholder = stringResource(R.string.join_placeholder),
                button = stringResource(R.string.join),
                busy = joining,
                modifier = Modifier.padding(top = 16.dp),
            ) {
                joining = true
                onJoin(joinLink.trim()) { ok ->
                    joining = false
                    if (ok) joinLink = ""
                }
            }
            InputRow(
                value = newName,
                onValueChange = { newName = it },
                placeholder = stringResource(R.string.new_group_placeholder),
                button = stringResource(R.string.create),
                busy = creating,
                modifier = Modifier.padding(top = 8.dp),
            ) {
                creating = true
                onCreate(newName.trim()) { ok ->
                    creating = false
                    if (ok) newName = ""
                }
            }
        }
    }
}

/**
 * One group: the upper part opens its map (the initials and the "Map" pill
 * make that obvious), the invite button sits next to it. Sharing into the
 * group is a separate line below, so the switch doesn't compete with the tap
 * target.
 */
@Composable
internal fun GroupRow(
    title: String,
    members: List<Member>?,
    shareLabel: String,
    shareValue: Boolean,
    busy: Boolean,
    onShareChange: (Boolean) -> Unit,
    /** Null when the map can't be opened (see [note]). */
    onOpen: (() -> Unit)?,
    onInvite: (() -> Unit)? = null,
    /** Guests: leave the group, or take an ended one off the list. */
    onLeave: (() -> Unit)? = null,
    leaveDescription: String? = null,
    /** Replaces the member summary, e.g. "Turn on sharing to see the others". */
    note: String? = null,
    /** The server ended this guest link: the note in red, no switch. */
    ended: Boolean = false,
) {
    Column(Modifier.padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .then(
                        if (onOpen != null) {
                            Modifier.clickable(
                                role = Role.Button,
                                onClickLabel = stringResource(R.string.open_map_of, title),
                                onClick = onOpen,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .padding(8.dp),
            ) {
                AvatarStack(members.orEmpty())
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        note ?: groupStatus(members),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ended) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (onOpen != null) {
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Icon(AppIcons.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(
                                stringResource(R.string.map),
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                    }
                }
            }
            if (onInvite != null) {
                IconButton(onClick = onInvite) {
                    Icon(
                        AppIcons.PersonAdd,
                        contentDescription = stringResource(R.string.invite_people_to, title),
                        tint = SharingBlue,
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp, end = 4.dp)) {
            Text(
                if (ended) stringResource(R.string.no_longer_shared_here) else shareLabel,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!ended) Switch(checked = shareValue, onCheckedChange = onShareChange, enabled = !busy)
            if (onLeave != null) {
                IconButton(onClick = onLeave) {
                    Icon(AppIcons.Close, contentDescription = leaveDescription, tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun ShareLinksCard(
    shares: List<Share>,
    onCreate: (Int, () -> Unit) -> Unit,
    onShare: (Share) -> Unit,
    onRevoke: (Share) -> Unit,
) {
    var minutes by rememberSaveable { mutableIntStateOf(60) }
    var creating by remember { mutableStateOf(false) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            SectionLabel(stringResource(R.string.share_links))
            Note(stringResource(R.string.share_links_note))
            DurationPicker(minutes, onSelect = { minutes = it }, modifier = Modifier.padding(top = 8.dp))
            Button(
                onClick = {
                    creating = true
                    onCreate(minutes) { creating = false }
                },
                enabled = !creating,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            ) {
                Text(stringResource(R.string.create_share_link))
            }
            if (shares.isNotEmpty()) {
                SectionLabel(stringResource(R.string.active_links), Modifier.padding(top = 20.dp))
                shares.forEach { share ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(share.url, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                expiryText(share.expiresAt),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { onShare(share) }) {
                            Icon(AppIcons.Share, contentDescription = stringResource(R.string.send_link), tint = SharingBlue)
                        }
                        IconButton(onClick = { onRevoke(share) }) {
                            Icon(
                                AppIcons.Close,
                                contentDescription = stringResource(R.string.revoke_title),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 15 min, 1 h, 4 h or no end. */
@Composable
internal fun DurationPicker(minutes: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        DURATIONS.forEachIndexed { i, (value, label) ->
            SegmentedButton(
                selected = minutes == value,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(i, DURATIONS.size),
                icon = {},
            ) {
                Text(label)
            }
        }
    }
}

@Composable
internal fun InputRow(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    button: String,
    busy: Boolean,
    modifier: Modifier = Modifier,
    onSubmit: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.size(8.dp))
        Button(onClick = onSubmit, enabled = value.isNotBlank() && !busy) { Text(button) }
    }
}

@Composable
internal fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}
