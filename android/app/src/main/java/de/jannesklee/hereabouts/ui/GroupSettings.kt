package de.jannesklee.hereabouts.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.jannesklee.hereabouts.R
import de.jannesklee.hereabouts.net.Group
import de.jannesklee.hereabouts.net.Member

/** Contents of the settings sheet behind the map's ⋮ button. */
@Composable
fun GroupSettings(
    group: Group,
    members: List<Member>?,
    nickname: String,
    busy: Boolean,
    onVisibleChange: (Boolean) -> Unit,
    onSetNickname: (String) -> Unit,
    onInvite: () -> Unit,
    onRemoveMember: (Member) -> Unit,
    onDelete: () -> Unit,
    onLeave: () -> Unit,
) {
    val focus: FocusManager = LocalFocusManager.current
    var draft by remember { mutableStateOf(nickname) }
    // Saved on "Done" and when the sheet closes
    val save by rememberUpdatedState {
        if (draft.trim() != nickname) onSetNickname(draft)
    }
    DisposableEffect(Unit) { onDispose { save() } }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Text(stringResource(R.string.share_here), modifier = Modifier.weight(1f))
            Switch(checked = group.visible, onCheckedChange = onVisibleChange, enabled = !busy)
        }

        SectionLabel(stringResource(R.string.nickname_label), Modifier.padding(top = 16.dp))
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            placeholder = { Text(group.name) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                save()
                focus.clearFocus()
            }),
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            stringResource(R.string.nickname_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )

        SectionLabel(stringResource(R.string.invite_link), Modifier.padding(top = 20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                group.inviteUrl,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onInvite) {
                Icon(AppIcons.Share, contentDescription = stringResource(R.string.send_invite_link), tint = SharingBlue)
            }
        }

        SectionLabel(stringResource(R.string.members), Modifier.padding(top = 20.dp))
        if (members == null) Text(stringResource(R.string.loading))
        members.orEmpty().sortedWith(compareByDescending<Member> { it.isMe }.thenBy { it.displayName.lowercase() }).forEach { m ->
            MemberRow(m, onRemove = if (group.isOwner && !m.isMe) ({ onRemoveMember(m) }) else null)
        }

        OutlinedButton(
            onClick = if (group.isOwner) onDelete else onLeave,
            modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
        ) {
            Text(
                stringResource(if (group.isOwner) R.string.delete_group else R.string.leave_group),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun MemberRow(member: Member, onRemove: (() -> Unit)?) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        InitialAvatar(member.displayName, member.hasPosition)
        Column(Modifier.weight(1f)) {
            Text(
                if (member.isMe) stringResource(R.string.name_you, member.displayName) else member.displayName,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (member.hasPosition) lastSeen(member.updatedAt) else stringResource(R.string.not_sharing),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(
                    when {
                        !member.hasPosition -> IdleGrey
                        isStale(member.updatedAt) -> StaleAmber
                        else -> ActiveGreen
                    },
                ),
        )
        if (onRemove != null) {
            IconButton(onClick = onRemove) {
                Icon(
                    AppIcons.Close,
                    contentDescription = stringResource(R.string.remove_person, member.displayName),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
