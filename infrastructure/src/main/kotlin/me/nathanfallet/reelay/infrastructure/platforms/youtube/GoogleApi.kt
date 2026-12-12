package me.nathanfallet.reelay.infrastructure.platforms.youtube

import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.*
import kotlinx.serialization.json.*
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.infrastructure.platforms.array
import me.nathanfallet.reelay.infrastructure.platforms.obj
import me.nathanfallet.reelay.infrastructure.platforms.string
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** Where the Google APIs live; overridable for tests. */
data class GoogleEndpoints(
    val authorize: String = "https://accounts.google.com/o/oauth2/v2/auth",
    val token: String = "https://oauth2.googleapis.com/token",
    val youtube: String = "https://www.googleapis.com/youtube/v3",
    val upload: String = "https://www.googleapis.com/upload/youtube/v3/videos",
    val analytics: String = "https://youtubeanalytics.googleapis.com/v2/reports",
)

/** Runs Google API requests and turns their errors into [PlatformException]s. */
class GoogleApi(private val clock: Clock = Clock.System) {

    /** Runs a request and returns its JSON body (empty for a 204), or throws the matching [PlatformException]. */
    suspend fun call(request: suspend () -> HttpResponse): JsonObject {
        val response = send(request)
        val text = response.bodyAsText()
        val json = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()
        if (response.status.isSuccess()) return json ?: JsonObject(emptyMap())
        throw error(response.status, json)
    }

    /** Runs a request and returns the response as is (for the upload protocol's 308s), network failures mapped. */
    suspend fun send(request: suspend () -> HttpResponse): HttpResponse = try {
        request()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // The exception's message may hold a URL: only its type goes out.
        throw PlatformException.Transient("YouTube could not be reached (${e::class.simpleName}).")
    }

    fun error(status: HttpStatusCode, json: JsonObject?): PlatformException {
        // Two shapes: API errors {"error": {"code", "message", "errors": [{"reason"}]}}, OAuth errors {"error": "invalid_grant"}.
        val error = json?.obj("error")
        val oauthError = (json?.get("error") as? JsonPrimitive)?.contentOrNull
        val reason = error?.array("errors")?.firstOrNull()?.let { (it as? JsonObject)?.string("reason") }
            ?: error?.string("status")
        val text = error?.string("message") ?: json?.string("error_description") ?: oauthError ?: "HTTP ${status.value}"
        val message = "YouTube: $text" + (reason?.let { " ($it)" } ?: "")
        return when {
            oauthError == "invalid_grant" || status == HttpStatusCode.Unauthorized -> PlatformException.AuthExpired(message)
            reason in DAILY_LIMITS -> PlatformException.RateLimited(message, untilPacificMidnight())
            reason in RATE_LIMITS || status == HttpStatusCode.TooManyRequests -> PlatformException.RateLimited(message, 15.minutes)
            status.value >= 500 -> PlatformException.Transient(message)
            else -> PlatformException.Rejected(message)
        }
    }

    /** YouTube quotas reset at midnight Pacific time. */
    private fun untilPacificMidnight(): Duration {
        val zone = TimeZone.of("America/Los_Angeles")
        val now = clock.now()
        val tomorrow = now.toLocalDateTime(zone).date.plus(1, DateTimeUnit.DAY)
        return (tomorrow.atStartOfDayIn(zone) - now).coerceAtLeast(1.hours)
    }

    companion object {
        private val DAILY_LIMITS = setOf("quotaExceeded", "dailyLimitExceeded", "uploadLimitExceeded")
        private val RATE_LIMITS = setOf("rateLimitExceeded", "userRateLimitExceeded", "RESOURCE_EXHAUSTED")
    }

}
