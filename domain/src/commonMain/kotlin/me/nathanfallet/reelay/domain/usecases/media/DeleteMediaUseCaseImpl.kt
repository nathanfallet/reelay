package me.nathanfallet.reelay.domain.usecases.media

import me.nathanfallet.reelay.domain.repositories.MediaAssetsRepository
import me.nathanfallet.reelay.domain.repositories.PostsRepository
import me.nathanfallet.reelay.domain.services.MediaStorage

class DeleteMediaUseCaseImpl(
    private val mediaAssetsRepository: MediaAssetsRepository,
    private val postsRepository: PostsRepository,
    private val mediaStorage: MediaStorage,
) : DeleteMediaUseCase {

    override suspend fun invoke(id: Long): Boolean {
        val asset = mediaAssetsRepository.get(id) ?: return false
        if (postsRepository.isMediaUsed(id)) throw MediaInUseException(id)
        mediaAssetsRepository.delete(id)
        mediaStorage.delete(asset.storageKey)
        return true
    }

}
