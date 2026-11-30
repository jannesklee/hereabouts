package de.jannesklee.hereabouts.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.jannesklee.hereabouts.R
import de.jannesklee.hereabouts.net.Member

/** Blue for people whose position is on the map, grey for the others. */
val SharingBlue = Color(0xFF0082C9)
val IdleGrey = Color(0xFF9CA3AF)
val ActiveGreen = Color(0xFF22C55E)
val StaleAmber = Color(0xFFF59E0B)

fun initial(name: String): String =
    name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"

/** A circle with the first letter of the name, like the markers on the map. */
@Composable
fun InitialAvatar(name: String, active: Boolean, size: Dp = 36.dp, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (active) SharingBlue else IdleGrey),
    ) {
        Text(initial(name), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.42f).sp)
    }
}

/**
 * Group picture made of initials circles: one member fills the square; with
 * more, two smaller circles overlap diagonally, the second showing "+N" when
 * there are more than two. Always the same size, so the names line up.
 */
@Composable
fun AvatarStack(members: List<Member>) {
    val sorted = members.sortedByDescending { it.hasPosition }
    Box(Modifier.size(44.dp)) {
        when (sorted.size) {
            0 -> Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Icon(AppIcons.Group, contentDescription = null, tint = IdleGrey, modifier = Modifier.size(22.dp))
            }
            1 -> InitialAvatar(sorted[0].displayName, sorted[0].hasPosition, 44.dp)
            else -> {
                val ring = MaterialTheme.colorScheme.surface
                InitialAvatar(sorted[0].displayName, sorted[0].hasPosition, 30.dp)
                val front = Modifier.offset(14.dp, 14.dp).border(2.dp, ring, CircleShape)
                if (sorted.size == 2) {
                    InitialAvatar(sorted[1].displayName, sorted[1].hasPosition, 30.dp, front)
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = front.size(30.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
                    ) {
                        Text(
                            "+${sorted.size - 1}",
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
    }
}

private fun nowSeconds() = System.currentTimeMillis() / 1000

/** "Just now", "5 min ago", "2 h ago". */
@Composable
fun lastSeen(updatedAt: Long?): String {
    if (updatedAt == null) return stringResource(R.string.no_position)
    val age = nowSeconds() - updatedAt
    return when {
        age < 60 -> stringResource(R.string.just_now)
        age < 3600 -> stringResource(R.string.minutes_ago, (age / 60).toInt())
        else -> stringResource(R.string.hours_ago, (age / 3600).toInt())
    }
}

/** Older than 5 minutes: the dot turns amber. */
fun isStale(updatedAt: Long?): Boolean = updatedAt != null && nowSeconds() - updatedAt > 300

/** The line under a group's name in the list. */
@Composable
fun groupStatus(members: List<Member>?): String {
    if (members == null) return stringResource(R.string.loading)
    if (members.isEmpty()) return stringResource(R.string.group_empty)
    if (members.all { it.isMe }) return stringResource(R.string.group_just_you)
    val sharing = members.filter { it.hasPosition }
    if (sharing.isEmpty()) return pluralStringResource(R.plurals.group_nobody_sharing, members.size, members.size)
    val latest = sharing.mapNotNull { it.updatedAt }.maxOrNull()
    return stringResource(R.string.group_sharing, sharing.size, members.size, lastSeen(latest).lowercase())
}

/** "Expires in 1 h 5 min", "No time limit". */
@Composable
fun expiryText(expiresAt: Long?): String {
    if (expiresAt == null) return stringResource(R.string.no_expiry)
    val left = expiresAt - nowSeconds()
    if (left <= 0) return stringResource(R.string.expired)
    // Rounded up: a 15-minute link says 15 min, not 14 or 16
    val totalMinutes = ((left + 59) / 60).toInt()
    return if (totalMinutes >= 60) {
        stringResource(R.string.expires_in_hours, totalMinutes / 60, totalMinutes % 60)
    } else {
        stringResource(R.string.expires_in_minutes, totalMinutes)
    }
}

/** Android's share menu (chat apps, "Copy"). Only the link is sent. */
fun shareText(context: Context, text: String, title: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** A question with a confirming button (in red when [destructive]) and Cancel. */
@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    destructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onConfirm()
            }) {
                Text(confirm, color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** A message with an OK button. */
@Composable
fun MessageDialog(title: String, text: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}

/** Small heading above a section. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(bottom = 4.dp),
    )
}
