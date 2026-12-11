package me.nathanfallet.reelay.domain.usecases.publications

import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.posts.PostLockedException
import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.models.publications.PublicationMethod
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.repositories.AccountsRepository
import me.nathanfallet.reelay.domain.repositories.PostsRepository
import me.nathanfallet.reelay.domain.repositories.PublicationsRepository
import me.nathanfallet.reelay.domain.services.platforms.PlatformSessions
import kotlin.time.Clock

class RegisterManualPublicationUseCaseImpl(
    private val postsRepository: PostsRepository,
    private val accountsRepository: AccountsRepository,
    private val publicationsRepository: PublicationsRepository,
    private val platformSessions: PlatformSessions,
    private val clock: Clock = Clock.System,
) : RegisterManualPublicationUseCase {

    override suspend fun invoke(postId: Long, accountId: Long, reference: String): Publication? {
        postsRepository.get(postId) ?: return null
        accountsRepository.get(accountId) ?: return null
        val existing = publicationsRepository.listByPost(postId).filter { it.accountId == accountId }
        if (existing.any { it.state == PublicationState.PUBLISHED }) {
            throw PostLockedException("This post is already live on this account.")
        }

        val session = platformSessions.open(accountId, Capability.METRICS)
        val resolved = session.adapter.resolveManualPublication(session.account, session.tokens, reference)
        val now = clock.now()
        val draft = existing.firstOrNull { it.state == PublicationState.AWAITING_CREATOR }
        val base = draft ?: publicationsRepository.create(
            postId, accountId, session.account.platform, PublicationMethod.MANUAL, PublicationState.PUBLISHED,
            resolved.publishedAt ?: now,
        )
        val readsComments = Capability.READ_COMMENTS in session.adapter.capabilities
        return publicationsRepository.update(
            base.copy(
                state = PublicationState.PUBLISHED,
                remoteId = resolved.remoteId,
                remoteUrl = resolved.remoteUrl,
                publishedAt = resolved.publishedAt ?: now,
                error = null,
                nextAttemptAt = null,
                // A first reading right away; the schedule then resumes at the next checkpoint ahead.
                snapshotCount = 0,
                nextSnapshotAt = now,
                nextCommentsPollAt = if (readsComments) now else null,
                updatedAt = now,
            )
        )
    }

}
