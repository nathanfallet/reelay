package me.nathanfallet.reelay.client.api.media

import me.nathanfallet.reelay.api.requests.media.ImportMediaRequest
import me.nathanfallet.reelay.api.responses.media.MediaListResponse
import me.nathanfallet.reelay.api.responses.media.MediaResponse
import me.nathanfallet.reelay.api.responses.media.UploadMediaResponse

/** The media library. */
interface MediaApiClient {
    suspend fun getAll(limit: Long = 50, offset: Long = 0): MediaListResponse
    suspend fun get(id: Long): MediaResponse
    suspend fun upload(fileName: String, contentType: String, bytes: ByteArray): UploadMediaResponse
    suspend fun import(request: ImportMediaRequest): UploadMediaResponse
    suspend fun delete(id: Long)
}
