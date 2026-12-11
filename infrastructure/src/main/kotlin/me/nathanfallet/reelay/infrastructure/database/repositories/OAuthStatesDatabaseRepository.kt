package me.nathanfallet.reelay.infrastructure.database.repositories

import me.nathanfallet.reelay.domain.models.accounts.OAuthState
import me.nathanfallet.reelay.domain.repositories.OAuthStatesRepository
import me.nathanfallet.reelay.infrastructure.database.TransactionManager
import me.nathanfallet.reelay.infrastructure.database.tables.OAuthStates
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import kotlin.time.Instant

class OAuthStatesDatabaseRepository(
    private val transactionManager: TransactionManager,
) : OAuthStatesRepository {

    override suspend fun create(state: OAuthState) {
        transactionManager.suspendTransaction {
            OAuthStates.insert {
                it[OAuthStates.state] = state.state
                it[platform] = state.platform
                it[redirectUri] = state.redirectUri
                it[codeVerifier] = state.codeVerifier
                it[createdAt] = state.createdAt
            }
        }
    }

    override suspend fun consume(state: String): OAuthState? =
        transactionManager.suspendTransaction {
            val row = OAuthStates.selectAll().where { OAuthStates.state eq state }.firstOrNull()
                ?: return@suspendTransaction null
            // Single use: only the caller whose delete went through gets the state.
            if (OAuthStates.deleteWhere { OAuthStates.state eq state } != 1) return@suspendTransaction null
            OAuthState(
                state = row[OAuthStates.state],
                platform = row[OAuthStates.platform],
                redirectUri = row[OAuthStates.redirectUri],
                codeVerifier = row[OAuthStates.codeVerifier],
                createdAt = row[OAuthStates.createdAt],
            )
        }

    override suspend fun deleteOlderThan(before: Instant) {
        transactionManager.suspendTransaction {
            OAuthStates.deleteWhere { OAuthStates.createdAt less before }
        }
    }

}
