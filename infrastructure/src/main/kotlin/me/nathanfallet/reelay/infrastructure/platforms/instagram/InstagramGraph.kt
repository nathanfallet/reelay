package me.nathanfallet.reelay.infrastructure.platforms.instagram

import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import me.nathanfallet.reelay.infrastructure.platforms.*
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * Where the Instagram API lives (overridable in tests): graph.instagram.com and Instagram's own login
 * for Instagram login, graph.facebook.com and Facebook Login for Business for Unified login.
 */
data class InstagramEndpoints(
    val graph: String = "https://graph.instagram.com",
    val api: String = "https://api.instagram.com",
    val authorize: String = "https://www.instagram.com/oauth/authorize",
    val facebookGraph: String = "https://graph.facebook.com",
    val facebookDialog: String = "https://www.facebook.com/dialog/oauth",
)

/**
 * The HTTP side of the Instagram API: versioned Graph calls on [InstagramEndpoints.graph] authorized by
 * a Bearer header, and every failure turned into a [PlatformException] (rate limits with the delay Meta
 * asks for, expired tokens, temporary errors). No message ever carries a URL, so no token can leak
 * into an error or a log.
 */
class InstagramGraph(
    private val httpClient: HttpClient,
    private val runtimeSettings: RuntimeSettings,
    val endpoints: InstagramEndpoints = InstagramEndpoints(),
) {

    /** The same client on graph.facebook.com, where Unified login tokens are used. */
    fun onFacebook(): InstagramGraph = InstagramGraph(httpClient, runtimeSettings, endpoints.copy(graph = endpoints.facebookGraph))

    /** The versioned URL of [path]. */
    suspend fun url(path: String): String {
        val version = runtimeSettings.string(Setting.INSTAGRAM_API_VERSION) ?: "v27.0"
        return "${endpoints.graph}/$version/$path"
    }

    suspend fun get(path: String, token: String, params: Map<String, String> = emptyMap()): JsonObject =
        getUrl(url(path), token, params)

    /** A GET on a full URL (a paging `next` link). */
    suspend fun getUrl(url: String, token: String, params: Map<String, String> = emptyMap()): JsonObject = call {
        httpClient.get(url) {
            bearerAuth(token)
            params.forEach { (key, value) -> parameter(key, value) }
        }
    }

    suspend fun post(path: String, token: String, form: Map<String, String>): JsonObject {
        val target = url(path)
        return call {
            httpClient.submitForm(target, parameters { form.forEach { (key, value) -> append(key, value) } }) {
                bearerAuth(token)
            }
        }
    }

    suspend fun postJson(path: String, token: String, body: JsonObject): JsonObject {
        val target = url(path)
        return call {
            httpClient.post(target) {
                bearerAuth(token)
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
        }
    }

    /** Runs a request and returns its JSON body, or throws the matching [PlatformException]. */
    suspend fun call(request: suspend () -> HttpResponse): JsonObject {
        val response = try {
            request()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The exception's message may hold the URL: only its type goes out.
            throw PlatformException.Transient("Instagram could not be reached (${e::class.simpleName}).")
        }
        val json = runCatching { Json.parseToJsonElement(response.bodyAsText()) as? JsonObject }.getOrNull()
        if (response.status.isSuccess() && json != null && json["error"] == null) return json
        throw error(response.status, response.headers, json)
    }

    companion object {

        /** Meta's throttling codes: app, user, BUC and custom limits, and the publishing quota. */
        private val RATE_LIMIT_CODES = setOf(4, 9, 17, 32, 613, 80001, 80002, 80006)
        private const val PUBLISHING_LIMIT_SUBCODE = 2207042

        /** Expired, revoked or invalidated sessions. */
        private val AUTH_SUBCODES = setOf(458, 459, 460, 463, 464, 467, 492)

        fun error(status: HttpStatusCode, headers: Headers, json: JsonObject?): PlatformException {
            val error = json?.obj("error")
            val code = error?.long("code")?.toInt() ?: json?.long("code")?.toInt()
            val subcode = error?.long("error_subcode")?.toInt()
            val text = error?.string("error_user_msg") ?: error?.string("message") ?: json?.string("error_message")
                ?: "HTTP ${status.value}"
            val message = "Instagram: $text" + (code?.let { " (code $it${subcode?.let { s -> "/$s" } ?: ""})" } ?: "")
            return when {
                code == 190 || code == 102 || subcode in AUTH_SUBCODES -> PlatformException.AuthExpired(message)
                code in RATE_LIMIT_CODES || subcode == PUBLISHING_LIMIT_SUBCODE || status == HttpStatusCode.TooManyRequests ->
                    PlatformException.RateLimited(message, retryAfter(headers, subcode))

                error?.bool("is_transient") == true || code == 1 || code == 2 || status.value >= 500 ->
                    PlatformException.Transient(message)

                else -> PlatformException.Rejected(message)
            }
        }

        /** The wait Meta announces in `X-Business-Use-Case-Usage`, else a sensible default. */
        fun retryAfter(headers: Headers, subcode: Int?): Duration {
            val announced = headers["X-Business-Use-Case-Usage"]?.let { header ->
                runCatching {
                    (Json.parseToJsonElement(header) as JsonObject).values
                        .flatMap { (it as? JsonArray).orEmpty() }
                        .mapNotNull { (it as? JsonObject)?.long("estimated_time_to_regain_access") }
                        .maxOrNull()
                }.getOrNull()
            }
            return when {
                announced != null && announced > 0 -> announced.minutes
                subcode == PUBLISHING_LIMIT_SUBCODE -> 1.hours
                else -> 15.minutes
            }
        }

    }

}
