package me.nathanfallet.reelay.domain.usecases.posts

import me.nathanfallet.reelay.domain.models.posts.PostDetail
import me.nathanfallet.reelay.domain.repositories.PostsRepository
import me.nathanfallet.reelay.domain.repositories.PublicationsRepository

class ListPostsUseCaseImpl(
    private val postsRepository: PostsRepository,
    private val publicationsRepository: PublicationsRepository,
) : ListPostsUseCase {

    override suspend fun invoke(limit: Long, offset: Long): List<PostDetail> {
        val posts = postsRepository.list(limit, offset)
        val publications = publicationsRepository.listByPosts(posts.map { it.id }).groupBy { it.postId }
        return posts.map { PostDetail(it, publications[it.id].orEmpty()) }
    }

}
