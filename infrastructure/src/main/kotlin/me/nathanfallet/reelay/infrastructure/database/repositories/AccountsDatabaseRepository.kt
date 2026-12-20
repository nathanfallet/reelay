package me.nathanfallet.reelay.infrastructure.database.repositories

import me.nathanfallet.reelay.api.Serialization
import me.nathanfallet.reelay.domain.models.accounts.Account
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.accounts.AccountTokens
import me.nathanfallet.reelay.domain.models.accounts.ConnectedAccount
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.repositories.AccountsRepository
import me.nathanfallet.reelay.infrastructure.database.TransactionManager
import me.nathanfallet.reelay.infrastructure.database.tables.Accounts
import me.nathanfallet.reelay.infrastructure.secrets.SecretCipher
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.*
import kotlin.time.Clock
import kotlin.time.Instant

/** [AccountsRepository] over the `Accounts` table; the tokens column holds a sealed envelope. */
class AccountsDatabaseRepository(
    private val transactionManager: TransactionManager,
    private val cipher: SecretCipher,
) : AccountsRepository {

    override suspend fun list(): List<Account> =
        transactionManager.suspendTransaction {
            Accounts.selectAll()
                .orderBy(Accounts.platform to SortOrder.ASC, Accounts.username to SortOrder.ASC)
                .map { Accounts.toAccount(it) }
        }

    override suspend fun get(id: Long): Account? =
        transactionManager.suspendTransaction {
            Accounts.selectAll().where { Accounts.id eq id }.map { Accounts.toAccount(it) }.firstOrNull()
        }

    override suspend fun getByRemoteId(platform: Platform, remoteId: String): Account? =
        transactionManager.suspendTransaction {
            Accounts.selectAll()
                .where { (Accounts.platform eq platform) and (Accounts.remoteId eq remoteId) }
                .map { Accounts.toAccount(it) }
                .firstOrNull()
        }

    override suspend fun upsertConnected(
        platform: Platform,
        connected: ConnectedAccount,
        nextTokenRefreshAt: Instant?,
    ): Account {
        val sealed = seal(platform, connected.remoteId, connected.tokens)
        val now = Clock.System.now()
        return transactionManager.suspendTransaction {
            val existing = Accounts.selectAll()
                .where { (Accounts.platform eq platform) and (Accounts.remoteId eq connected.remoteId) }
                .firstOrNull()
            val id = if (existing == null) {
                Accounts.insertAndGetId {
                    it[Accounts.platform] = platform
                    it[remoteId] = connected.remoteId
                    it[username] = connected.username
                    it[displayName] = connected.displayName
                    it[profilePictureUrl] = connected.profilePictureUrl
                    it[status] = AccountStatus.CONNECTED
                    it[statusMessage] = null
                    it[tokens] = sealed
                    it[tokenExpiresAt] = connected.tokens.accessTokenExpiresAt
                    it[Accounts.nextTokenRefreshAt] = nextTokenRefreshAt
                    it[createdAt] = now
                    it[updatedAt] = now
                }.value
            } else {
                val id = existing[Accounts.id].value
                Accounts.update({ Accounts.id eq id }) {
                    it[username] = connected.username
                    it[displayName] = connected.displayName
                    it[profilePictureUrl] = connected.profilePictureUrl
                    it[status] = AccountStatus.CONNECTED
                    it[statusMessage] = null
                    it[tokens] = sealed
                    it[tokenExpiresAt] = connected.tokens.accessTokenExpiresAt
                    it[Accounts.nextTokenRefreshAt] = nextTokenRefreshAt
                    it[updatedAt] = now
                }
                id
            }
            Accounts.selectAll().where { Accounts.id eq id }.map { Accounts.toAccount(it) }.single()
        }
    }

    override suspend fun getTokens(id: Long): AccountTokens? {
        val row = transactionManager.suspendTransaction {
            Accounts.select(Accounts.platform, Accounts.remoteId, Accounts.tokens)
                .where { Accounts.id eq id }
                .firstOrNull()
        } ?: return null
        val sealed = row[Accounts.tokens] ?: return null
        val json = cipher.open(sealed, context(row[Accounts.platform], row[Accounts.remoteId]))
        return Serialization.json.decodeFromString<AccountTokens>(json)
    }

    override suspend fun updateTokens(id: Long, tokens: AccountTokens, nextTokenRefreshAt: Instant?) {
        val account = get(id) ?: return
        val sealed = seal(account.platform, account.remoteId, tokens)
        transactionManager.suspendTransaction {
            Accounts.update({ Accounts.id eq id }) {
                it[Accounts.tokens] = sealed
                it[tokenExpiresAt] = tokens.accessTokenExpiresAt
                it[Accounts.nextTokenRefreshAt] = nextTokenRefreshAt
                it[updatedAt] = Clock.System.now()
            }
        }
    }

    override suspend fun updateStatus(id: Long, status: AccountStatus, message: String?) {
        transactionManager.suspendTransaction {
            Accounts.update({ Accounts.id eq id }) {
                it[Accounts.status] = status
                it[statusMessage] = message
                it[updatedAt] = Clock.System.now()
            }
        }
    }

    override suspend fun updateCadence(id: Long, maxPostsPerDay: Int?, minGapMinutes: Int?): Account? =
        transactionManager.suspendTransaction {
            val updated = Accounts.update({ Accounts.id eq id }) {
                it[Accounts.maxPostsPerDay] = maxPostsPerDay
                it[Accounts.minGapMinutes] = minGapMinutes
                it[updatedAt] = Clock.System.now()
            }
            if (updated == 0) null
            else Accounts.selectAll().where { Accounts.id eq id }.map { Accounts.toAccount(it) }.firstOrNull()
        }

    override suspend fun listDueForTokenRefresh(now: Instant): List<Account> =
        transactionManager.suspendTransaction {
            Accounts.selectAll()
                .where { (Accounts.status eq AccountStatus.CONNECTED) and (Accounts.nextTokenRefreshAt lessEq now) }
                .map { Accounts.toAccount(it) }
        }

    override suspend fun setNextTokenRefresh(id: Long, at: Instant?) {
        transactionManager.suspendTransaction {
            Accounts.update({ Accounts.id eq id }) { it[nextTokenRefreshAt] = at }
        }
    }

    override suspend fun listDueForImport(now: Instant): List<Account> =
        transactionManager.suspendTransaction {
            Accounts.selectAll()
                .where {
                    (Accounts.status eq AccountStatus.CONNECTED) and
                        (Accounts.nextImportAt.isNull() or (Accounts.nextImportAt lessEq now))
                }
                .map { Accounts.toAccount(it) }
        }

    override suspend fun lastImportAt(id: Long): Instant? =
        transactionManager.suspendTransaction {
            Accounts.select(Accounts.lastImportAt).where { Accounts.id eq id }.firstOrNull()?.get(Accounts.lastImportAt)
        }

    override suspend fun listDueForStats(now: Instant): List<Account> =
        transactionManager.suspendTransaction {
            Accounts.selectAll()
                .where {
                    (Accounts.status eq AccountStatus.CONNECTED) and
                        (Accounts.nextStatsAt.isNull() or (Accounts.nextStatsAt lessEq now))
                }
                .map { Accounts.toAccount(it) }
        }

    override suspend fun setNextStats(id: Long, at: Instant) {
        transactionManager.suspendTransaction {
            Accounts.update({ Accounts.id eq id }) { it[nextStatsAt] = at }
        }
    }

    override suspend fun setNextImport(id: Long, at: Instant) {
        transactionManager.suspendTransaction {
            Accounts.update({ Accounts.id eq id }) { it[nextImportAt] = at }
        }
    }

    override suspend fun markImported(id: Long, at: Instant, next: Instant) {
        transactionManager.suspendTransaction {
            Accounts.update({ Accounts.id eq id }) {
                it[lastImportAt] = at
                it[nextImportAt] = next
                it[lastImportError] = null
            }
        }
    }

    override suspend fun markImportFailed(id: Long, error: String, next: Instant?) {
        transactionManager.suspendTransaction {
            Accounts.update({ Accounts.id eq id }) {
                it[lastImportError] = error
                if (next != null) it[nextImportAt] = next
            }
        }
    }

    override suspend fun delete(id: Long): Boolean =
        transactionManager.suspendTransaction {
            Accounts.deleteWhere { Accounts.id eq id } == 1
        }

    private fun seal(platform: Platform, remoteId: String, tokens: AccountTokens): String =
        cipher.seal(Serialization.json.encodeToString(tokens), context(platform, remoteId))

    private fun context(platform: Platform, remoteId: String) = "account:${platform.name}:$remoteId"

}
