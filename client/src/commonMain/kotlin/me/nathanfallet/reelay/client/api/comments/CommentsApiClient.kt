package me.nathanfallet.reelay.client.api.comments

import me.nathanfallet.reelay.api.responses.comments.CommentReplyResponse
import me.nathanfallet.reelay.api.responses.comments.CommentResponse
import me.nathanfallet.reelay.api.responses.comments.CommentsPollResponse
import me.nathanfallet.reelay.api.responses.comments.CommentsResponse

/** The comments inbox. */
interface CommentsApiClient {
    suspend fun getAll(states: List<String>? = null, publicationId: Long? = null, accountId: Long? = null, limit: Int = 50, offset: Int = 0): CommentsResponse
    suspend fun reply(id: Long, text: String, private: Boolean = false): CommentReplyResponse
    suspend fun ignore(id: Long, ignored: Boolean = true): CommentResponse
    suspend fun poll(publicationId: Long): CommentsPollResponse
}
