package me.nathanfallet.reelay.domain.models.media

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * A video or image file reelay keeps and publishes. [sha256] spots duplicates: uploading the same file
 * twice returns the existing asset. Duration and dimensions are probed from the file when possible
 * (null when unknown — never guessed).
 */
@Serializable
data class MediaAsset(
    val id: Long,
    val kind: MediaKind,
    val fileName: String,
    val contentType: String,
    val sizeBytes: Long,
    val sha256: String,
    val durationSeconds: Double?,
    val width: Int?,
    val height: Int?,
    val storageKey: String,
    val createdAt: Instant,
)

@Serializable
enum class MediaKind { VIDEO, IMAGE }

/** What it takes to register a stored file as an asset. */
data class MediaAssetPayload(
    val kind: MediaKind,
    val fileName: String,
    val contentType: String,
    val sizeBytes: Long,
    val sha256: String,
    val durationSeconds: Double?,
    val width: Int?,
    val height: Int?,
    val storageKey: String,
)

/** A file written to the media storage: where, how big, and its fingerprint. */
data class StoredFile(
    val storageKey: String,
    val sizeBytes: Long,
    val sha256: String,
)

/** What a file's header says about it (null when the format is not recognized). */
data class MediaProbeResult(
    val kind: MediaKind?,
    val durationSeconds: Double?,
    val width: Int?,
    val height: Int?,
)
