package me.nathanfallet.reelay.infrastructure.database.repositories

import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.models.publications.PublicationMethod
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.repositories.PublicationsRepository
import me.nathanfallet.reelay.infrastructure.database.TransactionManager
import me.nathanfallet.reelay.infrastructure.database.tables.Publications
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Instant

class PublicationsDatabaseRepository(
    private val transactionManager: TransactionManager,
) : PublicationsRepository {

    override suspend fun get(id: Long): Publication? =
        transactionManager.suspendTransaction {
            Publications.selectAll().where { Publications.id eq id }.map { Publications.toPublication(it) }.firstOrNull()
        }

    override suspend fun listByPost(postId: Long): List<Publication> =
        transactionManager.suspendTransaction {
            Publications.selectAll()
                .where { Publications.postId eq postId }
                .orderBy(Publications.id to SortOrder.ASC)
                .map { Publications.toPublication(it) }
        }

    override suspend fun listByPosts(postIds: Collection<Long>): List<Publication> {
        if (postIds.isEmpty()) return emptyList()
        return transactionManager.suspendTransaction {
            Publications.selectAll()
                .where { Publications.postId inList postIds }
                .orderBy(Publications.id to SortOrder.ASC)
                .map { Publications.toPublication(it) }
        }
    }

    override suspend fun listForAccountBetween(
        accountId: Long,
        from: Instant,
        to: Instant,
        states: Set<PublicationState>,
    ): List<Publication> =
        transactionManager.suspendTransaction {
            // The effective time: when it went live, else when it is scheduled.
            val live = Publications.publishedAt.isNotNull() and
                    (Publications.publishedAt greaterEq from) and (Publications.publishedAt lessEq to)
            val planned = Publications.publishedAt.isNull() and
                    (Publications.scheduledAt greaterEq from) and (Publications.scheduledAt lessEq to)
            Publications.selectAll()
                .where { (Publications.accountId eq accountId) and (Publications.state inList states) and (live or planned) }
                .map { Publications.toPublication(it) }
        }

    override suspend fun remoteIds(accountId: Long): Set<String> =
        transactionManager.suspendTransaction {
            Publications.select(Publications.remoteId)
                .where { (Publications.accountId eq accountId) and Publications.remoteId.isNotNull() }
                .mapNotNull { it[Publications.remoteId] }
                .toSet()
        }

    override suspend fun listPublishedByAccount(accountId: Long, limit: Int): List<Publication> =
        transactionManager.suspendTransaction {
            Publications.selectAll()
                .where { (Publications.accountId eq accountId) and (Publications.state eq PublicationState.PUBLISHED) }
                .orderBy(Publications.publishedAt to SortOrder.DESC)
                .limit(limit)
                .map { Publications.toPublication(it) }
        }

    override suspend fun listByStates(states: Set<PublicationState>, accountId: Long?, limit: Int): List<Publication> =
        transactionManager.suspendTransaction {
            Publications.selectAll()
                .where {
                    val byState = Publications.state inList states
                    if (accountId == null) byState else byState and (Publications.accountId eq accountId)
                }
                .orderBy(Publications.scheduledAt to SortOrder.ASC)
                .limit(limit)
                .map { Publications.toPublication(it) }
        }

    override suspend fun listPublished(accountId: Long?, platform: Platform?, limit: Int, offset: Int): List<Publication> =
        transactionManager.suspendTransaction {
            Publications.selectAll()
                .where {
                    var condition: Op<Boolean> = Publications.state eq PublicationState.PUBLISHED
                    if (accountId != null) condition = condition and (Publications.accountId eq accountId)
                    if (platform != null) condition = condition and (Publications.platform eq platform)
                    condition
                }
                .orderBy(Publications.publishedAt to SortOrder.DESC)
                .limit(limit).offset(offset.toLong())
                .map { Publications.toPublication(it) }
        }

    override suspend fun create(
        postId: Long,
        accountId: Long,
        platform: Platform,
        method: PublicationMethod,
        state: PublicationState,
        scheduledAt: Instant,
    ): Publication =
        transactionManager.suspendTransaction {
            val now = kotlin.time.Clock.System.now()
            val id = Publications.insertAndGetId {
                it[Publications.postId] = postId
                it[Publications.accountId] = accountId
                it[Publications.platform] = platform
                it[Publications.method] = method
                it[Publications.state] = state
                it[Publications.scheduledAt] = scheduledAt
                it[attempts] = 0
                it[snapshotCount] = 0
                it[createdAt] = now
                it[updatedAt] = now
            }.value
            Publications.selectAll().where { Publications.id eq id }.map { Publications.toPublication(it) }.single()
        }

    override suspend fun update(publication: Publication): Publication =
        transactionManager.suspendTransaction {
            Publications.update({ Publications.id eq publication.id }) {
                it[method] = publication.method
                it[state] = publication.state
                it[scheduledAt] = publication.scheduledAt
                it[remoteId] = publication.remoteId
                it[remoteUrl] = publication.remoteUrl
                it[publishedAt] = publication.publishedAt
                it[error] = publication.error
                it[attempts] = publication.attempts
                it[nextAttemptAt] = publication.nextAttemptAt
                it[progress] = publication.progress
                it[snapshotCount] = publication.snapshotCount
                it[nextSnapshotAt] = publication.nextSnapshotAt
                it[nextCommentsPollAt] = publication.nextCommentsPollAt
                it[updatedAt] = publication.updatedAt
            }
            publication
        }

    override suspend fun transition(id: Long, from: Set<PublicationState>, to: PublicationState, updatedAt: Instant): Boolean =
        transactionManager.suspendTransaction {
            Publications.update({ (Publications.id eq id) and (Publications.state inList from) }) {
                it[state] = to
                it[Publications.updatedAt] = updatedAt
            } == 1
        }

    override suspend fun setNextAttempt(id: Long, at: Instant?) {
        transactionManager.suspendTransaction {
            Publications.update({ Publications.id eq id }) { it[nextAttemptAt] = at }
        }
    }

    override suspend fun listDueForPublishing(now: Instant, limit: Int): List<Publication> =
        transactionManager.suspendTransaction {
            val dueScheduled = (Publications.state eq PublicationState.SCHEDULED) and (Publications.scheduledAt lessEq now)
            // A draft in the creator's inbox is checked again until the platform shows the posted video.
            val resumable = listOf(PublicationState.QUEUED, PublicationState.PUBLISHING, PublicationState.AWAITING_CREATOR)
            val dueResume = (Publications.state inList resumable) and
                (Publications.nextAttemptAt lessEq now)
            Publications.selectAll()
                .where { dueScheduled or dueResume }
                .orderBy(Publications.scheduledAt to SortOrder.ASC)
                .limit(limit)
                .map { Publications.toPublication(it) }
        }

    override suspend fun listDueForSnapshot(now: Instant, limit: Int): List<Publication> =
        transactionManager.suspendTransaction {
            Publications.selectAll()
                .where { Publications.nextSnapshotAt lessEq now }
                .orderBy(Publications.nextSnapshotAt to SortOrder.ASC)
                .limit(limit)
                .map { Publications.toPublication(it) }
        }

    override suspend fun listDueForComments(now: Instant, limit: Int): List<Publication> =
        transactionManager.suspendTransaction {
            Publications.selectAll()
                .where { Publications.nextCommentsPollAt lessEq now }
                .orderBy(Publications.nextCommentsPollAt to SortOrder.ASC)
                .limit(limit)
                .map { Publications.toPublication(it) }
        }

    override suspend fun setNextSnapshot(id: Long, at: Instant?, snapshotCount: Int?) {
        transactionManager.suspendTransaction {
            Publications.update({ Publications.id eq id }) {
                it[nextSnapshotAt] = at
                if (snapshotCount != null) it[Publications.snapshotCount] = snapshotCount
            }
        }
    }

    override suspend fun setNextCommentsPoll(id: Long, at: Instant?) {
        transactionManager.suspendTransaction {
            Publications.update({ Publications.id eq id }) { it[nextCommentsPollAt] = at }
        }
    }

    override suspend fun recordCommentsPoll(id: Long, at: Instant, error: String?, next: Instant?) {
        transactionManager.suspendTransaction {
            Publications.update({ Publications.id eq id }) {
                if (error == null) it[commentsPolledAt] = at
                it[commentsError] = error
                it[nextCommentsPollAt] = next
            }
        }
    }

    override suspend fun findByRemoteId(platform: Platform, remoteId: String): Publication? =
        transactionManager.suspendTransaction {
            Publications.selectAll()
                .where { (Publications.platform eq platform) and (Publications.remoteId eq remoteId) }
                .orderBy(Publications.id to SortOrder.DESC)
                .firstOrNull()
                ?.let { Publications.toPublication(it) }
        }

}
