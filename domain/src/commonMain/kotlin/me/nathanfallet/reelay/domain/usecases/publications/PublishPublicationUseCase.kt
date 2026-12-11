package me.nathanfallet.reelay.domain.usecases.publications

/**
 * The publish job: publishes (or resumes) one publication on its platform, and records what happened.
 * Safe to run twice: it only acts on a queued or publishing publication.
 *
 * Platform errors never escape: a rate limit is rescheduled when the platform says, a temporary error
 * is retried with a growing delay (5 attempts), and anything else fails the publication with its
 * reason and raises an alert.
 */
interface PublishPublicationUseCase {

    suspend operator fun invoke(publicationId: Long)

}
