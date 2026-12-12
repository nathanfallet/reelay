package me.nathanfallet.reelay.presentation.mappers.comments

import me.nathanfallet.reelay.api.responses.comments.CommentReplyResponse
import me.nathanfallet.reelay.api.responses.comments.CommentResponse
import me.nathanfallet.reelay.domain.models.comments.Comment
import me.nathanfallet.reelay.domain.models.comments.CommentDetail
import me.nathanfallet.reelay.domain.models.comments.CommentReply

fun CommentReply.toCommentReplyResponse() =
    CommentReplyResponse(id, commentId, kind.name, text, triggerId, status.name, error, createdAt)

fun Comment.toCommentResponse(replies: List<CommentReply> = emptyList()) = CommentResponse(
    id = id,
    publicationId = publicationId,
    accountId = accountId,
    remoteId = remoteId,
    parentRemoteId = parentRemoteId,
    authorUsername = authorUsername,
    text = text,
    postedAt = postedAt,
    likeCount = likeCount,
    replyState = replyState.name,
    replies = replies.map { it.toCommentReplyResponse() },
)

fun CommentDetail.toCommentResponse() = comment.toCommentResponse(replies)
