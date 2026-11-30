package de.jannesklee.hereabouts.net

import java.net.URI
import java.net.URLDecoder

/** The parts of an invite link (`https://cloud.example.com/apps/hereabouts/join/<token>`). */
data class InviteLink(
    /** The Nextcloud address, including a path it's installed under, without index.php. */
    val server: String,
    val token: String,
)

/**
 * Reads an invite link as people paste it: with or without index.php, with
 * Nextcloud installed under a path (`https://example.com/nextcloud/…`), with
 * a query or a trailing slash. Null if it isn't an invite link.
 */
fun parseInviteUrl(input: String): InviteLink? {
    val uri = try {
        URI(input.trim())
    } catch (_: Exception) {
        return null
    }
    val scheme = uri.scheme?.lowercase()
    if (scheme != "https" && scheme != "http" || uri.rawAuthority.isNullOrEmpty()) return null
    val parts = (uri.rawPath ?: "").split('/').filter { it.isNotEmpty() }
    val join = parts.indexOf("join")
    if (join < 0 || join + 1 >= parts.size) return null
    var prefix = parts.subList(0, join)
    if (prefix.takeLast(2) == listOf("apps", "hereabouts")) prefix = prefix.dropLast(2)
    if (prefix.lastOrNull() == "index.php") prefix = prefix.dropLast(1)
    val server = (listOf("$scheme://${uri.rawAuthority}") + prefix).joinToString("/")
    return InviteLink(server = server, token = parts[join + 1])
}

/**
 * The invite page's "Open in the Hereabouts app" link opens
 * `hereabouts://join?url=<invite link>`. Returns that invite link, or null
 * for anything else.
 */
fun inviteFromAppLink(link: String?): String? {
    val uri = try {
        URI(link?.trim() ?: return null)
    } catch (_: Exception) {
        return null
    }
    if (uri.scheme?.lowercase() != "hereabouts" || uri.host?.lowercase() != "join") return null
    val value = (uri.rawQuery ?: return null).split('&')
        .firstOrNull { it.startsWith("url=") }
        ?.removePrefix("url=")
        ?: return null
    val invite = try {
        URLDecoder.decode(value, "UTF-8")
    } catch (_: Exception) {
        return null
    }
    return invite.takeIf { parseInviteUrl(it) != null }
}
