package me.nathanfallet.reelay.infrastructure.database.repositories

import me.nathanfallet.reelay.domain.models.comments.CommentReply
import me.nathanfallet.reelay.domain.models.comments.DeliveryStatus
import me.nathanfallet.reelay.domain.models.comments.ReplyKind
import me.nathanfallet.reelay.domain.repositories.CommentRepliesRepository
import me.nathanfallet.reelay.infrastructure.database.TransactionManager
import me.nathanfallet.reelay.infrastructure.database.tables.CommentReplies
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Instant

class CommentRepliesDatabaseRepository(
    private val transactionManager: TransactionManager,
) : CommentRepliesRepository {

    override suspend fun create(
        commentId: Long,
        publicationId: Long,
        kind: ReplyKind,
        text: String,
        triggerId: Long?,
        createdAt: Instant,
    ): CommentReply =
        transactionManager.suspendTransaction {
            val id = CommentReplies.insertAndGetId {
                it[CommentReplies.commentId] = commentId
                it[CommentReplies.publicationId] = publicationId
                it[CommentReplies.kind] = kind
                it[CommentReplies.text] = text
                it[CommentReplies.triggerId] = triggerId
                it[status] = DeliveryStatus.PENDING
                it[CommentReplies.createdAt] = createdAt
            }.value
            CommentReply(id, commentId, publicationId, kind, text, triggerId, DeliveryStatus.PENDING, null, null, createdAt)
        }

    override suspend fun complete(id: Long, status: DeliveryStatus, remoteId: String?, error: String?): CommentReply? =
        transactionManager.suspendTransaction {
            CommentReplies.update({ CommentReplies.id eq id }) {
                it[CommentReplies.status] = status
                it[CommentReplies.remoteId] = remoteId
                it[CommentReplies.error] = error
            }
            CommentReplies.selectAll().where { CommentReplies.id eq id }.map { CommentReplies.toCommentReply(it) }.firstOrNull()
        }

    override suspend fun listByComment(commentId: Long): List<CommentReply> =
        transactionManager.suspendTransaction {
            CommentReplies.selectAll()
                .where { CommentReplies.commentId eq commentId }
                .orderBy(CommentReplies.createdAt to SortOrder.ASC)
                .map { CommentReplies.toCommentReply(it) }
        }

    override suspend fun listByComments(commentIds: Collection<Long>): Map<Long, List<CommentReply>> {
        if (commentIds.isEmpty()) return emptyMap()
        return transactionManager.suspendTransaction {
            CommentReplies.selectAll()
                .where { CommentReplies.commentId inList commentIds }
                .orderBy(CommentReplies.createdAt to SortOrder.ASC)
                .map { CommentReplies.toCommentReply(it) }
                .groupBy { it.commentId }
        }
    }

    override suspend fun hasPrivateReply(commentId: Long): Boolean =
        transactionManager.suspendTransaction {
            !CommentReplies.selectAll()
                .where {
                    (CommentReplies.commentId eq commentId) and (CommentReplies.kind eq ReplyKind.PRIVATE_DM) and
                            (CommentReplies.status neq DeliveryStatus.FAILED)
                }
                .empty()
        }

    override suspend fun list(kind: ReplyKind?, limit: Int, offset: Int): List<CommentReply> =
        transactionManager.suspendTransaction {
            CommentReplies.selectAll()
                .where { if (kind == null) Op.TRUE else CommentReplies.kind eq kind }
                .orderBy(CommentReplies.createdAt to SortOrder.DESC)
                .limit(limit).offset(offset.toLong())
                .map { CommentReplies.toCommentReply(it) }
        }

}
