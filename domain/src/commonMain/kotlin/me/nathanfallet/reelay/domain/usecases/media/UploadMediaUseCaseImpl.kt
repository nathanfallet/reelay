package me.nathanfallet.reelay.domain.usecases.media

import me.nathanfallet.reelay.domain.models.media.MediaAssetPayload
import me.nathanfallet.reelay.domain.models.media.MediaKind
import me.nathanfallet.reelay.domain.repositories.MediaAssetsRepository
import me.nathanfallet.reelay.domain.services.ImportedMedia
import me.nathanfallet.reelay.domain.services.MediaStorage

class UploadMediaUseCaseImpl(
    private val mediaStorage: MediaStorage,
    private val mediaAssetsRepository: MediaAssetsRepository,
) : UploadMediaUseCase {

    override suspend fun invoke(media: ImportedMedia): UploadedMedia {
        val stored = mediaStorage.write(media.fileName, media.chunks)
        mediaAssetsRepository.getBySha256(stored.sha256)?.let { existing ->
            mediaStorage.delete(stored.storageKey)
            return UploadedMedia(existing, duplicate = true)
        }
        if (stored.sizeBytes == 0L) {
            mediaStorage.delete(stored.storageKey)
            throw UnsupportedMediaException("The file is empty.")
        }
        val probe = mediaStorage.probe(stored.storageKey, media.contentType)
        val kind = probe.kind ?: kindOf(media.contentType) ?: run {
            mediaStorage.delete(stored.storageKey)
            throw UnsupportedMediaException("Unsupported file type ${media.contentType}: upload a video or an image.")
        }
        val asset = mediaAssetsRepository.create(
            MediaAssetPayload(
                kind = kind,
                fileName = media.fileName,
                contentType = media.contentType,
                sizeBytes = stored.sizeBytes,
                sha256 = stored.sha256,
                durationSeconds = probe.durationSeconds,
                width = probe.width,
                height = probe.height,
                storageKey = stored.storageKey,
            )
        )
        return UploadedMedia(asset, duplicate = false)
    }

    private fun kindOf(contentType: String): MediaKind? = when {
        contentType.startsWith("video/") -> MediaKind.VIDEO
        contentType.startsWith("image/") -> MediaKind.IMAGE
        else -> null
    }

}
