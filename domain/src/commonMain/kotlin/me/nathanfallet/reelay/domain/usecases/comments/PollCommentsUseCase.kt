package me.nathanfallet.reelay.domain.usecases.comments

/**
 * The comment polling job: fetches a live publication's comments, stores the new ones (the account's
 * own comments are marked as such, and the comments they answer as replied), fires the post's comment
 * triggers on the new comments, and plans the next poll: every interval while the publication is
 * young, less often after two days, never past the configured age.
 */
interface PollCommentsUseCase {

    suspend operator fun invoke(publicationId: Long)

}
