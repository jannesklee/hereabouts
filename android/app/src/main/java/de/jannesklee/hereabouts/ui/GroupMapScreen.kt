package de.jannesklee.hereabouts.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.jannesklee.hereabouts.R
import de.jannesklee.hereabouts.net.Member
import kotlin.math.roundToInt

/**
 * Full-screen map of one group, like a messenger's live location view: the
 * map takes the whole screen, with a floating bar on top (back, group name,
 * settings), map buttons on the right, and a strip of member chips at the
 * bottom. Tapping a chip or marker follows that person; tapping it again
 * zooms back out to everyone. Group settings open in a sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupMapScreen(
    title: String,
    members: List<Member>,
    loaded: Boolean,
    onBack: () -> Unit,
    /** Shown instead of the map, e.g. while a guest's own position hasn't arrived. */
    notice: String? = null,
    /** Contents of the settings sheet; without them there's no settings button. */
    settings: (@Composable () -> Unit)? = null,
) {
    var focusedUserId by rememberSaveable { mutableStateOf<String?>(null) }
    var fitRequest by rememberSaveable { mutableIntStateOf(0) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var topBarBottom by rememberSaveable { mutableIntStateOf(0) }
    var panelHeight by rememberSaveable { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    // In landscape the navigation buttons (and a camera cut-out) sit at a side
    val sideBars = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)

    BackHandler(onBack = onBack)

    // You first, then people who share, then the rest
    val sorted = members.sortedWith(
        compareByDescending<Member> { it.isMe }.thenByDescending { it.hasPosition }.thenBy { it.displayName.lowercase() },
    )
    val me = members.firstOrNull { it.isMe && it.isOnMap }
    val sharingCount = members.count { it.hasPosition }

    fun showEveryone() {
        focusedUserId = null
        fitRequest++
    }

    fun toggleFocus(userId: String) {
        if (focusedUserId == userId) showEveryone() else focusedUserId = userId
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) {
        when {
            !loaded -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            notice != null -> CenteredNote(notice)
            members.none { it.isOnMap } -> CenteredNote(stringResource(R.string.map_nobody_sharing))
            else -> GroupMap(
                members = members,
                focusedUserId = focusedUserId,
                onSelectMember = ::toggleFocus,
                fitRequest = fitRequest,
                padding = MapPadding(
                    left = 0,
                    top = topBarBottom,
                    right = with(density) { 56.dp.roundToPx() } + sideBars.getRight(density, layoutDirection),
                    bottom = panelHeight,
                ),
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Keeps the status bar readable over the map
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsTopHeight(WindowInsets.statusBars)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)),
        )

        // Top bar: back, group name, settings
        Surface(
            shape = RoundedCornerShape(26.dp),
            shadowElevation = 4.dp,
            modifier = Modifier
                .statusBarsPadding()
                .windowInsetsPadding(sideBars)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .fillMaxWidth()
                // The map fills the window, so window coordinates fit it
                .onGloballyPositioned { topBarBottom = (it.positionInWindow().y + it.size.height).roundToInt() },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                IconButton(onClick = onBack) {
                    Icon(AppIcons.Back, contentDescription = stringResource(R.string.back_to_groups))
                }
                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (notice == null) {
                        Text(
                            if (sharingCount == 0) {
                                stringResource(R.string.map_subtitle_nobody)
                            } else {
                                stringResource(R.string.map_subtitle_sharing, sharingCount, members.size)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                if (settings != null) {
                    IconButton(onClick = { settingsOpen = true }) {
                        Icon(AppIcons.More, contentDescription = stringResource(R.string.group_settings))
                    }
                }
            }
        }

        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(sideBars)
                    .padding(start = 8.dp, end = 12.dp, bottom = 8.dp),
            ) {
                Text(
                    stringResource(R.string.osm_attribution),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF333333),
                    modifier = Modifier
                        .background(Color.White.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
                Box(Modifier.weight(1f))
                if (loaded && notice == null && members.any { it.isOnMap }) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        MapButton(AppIcons.ShowAll, stringResource(R.string.show_everyone), onClick = ::showEveryone)
                        if (me != null) {
                            MapButton(
                                AppIcons.MyLocation,
                                stringResource(R.string.show_me),
                                highlighted = focusedUserId == me.userId,
                                onClick = { focusedUserId = me.userId },
                            )
                        }
                    }
                }
            }

            // Member strip
            Surface(
                shadowElevation = 8.dp,
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                modifier = Modifier.fillMaxWidth().onSizeChanged { panelHeight = it.height },
            ) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    modifier = Modifier.navigationBarsPadding(),
                ) {
                    items(sorted, key = { it.userId }) { m ->
                        MemberChip(
                            member = m,
                            selected = m.userId == focusedUserId,
                            onClick = if (m.isOnMap) ({ toggleFocus(m.userId) }) else null,
                        )
                    }
                    if (loaded && notice == null && sorted.isEmpty()) {
                        item { Text(stringResource(R.string.group_empty), modifier = Modifier.padding(12.dp)) }
                    }
                }
            }
        }
    }

    if (settings != null && settingsOpen) {
        ModalBottomSheet(
            onDismissRequest = { settingsOpen = false },
            // Opens fully, no half-open step
            sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
        ) {
            Text(
                stringResource(R.string.group_settings),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
            )
            settings()
        }
    }
}

@Composable
private fun CenteredNote(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MapButton(
    icon: ImageVector,
    description: String,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        shadowElevation = 4.dp,
        onClick = onClick,
        modifier = Modifier.size(44.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = description,
                tint = if (highlighted) SharingBlue else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MemberChip(member: Member, selected: Boolean, onClick: (() -> Unit)?) {
    val name = if (member.isMe) stringResource(R.string.you) else member.displayName.substringBefore(' ')
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = if (selected) BorderStroke(2.dp, StaleAmber) else null,
        modifier = Modifier
            .widthIn(max = 180.dp)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        role = Role.Button,
                        onClickLabel = stringResource(R.string.show_on_map, member.displayName),
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp)) {
            InitialAvatar(member.displayName, member.hasPosition, 32.dp)
            Column(Modifier.padding(start = 8.dp)) {
                Text(name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (member.hasPosition) lastSeen(member.updatedAt) else stringResource(R.string.not_sharing),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}
