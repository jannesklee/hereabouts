package de.jannesklee.hereabouts.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Nextcloud names an app password after the User-Agent of the request that
 * starts the login, so this is what shows up under Settings → Security.
 */
const val USER_AGENT = "Hereabouts (Android)"

class HttpResponse(val status: Int, val body: String) {
    val ok: Boolean get() = status in 200..299

    /** The body as a JSON object, or null if it isn't one (e.g. an HTML error page). */
    fun jsonObject(): JSONObject? = try {
        JSONObject(body)
    } catch (_: Exception) {
        null
    }

    fun jsonArray(): JSONArray? = try {
        JSONArray(body)
    } catch (_: Exception) {
        null
    }
}

/**
 * One HTTP request with Android's built-in client. Throws an IOException when
 * the server can't be reached at all; any HTTP answer, including errors, is
 * returned.
 */
suspend fun httpRequest(
    url: String,
    method: String = "GET",
    headers: Map<String, String> = emptyMap(),
    body: String? = null,
): HttpResponse = withContext(Dispatchers.IO) {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.requestMethod = method
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.setRequestProperty("User-Agent", USER_AGENT)
        headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
        if (method != "GET") {
            // Always send a body, even an empty one: some servers refuse a
            // POST without a Content-Length
            connection.doOutput = true
            connection.outputStream.use { it.write((body ?: "").toByteArray(Charsets.UTF_8)) }
        }
        val status = connection.responseCode
        val stream = if (status >= 400) connection.errorStream else connection.inputStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        HttpResponse(status, text)
    } finally {
        connection.disconnect()
    }
}

private const val TIMEOUT_MS = 15_000
