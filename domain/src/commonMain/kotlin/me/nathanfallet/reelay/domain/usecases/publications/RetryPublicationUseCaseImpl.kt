package me.nathanfallet.reelay.domain.usecases.publications

import me.nathanfallet.reelay.domain.models.posts.PostLockedException
import me.nathanfallet.reelay.domain.models.publications.CadenceViolationException
import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.repositories.PublicationsRepository
import me.nathanfallet.reelay.domain.services.PublicationDispatcher
import kotlin.time.Clock

class RetryPublicationUseCaseImpl(
    private val publicationsRepository: PublicationsRepository,
    private val checkCadenceUseCase: CheckCadenceUseCase,
    private val publicationDispatcher: PublicationDispatcher,
    private val clock: Clock = Clock.System,
) : RetryPublicationUseCase {

    override suspend fun invoke(publicationId: Long): Publication? {
        val publication = publicationsRepository.get(publicationId) ?: return null
        if (publication.state != PublicationState.FAILED) {
            throw PostLockedException("Only a failed publication can be retried (this one is ${publication.state.name.lowercase()}).")
        }
        val now = clock.now()
        val verdict = checkCadenceUseCase(publication.accountId, now, setOf(publication.id))
        if (!verdict.allowed) throw CadenceViolationException(listOf(verdict))

        val reset = publicationsRepository.update(
            publication.copy(
                state = PublicationState.SCHEDULED,
                attempts = 0,
                error = null,
                progress = null,
                nextAttemptAt = null,
                updatedAt = now,
            )
        )
        publicationDispatcher.dispatch(reset)
        return publicationsRepository.get(publicationId)
    }

}
