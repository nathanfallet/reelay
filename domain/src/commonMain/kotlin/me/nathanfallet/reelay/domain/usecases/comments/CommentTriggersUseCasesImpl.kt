package me.nathanfallet.reelay.domain.usecases.comments

import me.nathanfallet.reelay.domain.models.comments.CommentTrigger
import me.nathanfallet.reelay.domain.models.comments.CommentTriggerPayload
import me.nathanfallet.reelay.domain.models.comments.DeliverySummary
import me.nathanfallet.reelay.domain.models.comments.TriggerDelivery
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.repositories.CommentTriggersRepository
import me.nathanfallet.reelay.domain.repositories.PostsRepository
import me.nathanfallet.reelay.domain.repositories.PublicationsRepository
import me.nathanfallet.reelay.domain.services.platforms.PlatformAdapters

class CreateCommentTriggerUseCaseImpl(
    private val postsRepository: PostsRepository,
    private val publicationsRepository: PublicationsRepository,
    private val commentTriggersRepository: CommentTriggersRepository,
    private val platformAdapters: PlatformAdapters,
) : CreateCommentTriggerUseCase {

    override suspend fun invoke(payload: CommentTriggerPayload): CommentTrigger? {
        postsRepository.get(payload.postId) ?: return null
        val keyword = payload.keyword.trim()
        val dm = payload.dmMessage.trim()
        val publicReply = payload.publicReply?.trim()?.takeIf { it.isNotEmpty() }
        if (keyword.isEmpty()) throw InvalidTriggerException("The keyword is empty.")
        if (keyword.length > 100) throw InvalidTriggerException("The keyword is too long (100 characters at most).")
        if (dm.isEmpty()) throw InvalidTriggerException("The DM is empty.")
        // Instagram's limit for a message: 1,000 bytes of UTF-8.
        if (dm.encodeToByteArray().size > 1000) throw InvalidTriggerException("The DM is too long (1,000 bytes at most).")
        if (publicReply != null && publicReply.length > 2200) throw InvalidTriggerException("The public reply is too long.")
        if (commentTriggersRepository.listByPost(payload.postId).any { it.keyword.equals(keyword, ignoreCase = true) }) {
            throw InvalidTriggerException("This post already has a trigger for \"$keyword\".")
        }
        val platforms = publicationsRepository.listByPost(payload.postId)
            .filter { it.state != PublicationState.CANCELLED }
            .map { it.platform }.toSet()
        if (platforms.isNotEmpty() && platforms.none { platformAdapters.supports(it, Capability.PRIVATE_REPLY) }) {
            throw InvalidTriggerException(
                "None of this post's platforms (${platforms.joinToString { it.label }}) can send a private reply."
            )
        }
        return commentTriggersRepository.create(CommentTriggerPayload(payload.postId, keyword, dm, publicReply))
    }

}

class ListCommentTriggersUseCaseImpl(
    private val commentTriggersRepository: CommentTriggersRepository,
) : ListCommentTriggersUseCase {
    override suspend fun invoke(postId: Long) = commentTriggersRepository.listByPost(postId)
}

class SetCommentTriggerActiveUseCaseImpl(
    private val commentTriggersRepository: CommentTriggersRepository,
) : SetCommentTriggerActiveUseCase {
    override suspend fun invoke(id: Long, active: Boolean) = commentTriggersRepository.setActive(id, active)
}

class DeleteCommentTriggerUseCaseImpl(
    private val commentTriggersRepository: CommentTriggersRepository,
) : DeleteCommentTriggerUseCase {
    override suspend fun invoke(id: Long) = commentTriggersRepository.delete(id)
}

class ListTriggerDeliveriesUseCaseImpl(
    private val commentTriggersRepository: CommentTriggersRepository,
) : ListTriggerDeliveriesUseCase {
    override suspend fun invoke(postId: Long?, limit: Int, offset: Int): List<TriggerDelivery> =
        commentTriggersRepository.listDeliveries(postId, limit, offset)

    override suspend fun summary(postId: Long?): DeliverySummary = commentTriggersRepository.summarizeDeliveries(postId)
}
