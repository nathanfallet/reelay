package me.nathanfallet.reelay.domain.usecases.comments

import me.nathanfallet.reelay.domain.models.comments.CommentDetail
import me.nathanfallet.reelay.domain.models.comments.CommentReplyState
import me.nathanfallet.reelay.domain.repositories.CommentRepliesRepository
import me.nathanfallet.reelay.domain.repositories.CommentsRepository

class ListCommentsUseCaseImpl(
    private val commentsRepository: CommentsRepository,
    private val commentRepliesRepository: CommentRepliesRepository,
) : ListCommentsUseCase {

    override suspend fun invoke(
        publicationId: Long?,
        accountId: Long?,
        states: Set<CommentReplyState>?,
        limit: Int,
        offset: Int,
    ): List<CommentDetail> {
        val comments = commentsRepository.list(publicationId, accountId, states, limit, offset)
        val replies = commentRepliesRepository.listByComments(comments.map { it.id })
        return comments.map { CommentDetail(it, replies[it.id].orEmpty()) }
    }

}
