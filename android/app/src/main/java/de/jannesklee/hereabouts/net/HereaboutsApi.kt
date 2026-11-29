package de.jannesklee.hereabouts.net

import android.util.Log
import de.jannesklee.hereabouts.data.AppConfig
import org.json.JSONObject
import java.util.Base64

/** Removes surrounding spaces and trailing slashes. */
fun normalizeUrl(url: String): String = url.trim().trimEnd('/')

/**
 * Always goes through index.php. Without it the URL only works on servers that
 * have pretty URLs set up; on the others Apache reaches Nextcloud through its
 * 404 error page, which turns every request into a GET, so all POSTs fail.
 */
fun appUrl(server: String, path: String): String =
    "${normalizeUrl(server).removeSuffix("/index.php")}/index.php/apps/hereabouts$path"

data class Group(
    val id: Int,
    val name: String,
    val token: String,
    val isOwner: Boolean,
    val memberCount: Int,
    /** Whether the user shares their location in this group. */
    val visible: Boolean,
    val inviteUrl: String,
)

/**
 * Requests with a Nextcloud account (app password). The `OCS-APIRequest`
 * header lets these requests past Nextcloud's CSRF check, the same way the
 * other Nextcloud clients do it.
 */
class AccountApi(private val config: AppConfig) {
    private val headers: Map<String, String>
        get() = mapOf(
            "Accept" to "application/json",
            "OCS-APIRequest" to "true",
            "Authorization" to "Basic " + Base64.getEncoder()
                .encodeToString("${config.username}:${config.appPassword}".toByteArray(Charsets.UTF_8)),
        )

    private fun url(path: String) = appUrl(config.serverUrl, path)

    /** The user's groups, or null if the server couldn't be reached or refused. */
    suspend fun fetchGroups(): List<Group>? {
        val response = try {
            httpRequest(url("/api/groups"), headers = headers)
        } catch (e: Exception) {
            Log.w(TAG, "fetchGroups failed", e)
            return null
        }
        if (!response.ok) {
            Log.w(TAG, "fetchGroups: HTTP ${response.status}")
            return null
        }
        val groups = response.jsonObject()?.optJSONArray("groups") ?: return null
        return (0 until groups.length()).map { parseGroup(groups.getJSONObject(it)) }
    }
}

internal fun parseGroup(o: JSONObject) = Group(
    id = o.getInt("id"),
    name = o.getString("name"),
    token = o.getString("token"),
    isOwner = o.optBoolean("isOwner"),
    memberCount = o.optInt("memberCount"),
    visible = o.optBoolean("visible", true),
    inviteUrl = o.optString("inviteUrl"),
)

private const val TAG = "Hereabouts"
