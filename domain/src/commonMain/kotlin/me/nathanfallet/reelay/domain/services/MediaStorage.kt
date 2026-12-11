package me.nathanfallet.reelay.domain.services

import kotlinx.coroutines.flow.Flow
import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.models.media.MediaProbeResult
import me.nathanfallet.reelay.domain.models.media.StoredFile

/**
 * Where the media files live (a local directory by default). Files are written and read in chunks,
 * so a 300 MB video never sits in memory.
 */
interface MediaStorage {

    /** Writes [chunks] to a new file, computing its size and SHA-256 on the way. */
    suspend fun write(fileName: String, chunks: Flow<ByteArray>): StoredFile

    /** Reads up to [length] bytes from [offset]; fewer at the end of the file. */
    suspend fun read(storageKey: String, offset: Long, length: Int): ByteArray

    suspend fun delete(storageKey: String)

    /** Looks at the file's header: kind, duration and dimensions, when the format is known. */
    suspend fun probe(storageKey: String, contentType: String): MediaProbeResult

}

/** Signed, expiring public links to the media, for the platforms that download what they publish. */
interface MediaLinks {

    /** A URL the platform can fetch [asset] from, under the public base URL. */
    suspend fun publicUrl(asset: MediaAsset): String

    /** Whether a link's [signature] is valid for [mediaId] and has not expired at [expiresAtEpochSeconds]. */
    fun verify(mediaId: Long, expiresAtEpochSeconds: Long, signature: String): Boolean

}

/** Where the bytes of an import come from (a URL or a server-side path), as a chunk stream. */
interface MediaSources {

    /** Downloads [url]; the file name and content type come from the response when possible. */
    suspend fun fromUrl(url: String): ImportedMedia

    /** Reads a file on the machine reelay runs on (handy for a local agent). */
    suspend fun fromPath(path: String): ImportedMedia

}

/** A file about to be stored. */
class ImportedMedia(
    val fileName: String,
    val contentType: String,
    val chunks: Flow<ByteArray>,
)
