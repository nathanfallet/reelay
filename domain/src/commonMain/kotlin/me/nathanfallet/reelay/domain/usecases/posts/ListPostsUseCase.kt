package me.nathanfallet.reelay.domain.usecases.posts

import me.nathanfallet.reelay.domain.models.posts.PostDetail

/** Posts with their publications, newest first. */
interface ListPostsUseCase {

    suspend operator fun invoke(limit: Long, offset: Long): List<PostDetail>

}
