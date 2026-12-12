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
    rejectCrossSiteWrites()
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

/**
 * A web page of another site must not drive this one: a form on any site can post to
 * `http://localhost:8090`, and without an access token nothing else would stop it. Browsers send an
 * `Origin` header with such posts, so a write whose origin is not this host is refused. Agents and
 * scripts send no `Origin`, and a request carrying an `Authorization` header cannot come from a plain
 * cross-site form (CORS governs it), so neither is affected.
 */
private fun Application.rejectCrossSiteWrites() {
    intercept(ApplicationCallPipeline.Plugins) {
        val method = call.request.httpMethod
        if (method == HttpMethod.Get || method == HttpMethod.Head || method == HttpMethod.Options) return@intercept
        if (call.request.headers[HttpHeaders.Authorization] != null) return@intercept
        val origin = call.request.headers[HttpHeaders.Origin] ?: return@intercept
        val originHost = runCatching { Url(origin).hostWithPortIfSpecified }.getOrNull()
        val host = call.request.headers[HttpHeaders.Host]
        if (originHost != null && host != null && (originHost.equals(host, ignoreCase = true) || sameHostDefaultPort(origin, host))) {
            return@intercept
        }
        call.respond(HttpStatusCode.Forbidden, "Cross-site requests are not allowed.")
        finish()
    }
}

/** `https://example.com` and a Host header of `example.com:443` are the same origin. */
private fun sameHostDefaultPort(origin: String, host: String): Boolean {
    val url = runCatching { Url(origin) }.getOrNull() ?: return false
    return "${url.host}:${url.port}".equals(host, ignoreCase = true)
}

/** The configured access token, or null when reelay runs open (local use). */
fun Application.accessToken(): String? =
    environment.config.propertyOrNull("security.accessToken")?.getString()?.takeIf { it.isNotBlank() }

/** The value the session cookie carries for [token]: SHA-256, hex. */
fun digest(token: String): String =
    MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).joinToString("") { "%02x".format(it) }
