package de.jannesklee.hereabouts.net

import android.util.Log
import de.jannesklee.hereabouts.data.AppConfig
import java.net.URLEncoder
import java.util.Base64
import kotlin.coroutines.cancellation.CancellationException
import org.json.JSONObject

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

/** One person in a group, as `GET /group/{id}/positions` lists them. */
data class Member(
    /** The Nextcloud user ID, or `guest_<id>` for guests. */
    val userId: String,
    val displayName: String,
    val isMe: Boolean,
    val isGuest: Boolean,
    /** False when they don't share here, or not for the last 15 minutes. */
    val hasPosition: Boolean,
    val lat: Double? = null,
    val lon: Double? = null,
    val acc: Double? = null,
    /** Unix time in seconds. */
    val updatedAt: Long? = null,
) {
    val isOnMap: Boolean get() = hasPosition && lat != null && lon != null
}

/** A share link: lets anyone with the link watch the user's position. */
data class Share(
    val id: Int,
    val url: String,
    /** Unix time in seconds; null = no end. */
    val expiresAt: Long?,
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
        } catch (e: CancellationException) {
            throw e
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "sendPosition failed", e)
            0
        }
    }

    /** Shows or hides the user's position in one group. */
    suspend fun setGroupVisibility(groupId: Int, visible: Boolean): Boolean =
        post("/group/$groupId/visibility?visible=${if (visible) "1" else "0"}") != null

    /** Everyone in the group, with positions; null if the request failed. */
    suspend fun fetchMembers(groupId: Int): List<Member>? =
        get("/group/$groupId/positions")?.jsonArray()?.let { array ->
            (0 until array.length()).map { parseMember(array.getJSONObject(it)) }
        }

    suspend fun createGroup(name: String): Group? =
        post("/groups?name=${encode(name)}")?.jsonObject()?.let(::parseGroup)

    /** Joins the group of an invite link (on this server). */
    suspend fun joinGroup(token: String): Boolean = post("/join/${encode(token)}/accept") != null

    /** Owner only. Guests are removed the same way, by their `guest_<id>`. */
    suspend fun removeMember(groupId: Int, userId: String): Boolean =
        post("/group/$groupId/members/${encode(userId)}/remove") != null

    /** Owner only. */
    suspend fun deleteGroup(groupId: Int): Boolean = post("/group/$groupId/delete") != null

    /** Everyone except the owner, who deletes the group instead. */
    suspend fun leaveGroup(groupId: Int): Boolean = post("/group/$groupId/leave") != null

    /** The user's share links that haven't expired; null if the request failed. */
    suspend fun fetchShares(): List<Share>? =
        get("/shares")?.jsonArray()?.let { array ->
            (0 until array.length()).map { parseShare(array.getJSONObject(it)) }
        }

    /** A new share link, valid for [minutes] (0 = until it's stopped). */
    suspend fun createShare(minutes: Int): Share? =
        post("/share?duration=$minutes")?.jsonObject()?.let(::parseShare)

    suspend fun revokeShare(id: Int): Boolean = post("/share/$id/revoke") != null

    private suspend fun get(path: String): HttpResponse? = request(path, "GET")

    private suspend fun post(path: String): HttpResponse? = request(path, "POST")

    /** The response if the server answered 2xx, otherwise null (and a log line). */
    private suspend fun request(path: String, method: String): HttpResponse? {
        val response = try {
            httpRequest(url(path), method = method, headers = headers)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "$method ${path.substringBefore('?')} failed", e)
            return null
        }
        if (!response.ok) {
            Log.w(TAG, "$method ${path.substringBefore('?')}: HTTP ${response.status}")
            return null
        }
        return response
    }
}

internal fun encode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

/** One position as the server takes it; values the phone doesn't know stay null. */
data class Position(
    val lat: Double,
    val lon: Double,
    val acc: Float? = null,
    val alt: Double? = null,
    val speed: Float? = null,
    val bearing: Float? = null,
)

internal fun parseMember(o: JSONObject) = Member(
    userId = o.getString("userId"),
    displayName = o.optString("displayName").ifBlank { o.getString("userId") },
    isMe = o.optBoolean("isMe"),
    isGuest = o.optString("type") == "guest",
    hasPosition = o.optBoolean("hasPosition"),
    lat = o.optDoubleOrNull("lat"),
    lon = o.optDoubleOrNull("lon"),
    acc = o.optDoubleOrNull("acc"),
    updatedAt = o.optDoubleOrNull("updatedAt")?.toLong(),
)

internal fun parseShare(o: JSONObject) = Share(
    id = o.getInt("id"),
    url = o.getString("url"),
    expiresAt = o.optDoubleOrNull("expiresAt")?.toLong(),
)

private fun JSONObject.optDoubleOrNull(name: String): Double? =
    if (isNull(name)) null else optDouble(name).takeUnless { it.isNaN() }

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
