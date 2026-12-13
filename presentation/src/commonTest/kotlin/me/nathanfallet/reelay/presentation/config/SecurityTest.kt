package me.nathanfallet.reelay.presentation.config

import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.config.*
import io.ktor.server.plugins.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import kotlinx.coroutines.test.runTest
import me.nathanfallet.reelay.presentation.routes.web.loginWebRoutes
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** The access gate: no token only on localhost, the token everywhere else, the proxy headers when trusted. */
class SecurityTest {

    private fun ApplicationTestBuilder.app(token: String? = null, trustProxy: Boolean = false, throttle: LoginThrottle = LoginThrottle()) {
        environment {
            config = MapApplicationConfig(
                "security.accessToken" to token.orEmpty(),
                "security.trustProxy" to trustProxy.toString(),
            )
        }
        application {
            configureTemplating()
            configureSecurity()
            routing {
                get("/health") { call.respondText("OK") }
                get("/whoami") { call.respondText("${call.request.origin.scheme}://${call.request.origin.serverHost}") }
                loginWebRoutes(token, throttle)
            }
        }
    }

    @Test
    fun `without a token, only requests to this machine are served`() = testApplication {
        app()

        assertEquals(HttpStatusCode.OK, client.get("/whoami").status)
        val remote = client.get("/whoami") { header(HttpHeaders.Host, "reelay.example.com") }
        assertEquals(HttpStatusCode.ServiceUnavailable, remote.status)
        assertContains(remote.bodyAsText(), "REELAY_ACCESS_TOKEN")
        assertEquals(HttpStatusCode.OK, client.get("/health") { header(HttpHeaders.Host, "reelay.example.com") }.status)
    }

    @Test
    fun `behind a trusted proxy, the browser's scheme and host are the request's`() = testApplication {
        app(token = "t0k3n", trustProxy = true)

        val response = client.get("/whoami") {
            bearerAuth("t0k3n")
            header(HttpHeaders.XForwardedProto, "https")
            header(HttpHeaders.XForwardedHost, "reelay.example.com")
        }

        assertEquals("https://reelay.example.com", response.bodyAsText())
    }

    @Test
    fun `without trusting the proxy, forwarded headers are ignored`() = testApplication {
        app()

        val response = client.get("/whoami") {
            header(HttpHeaders.XForwardedProto, "https")
            header(HttpHeaders.XForwardedHost, "reelay.example.com")
        }

        assertEquals("http://localhost", response.bodyAsText())
    }

    @Test
    fun `a tunnel to a token-less reelay is refused even through a trusted proxy`() = testApplication {
        app(trustProxy = true)

        val response = client.get("/whoami") { header(HttpHeaders.XForwardedHost, "abc.tunnel.example") }

        assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
    }

    @Test
    fun `with a token, every request needs it`() = testApplication {
        app(token = "t0k3n")

        assertEquals(HttpStatusCode.Unauthorized, client.get("/whoami").status)
        assertEquals(HttpStatusCode.OK, client.get("/whoami") { bearerAuth("t0k3n") }.status)
        assertEquals(HttpStatusCode.OK, client.get("/health").status)
    }

    @Test
    fun `an address that keeps guessing the token is held off`() = testApplication {
        app(token = "t0k3n", throttle = LoginThrottle(maxFailures = 2))
        suspend fun login(token: String) = client.submitForm("/login", parameters { append("token", token) })

        assertEquals(HttpStatusCode.Found, login("wrong").status)
        assertEquals(HttpStatusCode.Found, login("wrong").status)
        val held = login("t0k3n")

        assertEquals(HttpStatusCode.TooManyRequests, held.status)
        assertNotNull(held.headers[HttpHeaders.RetryAfter])
        assertContains(held.bodyAsText(), "Too many wrong tokens")
    }

    @Test
    fun `failures leave the window, and a right token clears them`() = runTest {
        var now = Instant.parse("2026-12-13T10:00:00Z")
        val throttle = LoginThrottle(object : Clock {
            override fun now() = now
        }, maxFailures = 2, window = 15.minutes)

        throttle.failed("1.2.3.4")
        throttle.failed("1.2.3.4")
        assertEquals(15.minutes, throttle.retryAfter("1.2.3.4"))
        assertNull(throttle.retryAfter("5.6.7.8"))

        now += 16.minutes
        assertNull(throttle.retryAfter("1.2.3.4"))

        throttle.failed("1.2.3.4")
        throttle.succeeded("1.2.3.4")
        throttle.failed("1.2.3.4")
        assertNull(throttle.retryAfter("1.2.3.4"))
    }

}
