package me.nathanfallet.reelay.api.resources.posts

import io.ktor.resources.*
import kotlinx.serialization.Serializable

/** The posts and what happens to them on each account. */
@Serializable
@Resource("/api/posts")
class PostsApi(val limit: Long = 50, val offset: Long = 0) {

    @Serializable
    @Resource("{id}")
    class Id(val parent: PostsApi = PostsApi(), val id: Long) {

        /** Cancels the publications that have not started. */
        @Serializable
        @Resource("cancel")
        class Cancel(val parent: Id)

        /** The post's comment-to-DM triggers. */
        @Serializable
        @Resource("triggers")
        class Triggers(val parent: Id)

        /** Registers a publication made by hand (or a finished inbox draft) from its URL. */
        @Serializable
        @Resource("manual-publications")
        class ManualPublications(val parent: Id)
    }
}

/** A trigger by id. */
@Serializable
@Resource("/api/triggers/{id}")
class TriggerApi(val id: Long)

/** The DM journal of the comment triggers. */
@Serializable
@Resource("/api/dm-log")
class DmLogApi(val postId: Long? = null, val limit: Int = 50, val offset: Int = 0)
