package me.nathanfallet.reelay.domain.usecases.comments

import me.nathanfallet.reelay.domain.models.comments.Comment
import me.nathanfallet.reelay.domain.models.comments.CommentReplyState
import me.nathanfallet.reelay.domain.repositories.CommentsRepository
import kotlin.time.Clock

class SetCommentIgnoredUseCaseImpl(
    private val commentsRepository: CommentsRepository,
    private val clock: Clock = Clock.System,
) : SetCommentIgnoredUseCase {

    override suspend fun invoke(commentId: Long, ignored: Boolean): Comment? {
        val comment = commentsRepository.get(commentId) ?: return null
        // The account's own comments and answered ones keep their state.
        if (comment.replyState == CommentReplyState.OWN || comment.replyState == CommentReplyState.REPLIED) return comment
        val state = if (ignored) CommentReplyState.IGNORED else CommentReplyState.UNANSWERED
        return commentsRepository.updateReplyState(commentId, state, clock.now())
    }

}
