package me.nathanfallet.reelay.infrastructure.database.repositories

import me.nathanfallet.reelay.domain.models.comments.Comment
import me.nathanfallet.reelay.domain.models.comments.CommentReplyState
import me.nathanfallet.reelay.domain.models.comments.RemoteComment
import me.nathanfallet.reelay.domain.repositories.CommentsRepository
import me.nathanfallet.reelay.infrastructure.database.TransactionManager
import me.nathanfallet.reelay.infrastructure.database.tables.Comments
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Instant

class CommentsDatabaseRepository(
    private val transactionManager: TransactionManager,
) : CommentsRepository {

    override suspend fun get(id: Long): Comment? =
        transactionManager.suspendTransaction {
            Comments.selectAll().where { Comments.id eq id }.map { Comments.toComment(it) }.firstOrNull()
        }

    override suspend fun insertNew(
        publicationId: Long,
        accountId: Long,
        comments: List<RemoteComment>,
        fetchedAt: Instant,
        initialState: (RemoteComment) -> CommentReplyState,
    ): List<Comment> {
        if (comments.isEmpty()) return emptyList()
        return transactionManager.suspendTransaction {
            val known = Comments.select(Comments.remoteId)
                .where { (Comments.publicationId eq publicationId) and (Comments.remoteId inList comments.map { it.remoteId }) }
                .map { it[Comments.remoteId] }
                .toSet()
            comments.filter { it.remoteId !in known }.distinctBy { it.remoteId }.map { remote ->
                val state = initialState(remote)
                val id = Comments.insertAndGetId {
                    it[Comments.publicationId] = publicationId
                    it[Comments.accountId] = accountId
                    it[remoteId] = remote.remoteId
                    it[parentRemoteId] = remote.parentRemoteId
                    it[authorRemoteId] = remote.authorRemoteId
                    it[authorUsername] = remote.authorUsername
                    it[text] = remote.text
                    it[postedAt] = remote.postedAt
                    it[likeCount] = remote.likeCount
                    it[replyState] = state
                    it[Comments.fetchedAt] = fetchedAt
                    it[updatedAt] = fetchedAt
                }.value
                Comment(
                    id, publicationId, accountId, remote.remoteId, remote.parentRemoteId, remote.authorRemoteId,
                    remote.authorUsername, remote.text, remote.postedAt, remote.likeCount, state, fetchedAt, fetchedAt,
                )
            }
        }
    }

    override suspend fun list(
        publicationId: Long?,
        accountId: Long?,
        states: Set<CommentReplyState>?,
        limit: Int,
        offset: Int,
    ): List<Comment> =
        transactionManager.suspendTransaction {
            Comments.selectAll()
                .where {
                    var condition: Op<Boolean> = Op.TRUE
                    if (publicationId != null) condition = condition and (Comments.publicationId eq publicationId)
                    if (accountId != null) condition = condition and (Comments.accountId eq accountId)
                    if (states != null) condition = condition and (Comments.replyState inList states)
                    condition
                }
                .orderBy(Comments.postedAt to SortOrder.DESC)
                .limit(limit).offset(offset.toLong())
                .map { Comments.toComment(it) }
        }

    override suspend fun count(states: Set<CommentReplyState>): Long =
        transactionManager.suspendTransaction {
            Comments.selectAll().where { Comments.replyState inList states }.count()
        }

    override suspend fun updateReplyState(id: Long, state: CommentReplyState, updatedAt: Instant): Comment? =
        transactionManager.suspendTransaction {
            Comments.update({ Comments.id eq id }) {
                it[replyState] = state
                it[Comments.updatedAt] = updatedAt
            }
            Comments.selectAll().where { Comments.id eq id }.map { Comments.toComment(it) }.firstOrNull()
        }

    override suspend fun markRepliedByRemoteIds(publicationId: Long, parentRemoteIds: Collection<String>, updatedAt: Instant) {
        if (parentRemoteIds.isEmpty()) return
        transactionManager.suspendTransaction {
            Comments.update({
                (Comments.publicationId eq publicationId) and (Comments.remoteId inList parentRemoteIds) and
                        (Comments.replyState eq CommentReplyState.UNANSWERED)
            }) {
                it[replyState] = CommentReplyState.REPLIED
                it[Comments.updatedAt] = updatedAt
            }
        }
    }

}
