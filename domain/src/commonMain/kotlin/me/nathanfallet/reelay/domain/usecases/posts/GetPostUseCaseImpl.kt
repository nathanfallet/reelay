package me.nathanfallet.reelay.domain.usecases.posts

import me.nathanfallet.reelay.domain.models.posts.PostDetail
import me.nathanfallet.reelay.domain.repositories.PostsRepository
import me.nathanfallet.reelay.domain.repositories.PublicationsRepository

class GetPostUseCaseImpl(
    private val postsRepository: PostsRepository,
    private val publicationsRepository: PublicationsRepository,
) : GetPostUseCase {

    override suspend fun invoke(id: Long): PostDetail? {
        val post = postsRepository.get(id) ?: return null
        return PostDetail(post, publicationsRepository.listByPost(id))
    }

}
