package me.nathanfallet.reelay.domain.usecases.posts

import me.nathanfallet.reelay.domain.models.posts.PostDetail
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.repositories.PostsRepository
import me.nathanfallet.reelay.domain.repositories.PublicationsRepository
import kotlin.time.Clock

class CancelPostUseCaseImpl(
    private val postsRepository: PostsRepository,
    private val publicationsRepository: PublicationsRepository,
    private val clock: Clock = Clock.System,
) : CancelPostUseCase {

    override suspend fun invoke(id: Long, accountIds: List<Long>?): PostDetail? {
        val post = postsRepository.get(id) ?: return null
        val now = clock.now()
        publicationsRepository.listByPost(id)
            .filter { accountIds == null || it.accountId in accountIds }
            .forEach { publicationsRepository.transition(it.id, CANCELLABLE, PublicationState.CANCELLED, now) }
        return PostDetail(post, publicationsRepository.listByPost(id))
    }

    companion object {
        /** A queued publication can still be cancelled: the worker re-checks the state before publishing. */
        val CANCELLABLE = setOf(PublicationState.SCHEDULED, PublicationState.QUEUED, PublicationState.FAILED)
    }

}
