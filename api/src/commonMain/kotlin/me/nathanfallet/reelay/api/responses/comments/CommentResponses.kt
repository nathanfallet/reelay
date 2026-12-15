package me.nathanfallet.reelay.api.responses.comments

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/** Something sent in answer to a comment. [kind] PUBLIC or PRIVATE_DM; [status] PENDING, SENT or FAILED. */
@Serializable
data class CommentReplyResponse(
    val id: Long,
    val commentId: Long,
    val kind: String,
    val text: String,
    val triggerId: Long?,
    val status: String,
    val error: String?,
    val createdAt: Instant,
)

/**
 * A comment on a publication, with what was sent in answer. [replyState] is UNANSWERED, REPLIED,
 * IGNORED or OWN (written by the account itself).
 */
@Serializable
data class CommentResponse(
    val id: Long,
    val publicationId: Long,
    val accountId: Long,
    val remoteId: String,
    val parentRemoteId: String?,
    val authorUsername: String?,
    val text: String,
    val postedAt: Instant,
    val likeCount: Long?,
    val replyState: String,
    val replies: List<CommentReplyResponse>,
)

@Serializable
data class CommentsResponse(val comments: List<CommentResponse>)

/** What a read of a publication's comments found: the comments seen for the first time, or why it failed. */
@Serializable
data class CommentsPollResponse(
    val publicationId: Long,
    val newComments: Int,
    val error: String? = null,
)
