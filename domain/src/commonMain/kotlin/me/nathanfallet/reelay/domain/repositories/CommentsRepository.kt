package me.nathanfallet.reelay.domain.repositories

import me.nathanfallet.reelay.domain.models.comments.Comment
import me.nathanfallet.reelay.domain.models.comments.CommentReplyState
import me.nathanfallet.reelay.domain.models.comments.RemoteComment
import kotlin.time.Instant

/** The comments fetched from the publications. */
interface CommentsRepository {

    suspend fun get(id: Long): Comment?

    /**
     * Inserts the comments not seen before (by publication + remote id) with [initialState] decided per
     * comment, and returns only the new ones. Known comments are left untouched (their reply state is ours).
     */
    suspend fun insertNew(
        publicationId: Long,
        accountId: Long,
        comments: List<RemoteComment>,
        fetchedAt: Instant,
        initialState: (RemoteComment) -> CommentReplyState,
    ): List<Comment>

    /** Comments, newest first, filtered by publication, account and/or reply state. */
    suspend fun list(
        publicationId: Long? = null,
        accountId: Long? = null,
        states: Set<CommentReplyState>? = null,
        limit: Int = 50,
        offset: Int = 0,
    ): List<Comment>

    suspend fun count(states: Set<CommentReplyState>): Long

    suspend fun updateReplyState(id: Long, state: CommentReplyState, updatedAt: Instant): Comment?

    /** Marks the parents of the account's own replies as answered. */
    suspend fun markRepliedByRemoteIds(publicationId: Long, parentRemoteIds: Collection<String>, updatedAt: Instant)

}
