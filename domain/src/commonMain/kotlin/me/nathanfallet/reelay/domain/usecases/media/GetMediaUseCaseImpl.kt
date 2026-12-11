package me.nathanfallet.reelay.domain.usecases.media

import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.repositories.MediaAssetsRepository

class GetMediaUseCaseImpl(
    private val mediaAssetsRepository: MediaAssetsRepository,
) : GetMediaUseCase {

    override suspend fun invoke(id: Long): MediaAsset? = mediaAssetsRepository.get(id)

}
