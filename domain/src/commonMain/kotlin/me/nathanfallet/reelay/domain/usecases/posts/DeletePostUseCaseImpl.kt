package me.nathanfallet.reelay.domain.usecases.posts

import me.nathanfallet.reelay.domain.models.posts.PostLockedException
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.repositories.PostsRepository
import me.nathanfallet.reelay.domain.repositories.PublicationsRepository

class DeletePostUseCaseImpl(
    private val postsRepository: PostsRepository,
    private val publicationsRepository: PublicationsRepository,
) : DeletePostUseCase {

    override suspend fun invoke(id: Long): Boolean {
        postsRepository.get(id) ?: return false
        val active = publicationsRepository.listByPost(id).filter { it.state !in DELETABLE }
        if (active.isNotEmpty()) {
            throw PostLockedException("This post has publications that are live or in progress: it cannot be deleted.")
        }
        return postsRepository.delete(id)
    }

    companion object {
        private val DELETABLE = setOf(PublicationState.SCHEDULED, PublicationState.CANCELLED, PublicationState.FAILED)
    }

}
