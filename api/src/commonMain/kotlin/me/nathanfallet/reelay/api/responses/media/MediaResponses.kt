package me.nathanfallet.reelay.api.responses.media

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/** A media of the library. [kind] is VIDEO or IMAGE. */
@Serializable
data class MediaResponse(
    val id: Long,
    val kind: String,
    val fileName: String,
    val contentType: String,
    val sizeBytes: Long,
    val sha256: String,
    val durationSeconds: Double?,
    val width: Int?,
    val height: Int?,
    val createdAt: Instant,
)

@Serializable
data class MediaListResponse(val media: List<MediaResponse>)

/** An uploaded media; [duplicate] when the same file was already in the library (that one is returned). */
@Serializable
data class UploadMediaResponse(val media: MediaResponse, val duplicate: Boolean)
