package me.nathanfallet.reelay.domain.usecases.posts

import me.nathanfallet.reelay.domain.models.posts.PostDetail

/** A post with its publications, null when unknown. */
interface GetPostUseCase {

    suspend operator fun invoke(id: Long): PostDetail?

}
