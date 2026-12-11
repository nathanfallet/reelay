package me.nathanfallet.reelay.domain.usecases.media

import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.services.ImportedMedia

/**
 * Stores a media file and registers it as an asset. The same bytes uploaded twice (same SHA-256) give
 * back the existing asset, and the second copy is dropped. Duration and dimensions are probed from the
 * file; a file that is neither a video nor an image is refused.
 */
interface UploadMediaUseCase {

    suspend operator fun invoke(media: ImportedMedia): UploadedMedia

}

/** The asset, and whether it already existed (a duplicate upload). */
data class UploadedMedia(
    val asset: MediaAsset,
    val duplicate: Boolean,
)

/** A file reelay cannot publish (not a video, not an image). */
class UnsupportedMediaException(message: String) : IllegalArgumentException(message)
