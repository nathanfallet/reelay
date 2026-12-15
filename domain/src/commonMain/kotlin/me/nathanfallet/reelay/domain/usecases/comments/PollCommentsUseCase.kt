package me.nathanfallet.reelay.domain.usecases.comments

/**
 * Reads the comments of a live publication, stores the new ones and runs the post's comment
 * triggers on them, then schedules the next read. A failed read is recorded on the publication
 * ([me.nathanfallet.reelay.domain.models.publications.Publication.commentsError]) and retried later.
 */
interface PollCommentsUseCase {

    suspend operator fun invoke(publicationId: Long): CommentsPollResult

}

/** What a read found: the comments seen for the first time, or why it failed. Null when nothing was read. */
data class CommentsPollResult(
    val newComments: Int,
    val error: String? = null,
)
