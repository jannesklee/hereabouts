package de.jannesklee.hereabouts.net

import android.util.Log
import de.jannesklee.hereabouts.data.GuestLink
import kotlin.coroutines.cancellation.CancellationException
import org.json.JSONObject

/** What happened to a guest's position update. */
enum class GuestSendResult {
    OK,

    /** The group owner removed this guest: final, the link switches off. */
    REMOVED,

    /** The group was deleted: final, the link switches off. */
    GONE,

    /** Anything that may work again later (no connection, server down or in maintenance). */
    FAILED,
}

/** The public facts about a group, for a guest who has only its invite link. */
data class GroupInfo(val name: String, val ownerDisplayName: String)

/** What a guest sees of a group. */
sealed interface GuestPositions {
    data class Members(val members: List<Member>) : GuestPositions

    /**
     * The server shows a guest the others only while it lists them as
     * sharing: the switch is on and a recent position of theirs arrived.
     */
    data object NotSharing : GuestPositions

    /** The request failed; try again later. */
    data object Failed : GuestPositions
}

/**
 * Requests without an account: the group's invite token says which group,
 * the guest's name which guest. Each joined group is independent of the others.
 */
object GuestApi {
    private val headers = mapOf("Accept" to "application/json", "OCS-APIRequest" to "true")

    suspend fun sendPosition(link: GuestLink, position: Position): Pair<GuestSendResult, Int> {
        val body = JSONObject()
            .put("name", link.name)
            .put("lat", position.lat)
            .put("lon", position.lon)
            .put("acc", position.acc ?: JSONObject.NULL)
            .put("alt", position.alt ?: JSONObject.NULL)
            .put("speed", position.speed ?: JSONObject.NULL)
            .put("bearing", position.bearing ?: JSONObject.NULL)
            .put("timestamp", System.currentTimeMillis() / 1000)
        if (link.duration > 0) body.put("duration", link.duration)
        // Joined again on purpose after being removed: the server lets them back in
        if (link.rejoin) body.put("rejoin", true)
        val response = try {
            httpRequest(
                appUrl(link.server, "/guest/${encode(link.token)}"),
                method = "POST",
                headers = headers + ("Content-Type" to "application/json"),
                body = body.toString(),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "guest update failed", e)
            return GuestSendResult.FAILED to 0
        }
        if (response.ok) return GuestSendResult.OK to response.status
        // Only the app's own answers are final: a plain 404 page (the app
        // disabled on the server for a moment) must not end the link
        val error = response.jsonObject()?.optString("error")
        val result = when {
            response.status == 403 && error == "removed" -> GuestSendResult.REMOVED
            response.status == 404 && error == "not_found" -> GuestSendResult.GONE
            else -> GuestSendResult.FAILED
        }
        Log.w(TAG, "guest update: HTTP ${response.status} $error")
        return result to response.status
    }

    /** The group's name and owner, or null if the invite doesn't work (or no connection). */
    suspend fun fetchGroupInfo(server: String, token: String): GroupInfo? = try {
        val response = httpRequest(appUrl(server, "/join/${encode(token)}/info"), headers = headers)
        response.jsonObject()?.takeIf { response.ok }?.let {
            GroupInfo(it.optString("name"), it.optString("ownerDisplayName"))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "group info failed", e)
        null
    }

    suspend fun fetchPositions(link: GuestLink): GuestPositions {
        val response = try {
            httpRequest(
                appUrl(link.server, "/guest/${encode(link.token)}/positions?name=${encode(link.name)}"),
                headers = headers,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "guest positions failed", e)
            return GuestPositions.Failed
        }
        if (response.ok) {
            val array = response.jsonArray() ?: return GuestPositions.Failed
            return GuestPositions.Members((0 until array.length()).map { parseMember(array.getJSONObject(it)) })
        }
        // A removed guest gets the same; ending the link is the sharing service's job
        val error = response.jsonObject()?.optString("error")
        if (response.status == 403 && (error == "not_sharing" || error == "removed")) return GuestPositions.NotSharing
        Log.w(TAG, "guest positions: HTTP ${response.status}")
        return GuestPositions.Failed
    }

    /** Tells the server right away that this guest stopped sharing there. */
    suspend fun stop(link: GuestLink) {
        try {
            httpRequest(
                appUrl(link.server, "/guest/${encode(link.token)}?name=${encode(link.name)}&stop=1"),
                method = "POST",
                headers = headers,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "guest stop failed", e)
        }
    }
}

private const val TAG = "Hereabouts"
