package me.nathanfallet.reelay.api.resources.comments

import io.ktor.resources.*
import kotlinx.serialization.Serializable

/** The comments of every publication. [states] is a comma-separated list of reply states. */
@Serializable
@Resource("/api/comments")
class CommentsApi(
    val states: String? = null,
    val publicationId: Long? = null,
    val accountId: Long? = null,
    val limit: Int = 50,
    val offset: Int = 0,
) {

    @Serializable
    @Resource("{id}")
    class Id(val parent: CommentsApi = CommentsApi(), val id: Long) {

        /** Answers the comment, publicly or privately. */
        @Serializable
        @Resource("replies")
        class Replies(val parent: Id)

        /** Marks the comment as needing no answer (or not). */
        @Serializable
        @Resource("ignore")
        class Ignore(val parent: Id)
    }

    /** POST: reads the comments of the publication `publicationId` now, and runs its triggers. */
    @Serializable
    @Resource("poll")
    class Poll(val parent: CommentsApi = CommentsApi())
}
