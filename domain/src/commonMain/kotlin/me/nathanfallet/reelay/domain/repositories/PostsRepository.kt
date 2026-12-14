package me.nathanfallet.reelay.domain.repositories

import me.nathanfallet.reelay.domain.models.posts.Post
import me.nathanfallet.reelay.domain.models.posts.PostPayload
import kotlin.time.Instant

/** Reads and writes the posts. */
interface PostsRepository {

    /** Newest first. */
    suspend fun list(limit: Long, offset: Long): List<Post>

    suspend fun get(id: Long): Post?

    suspend fun getAll(ids: Collection<Long>): List<Post>

    /** Creates a post; [createdAt] (default: now) dates an imported post at its publication. */
    suspend fun create(payload: PostPayload, createdAt: Instant? = null): Post

    suspend fun update(id: Long, payload: PostPayload): Post?

    /** Deletes the post and its publications. */
    suspend fun delete(id: Long): Boolean

    /** Whether a media asset is still used by a post (as media or cover). */
    suspend fun isMediaUsed(mediaId: Long): Boolean

}
