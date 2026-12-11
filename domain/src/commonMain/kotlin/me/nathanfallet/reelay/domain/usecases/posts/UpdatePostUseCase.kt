package me.nathanfallet.reelay.domain.usecases.posts

import me.nathanfallet.reelay.domain.models.posts.PostDetail
import me.nathanfallet.reelay.domain.models.posts.PostPayload

/**
 * Replaces a post's content and time, and optionally its accounts ([accountIds] null keeps them).
 * Only while nothing of it has started: once a publication is queued or live, the post is locked.
 * Returns null for an unknown post.
 */
interface UpdatePostUseCase {

    suspend operator fun invoke(id: Long, payload: PostPayload, accountIds: List<Long>? = null): PostDetail?

}
