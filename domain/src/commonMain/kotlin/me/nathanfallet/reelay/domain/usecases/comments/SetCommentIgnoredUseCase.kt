package me.nathanfallet.reelay.domain.usecases.comments

import me.nathanfallet.reelay.domain.models.comments.Comment

/** Marks a comment as needing no answer, or as unanswered again. Null for an unknown comment. */
interface SetCommentIgnoredUseCase {

    suspend operator fun invoke(commentId: Long, ignored: Boolean = true): Comment?

}
