package me.nathanfallet.reelay.domain.usecases.comments

import me.nathanfallet.reelay.domain.models.comments.CommentTrigger
import me.nathanfallet.reelay.domain.models.comments.CommentTriggerPayload
import me.nathanfallet.reelay.domain.models.comments.DeliverySummary
import me.nathanfallet.reelay.domain.models.comments.TriggerDelivery

/**
 * Adds a comment trigger to a post: a comment containing the keyword gets the DM (a private reply,
 * once per person per post) and, optionally, a public reply such as "Sent you a DM!". Null for an
 * unknown post.
 */
interface CreateCommentTriggerUseCase {
    suspend operator fun invoke(payload: CommentTriggerPayload): CommentTrigger?
}

/** A trigger that could not work as asked: the message says why. */
class InvalidTriggerException(message: String) : IllegalArgumentException(message)

/** A post's triggers. */
interface ListCommentTriggersUseCase {
    suspend operator fun invoke(postId: Long): List<CommentTrigger>
}

/** Pauses or resumes a trigger. Null for an unknown trigger. */
interface SetCommentTriggerActiveUseCase {
    suspend operator fun invoke(id: Long, active: Boolean): CommentTrigger?
}

/** Deletes a trigger (its delivery journal stays). False when unknown. */
interface DeleteCommentTriggerUseCase {
    suspend operator fun invoke(id: Long): Boolean
}

/** The DM journal: who got which post's message, and whether it went through. Newest first. */
interface ListTriggerDeliveriesUseCase {
    suspend operator fun invoke(postId: Long? = null, limit: Int = 50, offset: Int = 0): List<TriggerDelivery>

    /** The DMs of [postId] (every post when null): sent, failed, pending, and seen. */
    suspend fun summary(postId: Long? = null): DeliverySummary
}
