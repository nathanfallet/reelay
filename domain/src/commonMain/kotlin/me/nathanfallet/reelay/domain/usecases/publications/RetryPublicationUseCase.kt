package me.nathanfallet.reelay.domain.usecases.publications

import me.nathanfallet.reelay.domain.models.publications.Publication

/**
 * Publishes a failed publication again, now, from scratch. The cadence still applies. Returns null for
 * an unknown publication.
 */
interface RetryPublicationUseCase {

    suspend operator fun invoke(publicationId: Long): Publication?

}
