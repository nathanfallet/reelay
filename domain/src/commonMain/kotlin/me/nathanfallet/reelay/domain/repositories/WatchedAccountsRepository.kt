package me.nathanfallet.reelay.domain.repositories

import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.watch.WatchedAccount
import me.nathanfallet.reelay.domain.models.watch.WatchedAccountReading
import kotlin.time.Instant

/** The accounts followed for study, and their dated readings. */
interface WatchedAccountsRepository {

    suspend fun create(platform: Platform, username: String, niche: String?, now: Instant): WatchedAccount

    suspend fun get(id: Long): WatchedAccount?

    suspend fun getByUsername(platform: Platform, username: String): WatchedAccount?

    /** Every watched account, by username. */
    suspend fun list(): List<WatchedAccount>

    suspend fun setNiche(id: Long, niche: String?)

    /** Deletes the account with its readings and posts. */
    suspend fun delete(id: Long): Boolean

    /** The accounts whose next reading is due (or was never planned). */
    suspend fun listDue(now: Instant, limit: Int): List<WatchedAccount>

    suspend fun setNextRead(id: Long, at: Instant)

    /** The outcome of a reading: [error] null on success, which also sets the name and the last read time. */
    suspend fun recordRead(id: Long, at: Instant, name: String?, error: String?, next: Instant)

    suspend fun addReading(id: Long, capturedAt: Instant, followers: Long?, mediaCount: Long?): WatchedAccountReading

    /** The account's readings at or after [since] (all when null), oldest first. */
    suspend fun listReadings(id: Long, since: Instant?): List<WatchedAccountReading>

    /** The readings of several accounts at or after [since], oldest first. */
    suspend fun listReadingsByAccounts(ids: Collection<Long>, since: Instant?): Map<Long, List<WatchedAccountReading>>

}
