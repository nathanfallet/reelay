package me.nathanfallet.reelay.infrastructure.database.repositories

import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.watch.WatchedAccount
import me.nathanfallet.reelay.domain.models.watch.WatchedAccountReading
import me.nathanfallet.reelay.domain.repositories.WatchedAccountsRepository
import me.nathanfallet.reelay.infrastructure.database.TransactionManager
import me.nathanfallet.reelay.infrastructure.database.tables.WatchedAccountReadings
import me.nathanfallet.reelay.infrastructure.database.tables.WatchedAccounts
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Instant

class WatchedAccountsDatabaseRepository(
    private val transactionManager: TransactionManager,
) : WatchedAccountsRepository {

    override suspend fun create(platform: Platform, username: String, niche: String?, now: Instant): WatchedAccount =
        transactionManager.suspendTransaction {
            val id = WatchedAccounts.insertAndGetId {
                it[WatchedAccounts.platform] = platform
                it[WatchedAccounts.username] = username
                it[WatchedAccounts.niche] = niche
                it[createdAt] = now
            }.value
            WatchedAccount(id, platform, username, niche, null, now, null, null, null)
        }

    override suspend fun get(id: Long): WatchedAccount? = transactionManager.suspendTransaction {
        WatchedAccounts.selectAll().where { WatchedAccounts.id eq id }.firstOrNull()?.let(WatchedAccounts::toWatchedAccount)
    }

    override suspend fun getByUsername(platform: Platform, username: String): WatchedAccount? =
        transactionManager.suspendTransaction {
            WatchedAccounts.selectAll()
                .where { (WatchedAccounts.platform eq platform) and (WatchedAccounts.username eq username) }
                .firstOrNull()?.let(WatchedAccounts::toWatchedAccount)
        }

    override suspend fun list(): List<WatchedAccount> = transactionManager.suspendTransaction {
        WatchedAccounts.selectAll().orderBy(WatchedAccounts.username to SortOrder.ASC).map(WatchedAccounts::toWatchedAccount)
    }

    override suspend fun setNiche(id: Long, niche: String?) {
        transactionManager.suspendTransaction {
            WatchedAccounts.update({ WatchedAccounts.id eq id }) { it[WatchedAccounts.niche] = niche }
        }
    }

    override suspend fun delete(id: Long): Boolean = transactionManager.suspendTransaction {
        WatchedAccounts.deleteWhere { WatchedAccounts.id eq id } > 0
    }

    override suspend fun listDue(now: Instant, limit: Int): List<WatchedAccount> = transactionManager.suspendTransaction {
        WatchedAccounts.selectAll()
            .where { WatchedAccounts.nextReadAt.isNull() or (WatchedAccounts.nextReadAt lessEq now) }
            .orderBy(WatchedAccounts.nextReadAt to SortOrder.ASC)
            .limit(limit)
            .map(WatchedAccounts::toWatchedAccount)
    }

    override suspend fun setNextRead(id: Long, at: Instant) {
        transactionManager.suspendTransaction {
            WatchedAccounts.update({ WatchedAccounts.id eq id }) { it[nextReadAt] = at }
        }
    }

    override suspend fun recordRead(id: Long, at: Instant, name: String?, error: String?, next: Instant) {
        transactionManager.suspendTransaction {
            WatchedAccounts.update({ WatchedAccounts.id eq id }) {
                it[lastError] = error
                it[nextReadAt] = next
                if (error == null) {
                    it[lastReadAt] = at
                    if (name != null) it[displayName] = name
                }
            }
        }
    }

    override suspend fun addReading(id: Long, capturedAt: Instant, followers: Long?, mediaCount: Long?): WatchedAccountReading =
        transactionManager.suspendTransaction {
            val readingId = WatchedAccountReadings.insertAndGetId {
                it[watchedAccountId] = id
                it[WatchedAccountReadings.capturedAt] = capturedAt
                it[WatchedAccountReadings.followers] = followers
                it[WatchedAccountReadings.mediaCount] = mediaCount
            }.value
            WatchedAccountReading(readingId, id, capturedAt, followers, mediaCount)
        }

    override suspend fun listReadings(id: Long, since: Instant?): List<WatchedAccountReading> =
        listReadingsByAccounts(listOf(id), since)[id].orEmpty()

    override suspend fun listReadingsByAccounts(ids: Collection<Long>, since: Instant?): Map<Long, List<WatchedAccountReading>> =
        if (ids.isEmpty()) emptyMap() else transactionManager.suspendTransaction {
            WatchedAccountReadings.selectAll()
                .where {
                    (WatchedAccountReadings.watchedAccountId inList ids) and
                        (if (since == null) Op.TRUE else WatchedAccountReadings.capturedAt greaterEq since)
                }
                .orderBy(WatchedAccountReadings.capturedAt to SortOrder.ASC)
                .map(WatchedAccountReadings::toReading)
                .groupBy { it.watchedAccountId }
        }

}
