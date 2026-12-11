package me.nathanfallet.reelay.domain.usecases.publications

import me.nathanfallet.reelay.domain.models.publications.Publication

/**
 * Registers a post published by hand in the platform's app (or a draft finished from the creator's
 * inbox), from its URL or id, so reelay measures it and polls its comments like the others. A draft
 * waiting for the creator on that account becomes this publication; otherwise a manual publication is
 * added to the post. Null when the post or the account is unknown.
 */
interface RegisterManualPublicationUseCase {

    suspend operator fun invoke(postId: Long, accountId: Long, reference: String): Publication?

}
