package me.nathanfallet.reelay.domain.usecases.posts

import me.nathanfallet.reelay.domain.models.posts.PostDetail

/**
 * Cancels a post's publications that have not started (all of them, or only those on [accountIds]).
 * What is already live stays live. Returns null for an unknown post.
 */
interface CancelPostUseCase {

    suspend operator fun invoke(id: Long, accountIds: List<Long>? = null): PostDetail?

}
