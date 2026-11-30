package de.jannesklee.hereabouts.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/**
 * The user's own names for groups ("Family" for "Jannes's location"). They
 * stay on this phone; nobody else sees them. Kept per account, since group
 * IDs are only unique on one server.
 */
class NicknameStore(context: Context) {
    private val prefs = context.getSharedPreferences("nicknames", Context.MODE_PRIVATE)
    private var account: String? = null
    private val state = MutableStateFlow<Map<Int, String>>(emptyMap())

    /** Group ID → nickname, for the account last passed to [use]. */
    val nicknames: StateFlow<Map<Int, String>> = state

    @Synchronized
    fun use(config: AppConfig) {
        val key = "${config.serverUrl.lowercase()}|${config.username}"
        if (key == account) return
        account = key
        state.value = load(key)
    }

    /** Sets a group's nickname, or removes it when [nickname] is blank. */
    @Synchronized
    fun set(groupId: Int, nickname: String) {
        val key = account ?: return
        val trimmed = nickname.trim()
        val next = if (trimmed.isEmpty()) state.value - groupId else state.value + (groupId to trimmed)
        state.value = next
        val json = JSONObject()
        next.forEach { (id, name) -> json.put(id.toString(), name) }
        prefs.edit().putString(key, json.toString()).apply()
    }

    private fun load(key: String): Map<Int, String> {
        val json = try {
            JSONObject(prefs.getString(key, null) ?: return emptyMap())
        } catch (_: Exception) {
            return emptyMap()
        }
        return json.keys().asSequence().mapNotNull { id -> id.toIntOrNull()?.let { it to json.getString(id) } }.toMap()
    }
}
