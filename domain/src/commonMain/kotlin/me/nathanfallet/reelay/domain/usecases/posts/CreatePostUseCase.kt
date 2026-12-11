package me.nathanfallet.reelay.domain.usecases.posts

import me.nathanfallet.reelay.domain.models.posts.PostDetail
import me.nathanfallet.reelay.domain.models.posts.PostPayload

/**
 * Creates a post and aims it at [accountIds]: at [PostPayload.scheduledAt], or right away when it is
 * null. Without accounts the post is a draft. Refused as a whole (nothing stored) when the media, an
 * account or the cadence of an account does not allow it.
 */
interface CreatePostUseCase {

    suspend operator fun invoke(payload: PostPayload, accountIds: List<Long>): PostDetail

}
