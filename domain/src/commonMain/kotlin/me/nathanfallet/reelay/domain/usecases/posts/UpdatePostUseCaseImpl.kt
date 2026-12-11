package me.nathanfallet.reelay.domain.usecases.posts

import me.nathanfallet.reelay.domain.models.posts.PostDetail
import me.nathanfallet.reelay.domain.models.posts.PostLockedException
import me.nathanfallet.reelay.domain.models.posts.PostPayload
import me.nathanfallet.reelay.domain.models.posts.preview
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.repositories.PostsRepository
import me.nathanfallet.reelay.domain.repositories.PublicationsRepository
import me.nathanfallet.reelay.domain.services.PublicationDispatcher
import kotlin.time.Clock

class UpdatePostUseCaseImpl(
    private val postsRepository: PostsRepository,
    private val publicationsRepository: PublicationsRepository,
    private val postPlanner: PostPlanner,
    private val publicationDispatcher: PublicationDispatcher,
    private val clock: Clock = Clock.System,
) : UpdatePostUseCase {

    override suspend fun invoke(id: Long, payload: PostPayload, accountIds: List<Long>?): PostDetail? {
        val now = clock.now()
        val post = postsRepository.get(id) ?: return null
        val publications = publicationsRepository.listByPost(id)
        publications.firstOrNull { it.state !in EDITABLE }?.let {
            throw PostLockedException("This post is already ${it.state.name.lowercase().replace('_', ' ')} on an account: it can no longer be edited.")
        }

        val media = postPlanner.media(payload)
        val scheduled = publications.filter { it.state == PublicationState.SCHEDULED }
        val wanted = accountIds?.distinct() ?: scheduled.map { it.accountId }
        val at = maxOf(payload.scheduledAt ?: post.scheduledAt ?: now, now)
        val targets = postPlanner.targets(wanted, payload.preview(now), media)
        postPlanner.checkCadence(targets, at, ignorePublicationIds = publications.map { it.id }.toSet())

        postsRepository.update(id, payload.copy(scheduledAt = if (targets.isEmpty()) payload.scheduledAt else at))
        scheduled.filter { it.accountId !in wanted }.forEach {
            publicationsRepository.transition(it.id, setOf(PublicationState.SCHEDULED), PublicationState.CANCELLED, now)
        }
        val kept = scheduled.filter { it.accountId in wanted }.map {
            publicationsRepository.update(it.copy(scheduledAt = at, updatedAt = now))
        }
        val added = targets.filter { target -> kept.none { it.accountId == target.account.id } }.map { target ->
            publicationsRepository.create(id, target.account.id, target.account.platform, target.adapter.publicationMethod, PublicationState.SCHEDULED, at)
        }
        if (at <= now) (kept + added).forEach { publicationDispatcher.dispatch(it) }
        return PostDetail(postsRepository.get(id)!!, publicationsRepository.listByPost(id))
    }

    companion object {
        private val EDITABLE = setOf(PublicationState.SCHEDULED, PublicationState.CANCELLED, PublicationState.FAILED)
    }

}
