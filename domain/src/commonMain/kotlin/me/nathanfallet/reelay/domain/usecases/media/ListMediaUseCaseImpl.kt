package me.nathanfallet.reelay.domain.usecases.media

import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.repositories.MediaAssetsRepository

class ListMediaUseCaseImpl(
    private val mediaAssetsRepository: MediaAssetsRepository,
) : ListMediaUseCase {

    override suspend fun invoke(limit: Long, offset: Long): List<MediaAsset> = mediaAssetsRepository.list(limit, offset)

}
