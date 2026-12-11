package me.nathanfallet.reelay.presentation.config

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import java.security.MessageDigest

/** The cookie the web login sets: a digest of the access token, never the token itself. */
const val SESSION_COOKIE = "reelay_session"

/**
 * Paths that stay open with an access token configured: the probe, the login page, the static assets,
 * the OAuth callbacks (the platform redirects the browser there) and the signed media links the
 * platforms fetch.
 */
private val openPrefixes = listOf("/health", "/login", "/css/", "/js/", "/oauth/", "/media-files/")

/**
 * Optional access gate. Without `REELAY_ACCESS_TOKEN`, reelay is a local tool: no auth, and
 * the MCP endpoint only answers local hosts. With it, every other request needs
 * `Authorization: Bearer <token>` (API, MCP) or the session cookie set by the login form (web UI).
 */
fun Application.configureSecurity() {
    val accessToken = accessToken() ?: return
    val expected = digest(accessToken)
    intercept(ApplicationCallPipeline.Plugins) {
        val path = call.request.path()
        if (openPrefixes.any { path == it.trimEnd('/') || path.startsWith(it) }) return@intercept

        val bearer = call.request.headers[HttpHeaders.Authorization]
            ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
            ?.substring(7)?.trim()
        val presented = bearer?.let(::digest) ?: call.request.cookies[SESSION_COOKIE]
        if (presented != null && MessageDigest.isEqual(presented.toByteArray(), expected.toByteArray())) {
            return@intercept
        }

        val wantsHtml = call.request.accept()?.contains("text/html") == true
        if (wantsHtml && call.request.httpMethod == HttpMethod.Get) {
            call.respondRedirect("/login?next=" + path.encodeURLParameter())
        } else {
            call.respond(HttpStatusCode.Unauthorized, "A valid access token is required.")
        }
        finish()
    }
}

/** The configured access token, or null when reelay runs open (local use). */
fun Application.accessToken(): String? =
    environment.config.propertyOrNull("security.accessToken")?.getString()?.takeIf { it.isNotBlank() }

/** The value the session cookie carries for [token]: SHA-256, hex. */
fun digest(token: String): String =
    MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).joinToString("") { "%02x".format(it) }
