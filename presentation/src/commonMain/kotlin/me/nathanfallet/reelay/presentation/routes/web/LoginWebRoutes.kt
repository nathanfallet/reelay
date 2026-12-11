package me.nathanfallet.reelay.presentation.routes.web

import io.ktor.http.*
import io.ktor.server.freemarker.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.plugins.*
import io.ktor.server.routing.*
import me.nathanfallet.reelay.presentation.config.SESSION_COOKIE
import me.nathanfallet.reelay.presentation.config.digest
import me.nathanfallet.reelay.presentation.views.LayoutView
import me.nathanfallet.reelay.presentation.views.LoginView
import java.security.MessageDigest

/** The login form, only meaningful when [accessToken] is set. */
fun Route.loginWebRoutes(accessToken: String?) {
    get("/login") {
        if (accessToken == null) return@get call.respondRedirect("/")
        val next = safeNext(call.request.queryParameters["next"])
        val error = call.request.queryParameters["error"] != null
        call.respond(FreeMarkerContent("login.ftl", mapOf("view" to LoginView(LayoutView("Sign in", ""), next, error))))
    }
    post("/login") {
        if (accessToken == null) return@post call.respondRedirect("/")
        val params = call.receiveParameters()
        val next = safeNext(params["next"])
        val token = params["token"].orEmpty()
        if (!MessageDigest.isEqual(token.toByteArray(), accessToken.toByteArray())) {
            return@post call.respondRedirect("/login?error=1&next=" + next.encodeURLParameter())
        }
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
