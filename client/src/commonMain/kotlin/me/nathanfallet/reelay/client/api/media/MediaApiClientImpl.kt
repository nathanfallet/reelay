package me.nathanfallet.reelay.client.api.media

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.plugins.resources.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.client.request.forms.*
import me.nathanfallet.reelay.api.requests.media.ImportMediaRequest
import me.nathanfallet.reelay.api.resources.media.MediaApi
import me.nathanfallet.reelay.api.responses.media.MediaListResponse
import me.nathanfallet.reelay.api.responses.media.MediaResponse
import me.nathanfallet.reelay.api.responses.media.UploadMediaResponse

/** [MediaApiClient] backed by the shared Ktor [HttpClient]. */
class MediaApiClientImpl(
    private val client: HttpClient,
) : MediaApiClient {

    override suspend fun getAll(limit: Long, offset: Long): MediaListResponse = client.get(MediaApi(limit, offset)).body()

    override suspend fun get(id: Long): MediaResponse = client.get(MediaApi.Id(id = id)).body()

    override suspend fun upload(fileName: String, contentType: String, bytes: ByteArray): UploadMediaResponse = client
        .post(MediaApi()) {
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append("file", bytes, Headers.build {
                            append(HttpHeaders.ContentType, contentType)
                            append(HttpHeaders.ContentDisposition, "filename=\"$fileName\"")
                        })
                    }
                )
            )
        }
        .body()

    override suspend fun import(request: ImportMediaRequest): UploadMediaResponse = client
        .post(MediaApi.Import()) {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        .body()

    override suspend fun delete(id: Long) {
        client.delete(MediaApi.Id(id = id))
    }

}
