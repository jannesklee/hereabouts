package de.jannesklee.hereabouts.data

import org.json.JSONArray
import org.json.JSONObject

enum class AuthMode { NEXTCLOUD, GUEST }

/** Why the server ended a guest link: the owner removed this guest, or deleted the group. */
enum class EndReason { REMOVED, GONE }

/**
 * One group joined as a guest. A guest can be in several groups at once, each
 * with its own name, duration and on/off switch.
 */
data class GuestLink(
    val token: String,
    val server: String,
    val name: String,
    /** The group's own name, fetched from the server when joining. */
    val groupName: String? = null,
    /** Minutes; 0 = no end. */
    val duration: Int,
    val enabled: Boolean,
    /** Set when the server refused this link; it then stays in the list, switched off. */
    val ended: EndReason? = null,
    /** Joined again after being removed: updates ask the server to lift the removal. */
    val rejoin: Boolean = false,
)

data class AppConfig(
    val mode: AuthMode,
    val serverUrl: String = "",
    val username: String = "",
    val appPassword: String = "",
    val guestLinks: List<GuestLink> = emptyList(),
) {
    val isValid: Boolean
        get() = when (mode) {
            AuthMode.NEXTCLOUD -> serverUrl.isNotBlank() && username.isNotBlank() && appPassword.isNotBlank()
            AuthMode.GUEST -> guestLinks.isNotEmpty()
        }

    fun toJson(): String = JSONObject()
        .put("mode", mode.name)
        .put("serverUrl", serverUrl)
        .put("username", username)
        .put("appPassword", appPassword)
        .put("guestLinks", JSONArray(guestLinks.map { it.toJson() }))
        .toString()

    companion object {
        fun fromJson(json: String): AppConfig {
            val o = JSONObject(json)
            val links = o.optJSONArray("guestLinks") ?: JSONArray()
            return AppConfig(
                mode = AuthMode.valueOf(o.getString("mode")),
                serverUrl = o.optString("serverUrl"),
                username = o.optString("username"),
                appPassword = o.optString("appPassword"),
                guestLinks = (0 until links.length()).map { guestLinkFromJson(links.getJSONObject(it)) },
            )
        }
    }
}

private fun GuestLink.toJson(): JSONObject = JSONObject()
    .put("token", token)
    .put("server", server)
    .put("name", name)
    .put("groupName", groupName ?: JSONObject.NULL)
    .put("duration", duration)
    .put("enabled", enabled)
    .put("ended", ended?.name ?: JSONObject.NULL)
    .put("rejoin", rejoin)

private fun guestLinkFromJson(o: JSONObject) = GuestLink(
    token = o.getString("token"),
    server = o.getString("server"),
    name = o.getString("name"),
    groupName = o.optStringOrNull("groupName"),
    duration = o.optInt("duration"),
    enabled = o.optBoolean("enabled"),
    ended = o.optStringOrNull("ended")?.let { EndReason.valueOf(it) },
    rejoin = o.optBoolean("rejoin"),
)

internal fun JSONObject.optStringOrNull(key: String): String? =
    if (isNull(key)) null else optString(key)
