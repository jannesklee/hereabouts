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

    /**
     * Sends the user's position. Returns the HTTP status, or 0 when the server
     * couldn't be reached at all.
     */
    suspend fun sendPosition(position: Position): Int {
        val body = JSONObject()
            .put("lat", position.lat)
            .put("lon", position.lon)
            .put("acc", position.acc ?: JSONObject.NULL)
            .put("alt", position.alt ?: JSONObject.NULL)
            .put("speed", position.speed ?: JSONObject.NULL)
            .put("bearing", position.bearing ?: JSONObject.NULL)
        return try {
            val response = httpRequest(
                url("/position"),
                method = "POST",
                headers = headers + ("Content-Type" to "application/json"),
                body = body.toString(),
            )
            if (!response.ok) Log.w(TAG, "sendPosition: HTTP ${response.status}")
            response.status
        } catch (e: Exception) {
            Log.w(TAG, "sendPosition failed", e)
            0
        }
    }

    /** Shows or hides the user's position in one group. */
    suspend fun setGroupVisibility(groupId: Int, visible: Boolean): Boolean = try {
        val response = httpRequest(
            url("/group/$groupId/visibility?visible=${if (visible) "1" else "0"}"),
            method = "POST",
            headers = headers,
        )
        if (!response.ok) Log.w(TAG, "setGroupVisibility: HTTP ${response.status}")
        response.ok
    } catch (e: Exception) {
        Log.w(TAG, "setGroupVisibility failed", e)
        false
    }
}

/** One position as the server takes it; values the phone doesn't know stay null. */
data class Position(
    val lat: Double,
    val lon: Double,
    val acc: Float? = null,
    val alt: Double? = null,
    val speed: Float? = null,
    val bearing: Float? = null,
)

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
