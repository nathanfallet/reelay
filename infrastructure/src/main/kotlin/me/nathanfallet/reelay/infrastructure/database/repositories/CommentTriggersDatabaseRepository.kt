package me.nathanfallet.reelay.infrastructure.database.repositories

import me.nathanfallet.reelay.domain.models.comments.CommentTrigger
import me.nathanfallet.reelay.domain.models.comments.CommentTriggerPayload
import me.nathanfallet.reelay.domain.models.comments.DeliveryStatus
import me.nathanfallet.reelay.domain.models.comments.DeliverySummary
import me.nathanfallet.reelay.domain.models.comments.TriggerDelivery
import me.nathanfallet.reelay.domain.repositories.CommentTriggersRepository
import me.nathanfallet.reelay.infrastructure.database.TransactionManager
import me.nathanfallet.reelay.infrastructure.database.tables.CommentTriggers
import me.nathanfallet.reelay.infrastructure.database.tables.TriggerDeliveries
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.*
import kotlin.time.Clock
import kotlin.time.Instant

class CommentTriggersDatabaseRepository(
    private val transactionManager: TransactionManager,
) : CommentTriggersRepository {

    override suspend fun get(id: Long): CommentTrigger? =
        transactionManager.suspendTransaction {
            CommentTriggers.selectAll().where { CommentTriggers.id eq id }.map { CommentTriggers.toCommentTrigger(it) }.firstOrNull()
        }

    override suspend fun listByPost(postId: Long): List<CommentTrigger> =
        transactionManager.suspendTransaction {
            CommentTriggers.selectAll()
                .where { CommentTriggers.postId eq postId }
                .orderBy(CommentTriggers.id to SortOrder.ASC)
                .map { CommentTriggers.toCommentTrigger(it) }
        }

    override suspend fun create(payload: CommentTriggerPayload): CommentTrigger =
        transactionManager.suspendTransaction {
            val now = Clock.System.now()
            val id = CommentTriggers.insertAndGetId {
                it[postId] = payload.postId
                it[keyword] = payload.keyword
                it[dmMessage] = payload.dmMessage
                it[publicReply] = payload.publicReply
                it[active] = true
                it[createdAt] = now
            }.value
            CommentTrigger(id, payload.postId, payload.keyword, payload.dmMessage, payload.publicReply, true, now)
        }

    override suspend fun setActive(id: Long, active: Boolean): CommentTrigger? =
        transactionManager.suspendTransaction {
            CommentTriggers.update({ CommentTriggers.id eq id }) { it[CommentTriggers.active] = active }
            CommentTriggers.selectAll().where { CommentTriggers.id eq id }.map { CommentTriggers.toCommentTrigger(it) }.firstOrNull()
        }

    override suspend fun delete(id: Long): Boolean =
        transactionManager.suspendTransaction {
            CommentTriggers.deleteWhere { CommentTriggers.id eq id } == 1
        }

    override suspend fun reserveDelivery(
        triggerId: Long,
        postId: Long,
        publicationId: Long,
        commentId: Long,
        recipientKey: String,
        recipientUsername: String?,
        hasPublicReply: Boolean,
        createdAt: Instant,
    ): TriggerDelivery? =
        transactionManager.suspendTransaction {
            // The unique (post_id, recipient_key) index makes this the single point that decides: a
            // second insert for the same person and post inserts nothing.
            val inserted = TriggerDeliveries.insertIgnore {
                it[TriggerDeliveries.triggerId] = triggerId
                it[TriggerDeliveries.postId] = postId
                it[TriggerDeliveries.publicationId] = publicationId
                it[TriggerDeliveries.commentId] = commentId
                it[TriggerDeliveries.recipientKey] = recipientKey
                it[TriggerDeliveries.recipientUsername] = recipientUsername
                it[dmStatus] = DeliveryStatus.PENDING
                it[publicReplyStatus] = if (hasPublicReply) DeliveryStatus.PENDING else null
                it[TriggerDeliveries.createdAt] = createdAt
                it[updatedAt] = createdAt
            }
            if (inserted.insertedCount == 0) return@suspendTransaction null
            TriggerDeliveries.selectAll()
                .where { (TriggerDeliveries.postId eq postId) and (TriggerDeliveries.recipientKey eq recipientKey) }
                .map { TriggerDeliveries.toTriggerDelivery(it) }
                .single()
        }

    override suspend fun updateDelivery(
        id: Long,
        dmStatus: DeliveryStatus,
        dmError: String?,
        publicReplyStatus: DeliveryStatus?,
        publicReplyError: String?,
        updatedAt: Instant,
        dmMessageId: String?,
        dmRecipientId: String?,
    ) {
        transactionManager.suspendTransaction {
            TriggerDeliveries.update({ TriggerDeliveries.id eq id }) {
                it[TriggerDeliveries.dmStatus] = dmStatus
                it[TriggerDeliveries.dmError] = dmError
                it[TriggerDeliveries.publicReplyStatus] = publicReplyStatus
                it[TriggerDeliveries.publicReplyError] = publicReplyError
                it[TriggerDeliveries.updatedAt] = updatedAt
                it[TriggerDeliveries.dmMessageId] = dmMessageId
                it[TriggerDeliveries.dmRecipientId] = dmRecipientId
            }
        }
    }

    override suspend fun markDeliveriesSeen(recipientId: String, messageId: String?, upTo: Instant, seenAt: Instant): Int =
        transactionManager.suspendTransaction {
            val toPerson = ((TriggerDeliveries.dmRecipientId eq recipientId) or (TriggerDeliveries.recipientKey eq recipientId)) and
                (TriggerDeliveries.createdAt lessEq upTo)
            val which = if (messageId == null) toPerson else (TriggerDeliveries.dmMessageId eq messageId) or toPerson
            TriggerDeliveries.update({
                (TriggerDeliveries.dmStatus eq DeliveryStatus.SENT) and TriggerDeliveries.dmSeenAt.isNull() and which
            }) { it[dmSeenAt] = seenAt }
        }

    override suspend fun countSentByPublications(publicationIds: Collection<Long>): Map<Long, Int> =
        if (publicationIds.isEmpty()) emptyMap() else transactionManager.suspendTransaction {
            val count = TriggerDeliveries.id.count()
            TriggerDeliveries.select(TriggerDeliveries.publicationId, count)
                .where { (TriggerDeliveries.publicationId inList publicationIds) and (TriggerDeliveries.dmStatus eq DeliveryStatus.SENT) }
                .groupBy(TriggerDeliveries.publicationId)
                .associate { it[TriggerDeliveries.publicationId].value to it[count].toInt() }
        }

    override suspend fun summarizeDeliveries(postId: Long?): DeliverySummary =
        transactionManager.suspendTransaction {
            val scope = if (postId == null) Op.TRUE else TriggerDeliveries.postId eq postId
            val count = TriggerDeliveries.id.count()
            val byStatus = TriggerDeliveries.select(TriggerDeliveries.dmStatus, count)
                .where { scope }
                .groupBy(TriggerDeliveries.dmStatus)
                .associate { it[TriggerDeliveries.dmStatus] to it[count].toInt() }
            val seen = TriggerDeliveries.selectAll()
                .where { scope and (TriggerDeliveries.dmStatus eq DeliveryStatus.SENT) and TriggerDeliveries.dmSeenAt.isNotNull() }
                .count().toInt()
            DeliverySummary(
                sent = byStatus[DeliveryStatus.SENT] ?: 0,
                failed = byStatus[DeliveryStatus.FAILED] ?: 0,
                pending = byStatus[DeliveryStatus.PENDING] ?: 0,
                seen = seen,
            )
        }

    override suspend fun listDeliveries(postId: Long?, limit: Int, offset: Int): List<TriggerDelivery> =
        transactionManager.suspendTransaction {
            TriggerDeliveries.selectAll()
                .where { if (postId == null) Op.TRUE else TriggerDeliveries.postId eq postId }
                .orderBy(TriggerDeliveries.createdAt to SortOrder.DESC)
                .limit(limit).offset(offset.toLong())
                .map { TriggerDeliveries.toTriggerDelivery(it) }
        }

}
