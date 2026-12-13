package me.nathanfallet.reelay.presentation.routes.web

import io.ktor.http.*
import io.ktor.server.freemarker.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.plugins.*
import io.ktor.server.routing.*
import me.nathanfallet.reelay.presentation.config.LoginThrottle
import me.nathanfallet.reelay.presentation.config.SESSION_COOKIE
import me.nathanfallet.reelay.presentation.config.digest
import me.nathanfallet.reelay.presentation.views.LayoutView
import me.nathanfallet.reelay.presentation.views.LoginView
import java.security.MessageDigest

/**
 * The login form, only meaningful when [accessToken] is set. Wrong tokens are counted per client
 * address by [throttle], which refuses an address that keeps guessing.
 */
fun Route.loginWebRoutes(accessToken: String?, throttle: LoginThrottle = LoginThrottle()) {
    get("/login") {
        if (accessToken == null) return@get call.respondRedirect("/")
        val next = safeNext(call.request.queryParameters["next"])
        val error = call.request.queryParameters["error"]?.let { "Wrong token." }
        call.respond(FreeMarkerContent("login.ftl", mapOf("view" to LoginView(LayoutView("Sign in", ""), next, error))))
    }
    post("/login") {
        if (accessToken == null) return@post call.respondRedirect("/")
        val address = call.request.origin.remoteAddress
        throttle.retryAfter(address)?.let { wait ->
            val minutes = wait.inWholeMinutes + 1
            val view = LoginView(LayoutView("Sign in", ""), "/", "Too many wrong tokens: try again in $minutes min.")
            call.response.headers.append(HttpHeaders.RetryAfter, wait.inWholeSeconds.coerceAtLeast(1).toString())
            return@post call.respond(HttpStatusCode.TooManyRequests, FreeMarkerContent("login.ftl", mapOf("view" to view)))
        }
        val params = call.receiveParameters()
        val next = safeNext(params["next"])
        val token = params["token"].orEmpty()
        if (!MessageDigest.isEqual(token.toByteArray(), accessToken.toByteArray())) {
            throttle.failed(address)
            return@post call.respondRedirect("/login?error=1&next=" + next.encodeURLParameter())
        }
        throttle.succeeded(address)
        call.response.cookies.append(
            Cookie(
                name = SESSION_COOKIE,
                value = digest(accessToken),
                httpOnly = true,
                secure = call.request.origin.scheme == "https",
                path = "/",
                maxAge = 60 * 60 * 24 * 30,
                extensions = mapOf("SameSite" to "Lax"),
            )
        )
        call.respondRedirect(next)
    }
}

/** Only same-site paths: `next` never becomes an open redirect. */
private fun safeNext(next: String?): String =
    next?.takeIf { it.startsWith("/") && !it.startsWith("//") } ?: "/"
