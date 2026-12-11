package me.nathanfallet.reelay.domain.usecases.comments

import me.nathanfallet.reelay.domain.models.comments.CommentDetail
import me.nathanfallet.reelay.domain.models.comments.CommentReplyState

/** Comments with their answers, newest first: of a publication, of an account, and/or in some reply states. */
interface ListCommentsUseCase {

    suspend operator fun invoke(
        publicationId: Long? = null,
        accountId: Long? = null,
        states: Set<CommentReplyState>? = null,
        limit: Int = 50,
        offset: Int = 0,
    ): List<CommentDetail>

}
