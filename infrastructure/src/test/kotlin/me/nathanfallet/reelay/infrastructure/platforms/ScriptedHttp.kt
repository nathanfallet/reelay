package me.nathanfallet.reelay.infrastructure.platforms

import io.ktor.client.*
import io.ktor.client.engine.mock.*
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.http.*
import io.ktor.http.content.*
import kotlinx.coroutines.flow.Flow
import me.nathanfallet.reelay.domain.models.media.MediaProbeResult
import me.nathanfallet.reelay.domain.models.media.StoredFile
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.repositories.SettingsRepository
import me.nathanfallet.reelay.domain.services.MediaStorage
import me.nathanfallet.reelay.domain.services.RuntimeSettings

/**
 * A scripted platform API for adapter tests: queue an answer per method and path, then read back every
 * request the adapter sent (method, path, query, headers, body).
 */
class ScriptedHttp {

    data class Call(
        val method: HttpMethod,
        val url: Url,
        val headers: Headers,
        val contentType: String?,
        val body: String,
        val bodySize: Int,
    ) {
        val path get() = url.encodedPath
        val query get() = url.parameters
        val form get() = parseQueryString(body)
    }

    val calls = mutableListOf<Call>()
    private val responses = mutableListOf<Pair<(Call) -> Boolean, MockRequestHandleScope.(Call) -> HttpResponseData>>()

    fun on(method: HttpMethod, path: String, respond: MockRequestHandleScope.(Call) -> HttpResponseData) {
        responses += ({ c: Call -> c.method == method && c.path == path } to respond)
    }

    fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK, headers: Headers = Headers.Empty) =
        respond(body, status, Headers.build {
            appendAll(headers)
            append(HttpHeaders.ContentType, "application/json")
        })

    private val engine = MockEngine { request ->
        val content = request.body
        val bytes = when (content) {
            is TextContent -> content.text.encodeToByteArray()
            is FormDataContent -> content.formData.formUrlEncode().encodeToByteArray()
            is OutgoingContent.ByteArrayContent -> content.bytes()
            else -> ByteArray(0)
        }
        val call = Call(
            request.method, request.url, request.headers, content.contentType?.toString(),
            if (bytes.size <= 100_000) bytes.decodeToString() else "", bytes.size,
        )
        calls += call
        val index = responses.indexOfFirst { it.first(call) }
        check(index >= 0) { "Unexpected call ${call.method.value} ${call.path}" }
        responses.removeAt(index).second(this, call)
    }

    val client = HttpClient(engine)

}

/** Runtime settings backed by a map. */
fun runtimeSettings(vararg values: Pair<Setting, String>) = RuntimeSettings(object : SettingsRepository {
    private val map = values.toMap()
    override suspend fun get(setting: Setting) = map[setting]
    override suspend fun storedKeys() = map.keys
    override suspend fun set(setting: Setting, value: String?) = Unit
})

/** A media storage holding files of any size, all zeros, that records what was read. */
class ZeroMediaStorage : MediaStorage {
    val reads = mutableListOf<Pair<Long, Int>>()

    override suspend fun read(storageKey: String, offset: Long, length: Int): ByteArray {
        reads += offset to length
        return ByteArray(length)
    }

    override suspend fun write(fileName: String, chunks: Flow<ByteArray>): StoredFile = error("Not used")
    override suspend fun delete(storageKey: String) = Unit
    override suspend fun probe(storageKey: String, contentType: String): MediaProbeResult = error("Not used")
}
