package me.nathanfallet.reelay.domain.usecases.media

import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.repositories.MediaAssetsRepository
import me.nathanfallet.reelay.domain.services.MediaLinks

class OpenMediaLinkUseCaseImpl(
    private val mediaLinks: MediaLinks,
    private val mediaAssetsRepository: MediaAssetsRepository,
) : OpenMediaLinkUseCase {

    override suspend fun invoke(mediaId: Long, expiresAtEpochSeconds: Long, signature: String): MediaAsset? {
        if (!mediaLinks.verify(mediaId, expiresAtEpochSeconds, signature)) return null
        return mediaAssetsRepository.get(mediaId)
    }

}
