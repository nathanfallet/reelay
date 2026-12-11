package me.nathanfallet.reelay.domain.usecases.comments

import me.nathanfallet.reelay.domain.models.comments.CommentReply
import me.nathanfallet.reelay.domain.models.comments.ReplyKind
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.repositories.CommentRepliesRepository
import me.nathanfallet.reelay.domain.repositories.CommentsRepository
import me.nathanfallet.reelay.domain.services.CommentResponder
import me.nathanfallet.reelay.domain.services.platforms.PlatformSessions
import kotlin.time.Clock

class ReplyToCommentUseCaseImpl(
    private val commentsRepository: CommentsRepository,
    private val commentRepliesRepository: CommentRepliesRepository,
    private val platformSessions: PlatformSessions,
    private val commentResponder: CommentResponder,
    private val clock: Clock = Clock.System,
) : ReplyToCommentUseCase {

    override suspend fun invoke(commentId: Long, text: String, privately: Boolean): CommentReply? {
        val comment = commentsRepository.get(commentId) ?: return null
        if (text.isBlank()) throw ReplyNotAllowedException("The reply is empty.")
        if (privately) {
            if (commentRepliesRepository.hasPrivateReply(commentId)) {
                throw ReplyNotAllowedException("This comment already got its private reply: platforms allow only one.")
            }
            if (comment.postedAt < clock.now() - PollCommentsUseCaseImpl.PRIVATE_REPLY_WINDOW) {
                throw ReplyNotAllowedException("A private reply is only possible within 7 days of the comment.")
            }
        }
        val capability = if (privately) Capability.PRIVATE_REPLY else Capability.REPLY_TO_COMMENT
        val session = platformSessions.open(comment.accountId, capability)
        val kind = if (privately) ReplyKind.PRIVATE_DM else ReplyKind.PUBLIC
        return commentResponder.send(session, comment, kind, text.trim(), triggerId = null)
    }

}
