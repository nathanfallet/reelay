package me.nathanfallet.reelay.domain.usecases.posts

import me.nathanfallet.reelay.domain.models.posts.PostDetail
import me.nathanfallet.reelay.domain.models.posts.PostPayload
import me.nathanfallet.reelay.domain.models.posts.preview
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.repositories.PostsRepository
import me.nathanfallet.reelay.domain.repositories.PublicationsRepository
import me.nathanfallet.reelay.domain.services.PublicationDispatcher
import kotlin.time.Clock

class CreatePostUseCaseImpl(
    private val postsRepository: PostsRepository,
    private val publicationsRepository: PublicationsRepository,
    private val postPlanner: PostPlanner,
    private val publicationDispatcher: PublicationDispatcher,
    private val clock: Clock = Clock.System,
) : CreatePostUseCase {

    override suspend fun invoke(payload: PostPayload, accountIds: List<Long>): PostDetail {
        val now = clock.now()
        val media = postPlanner.media(payload)
        if (accountIds.isEmpty()) return PostDetail(postsRepository.create(payload), emptyList())

        val at = maxOf(payload.scheduledAt ?: now, now)
        val targets = postPlanner.targets(accountIds, payload.preview(now), media)
        postPlanner.checkCadence(targets, at)

        val post = postsRepository.create(payload.copy(scheduledAt = at))
        val publications = targets.map { target ->
            publicationsRepository.create(
                postId = post.id,
                accountId = target.account.id,
                platform = target.account.platform,
                method = target.adapter.publicationMethod,
                state = PublicationState.SCHEDULED,
                scheduledAt = at,
            )
        }
        if (at <= now) publications.forEach { publicationDispatcher.dispatch(it) }
        return PostDetail(post, publicationsRepository.listByPost(post.id))
    }

}
