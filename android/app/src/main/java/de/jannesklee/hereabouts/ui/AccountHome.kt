package de.jannesklee.hereabouts.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.jannesklee.hereabouts.net.AccountApi
import de.jannesklee.hereabouts.net.Group
import de.jannesklee.hereabouts.net.Member
import de.jannesklee.hereabouts.net.Share
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** A group with its members; members null until they've been loaded once. */
data class GroupEntry(val group: Group, val members: List<Member>?)

/**
 * What the home screen shows with an account: groups with their members, and
 * the user's share links. [refresh] reloads everything; the other methods
 * apply a change the server has confirmed, so the screen doesn't wait for the
 * next refresh.
 */
@Stable
class AccountHome(private val api: AccountApi) {
    /** Null until the server answered once. */
    var groups by mutableStateOf<List<GroupEntry>?>(null)
        private set

    /** The first load failed (nothing to show). */
    var failed by mutableStateOf(false)
        private set

    var shares by mutableStateOf<List<Share>>(emptyList())
        private set

    /** Visible in a group or watchable through a share link: sharing is needed. */
    val needsSharing: Boolean
        get() = groups.orEmpty().any { it.group.visible } || shares.isNotEmpty()

    suspend fun refresh() = coroutineScope {
        val sharesRequest = async { api.fetchShares() }
        val fetched = api.fetchGroups()
        if (fetched == null) {
            failed = groups == null
        } else {
            val previous = groups.orEmpty().associateBy { it.group.id }
            val members = fetched.map { async { api.fetchMembers(it.id) } }.awaitAll()
            // A failed member request keeps what was there
            groups = fetched.mapIndexed { i, g -> GroupEntry(g, members[i] ?: previous[g.id]?.members) }
            failed = false
        }
        sharesRequest.await()?.let { shares = it }
    }

    fun entry(groupId: Int): GroupEntry? = groups?.firstOrNull { it.group.id == groupId }

    fun setVisible(groupId: Int, visible: Boolean) = updateGroup(groupId) { it.copy(group = it.group.copy(visible = visible)) }

    fun addGroup(group: Group) {
        groups = groups.orEmpty().filter { it.group.id != group.id } + GroupEntry(group, emptyList())
    }

    fun removeGroup(groupId: Int) {
        groups = groups?.filter { it.group.id != groupId }
    }

    fun removeMember(groupId: Int, userId: String) =
        updateGroup(groupId) { e -> e.copy(members = e.members?.filter { it.userId != userId }) }

    fun addShare(share: Share) {
        shares = listOf(share) + shares.filter { it.id != share.id }
    }

    fun removeShare(id: Int) {
        shares = shares.filter { it.id != id }
    }

    private fun updateGroup(groupId: Int, change: (GroupEntry) -> GroupEntry) {
        groups = groups?.map { if (it.group.id == groupId) change(it) else it }
    }
}
