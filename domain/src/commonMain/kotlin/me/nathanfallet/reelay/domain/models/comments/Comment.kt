package me.nathanfallet.reelay.domain.models.comments

import kotlinx.serialization.Serializable
import me.nathanfallet.reelay.domain.models.platforms.Platform
import kotlin.time.Instant

/**
 * A comment fetched from a publication. Every comment of every polled publication is kept, whether or
 * not a trigger matches it, so the humans (and agents) can answer them. [replyState] is reelay's view:
 * the platforms do not say whether a comment was "answered".
 */
@Serializable
data class Comment(
    val id: Long,
    val publicationId: Long,
    val accountId: Long,
    val remoteId: String,
    val parentRemoteId: String?,
    val authorRemoteId: String?,
    val authorUsername: String?,
    val text: String,
    val postedAt: Instant,
    val likeCount: Long?,
    val replyState: CommentReplyState,
    val fetchedAt: Instant,
    val updatedAt: Instant,
)

/** Whether a comment still needs an answer. */
@Serializable
enum class CommentReplyState {
    /** Nobody answered yet. */
    UNANSWERED,

    /** Answered from reelay (publicly or by DM), or by the account itself in the thread. */
    REPLIED,

    /** Marked as needing no answer. */
    IGNORED,

    /** Written by the account itself: never needs an answer. */
    OWN,
}

/** A comment as an adapter reads it from the platform. */
@Serializable
data class RemoteComment(
    val remoteId: String,
    val parentRemoteId: String?,
    val authorRemoteId: String?,
    val authorUsername: String?,
    val text: String,
    val postedAt: Instant,
    val likeCount: Long?,
)

/** Something reelay sent in answer to a comment: a public reply, or a private reply (DM). */
@Serializable
data class CommentReply(
    val id: Long,
    val commentId: Long,
    val publicationId: Long,
    val kind: ReplyKind,
    val text: String,
    /** Set when a comment trigger sent it, null for a reply written by a human or an agent. */
    val triggerId: Long?,
    val status: DeliveryStatus,
    val remoteId: String?,
    val error: String?,
    val createdAt: Instant,
)

@Serializable
enum class ReplyKind { PUBLIC, PRIVATE_DM }

@Serializable
enum class DeliveryStatus { PENDING, SENT, FAILED }

/** A comment with what reelay sent in answer to it, the unit the inbox shows. */
@Serializable
data class CommentDetail(
    val comment: Comment,
    val replies: List<CommentReply>,
)

/**
 * A comment a platform pushed to reelay (a webhook) on its media [mediaRemoteId], for the account
 * [accountRemoteId]. Handled like a polled one, but within seconds instead of at the next read.
 */
@Serializable
data class CommentNotification(
    val platform: Platform,
    val accountRemoteId: String?,
    val mediaRemoteId: String,
    val comment: RemoteComment,
)

/** A DM the platform accepted: its id, and the person it went to when the platform says so. */
data class SentMessage(val messageId: String, val recipientId: String? = null)

/**
 * A read receipt: [recipientId] (the person reelay wrote to) opened the conversation with the
 * account [accountRemoteId] at [seenAt]. [messageId] is the last message read, when the platform
 * names it; every message sent to that person up to [upTo] counts as read.
 */
@Serializable
data class DmSeen(
    val platform: Platform,
    val accountRemoteId: String?,
    val recipientId: String,
    val messageId: String?,
    val upTo: Instant,
    val seenAt: Instant,
)
