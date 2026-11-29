package de.jannesklee.hereabouts.net

import java.io.IOException
import java.net.URLEncoder

/**
 * Nextcloud Login Flow v2: the app asks the server for a login page, the user
 * logs in and grants access in their browser, and the app asks the server
 * every second until it hands over a freshly created app password.
 * https://docs.nextcloud.com/server/latest/developer_manual/client_apis/LoginFlow/index.html#login-flow-v2
 */
object LoginFlow {
    /** The server keeps a started login valid for 20 minutes. */
    const val TIMEOUT_MS = 20 * 60 * 1000L

    data class Pending(val loginUrl: String, val pollEndpoint: String, val pollToken: String)

    data class Credentials(val loginName: String, val appPassword: String)

    /** Throws when the server can't be reached or isn't a Nextcloud. */
    suspend fun start(server: String): Pending {
        val response = httpRequest(
            "${withScheme(server)}/index.php/login/v2",
            method = "POST",
            headers = mapOf("Accept" to "application/json"),
        )
        if (!response.ok) throw IOException("login/v2 returned HTTP ${response.status}")
        val o = response.jsonObject() ?: throw IOException("login/v2 didn't return JSON")
        val poll = o.optJSONObject("poll") ?: throw IOException("login/v2: no poll data")
        return Pending(
            loginUrl = o.getString("login"),
            pollEndpoint = poll.getString("endpoint"),
            pollToken = poll.getString("token"),
        )
    }

    /** Returns null while the user hasn't granted access yet (the server answers 404). */
    suspend fun poll(pending: Pending): Credentials? {
        val response = httpRequest(
            pending.pollEndpoint,
            method = "POST",
            headers = mapOf(
                "Accept" to "application/json",
                "Content-Type" to "application/x-www-form-urlencoded",
            ),
            body = "token=" + URLEncoder.encode(pending.pollToken, "UTF-8"),
        )
        if (response.status == 404) return null
        if (!response.ok) throw IOException("login/v2/poll returned HTTP ${response.status}")
        val o = response.jsonObject() ?: throw IOException("login/v2/poll didn't return JSON")
        return Credentials(loginName = o.getString("loginName"), appPassword = o.getString("appPassword"))
    }
}

/** Adds https:// when the user typed only a host name. */
fun withScheme(url: String): String {
    val trimmed = normalizeUrl(url)
    return if (Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)) trimmed else "https://$trimmed"
}
