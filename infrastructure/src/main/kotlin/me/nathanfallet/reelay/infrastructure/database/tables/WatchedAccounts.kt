package me.nathanfallet.reelay.infrastructure.database.tables

import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.watch.WatchedAccount
import me.nathanfallet.reelay.domain.models.watch.WatchedAccountReading
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.datetime.timestamp

/** Other people's accounts, followed for study (read through Business Discovery). */
object WatchedAccounts : LongIdTable() {

    val platform = enumerationByName("platform", 20, Platform::class)
    val username = varchar("username", 255)
    val niche = varchar("niche", 255).nullable()
    val displayName = text("display_name").nullable()
    val createdAt = timestamp("created_at")
    val lastReadAt = timestamp("last_read_at").nullable()
    val nextReadAt = timestamp("next_read_at").nullable()
    val lastError = text("last_error").nullable()

    init {
        uniqueIndex(platform, username)
    }

    fun toWatchedAccount(row: ResultRow) = WatchedAccount(
        id = row[id].value,
        platform = row[platform],
        username = row[username],
        niche = row[niche],
        name = row[displayName],
        createdAt = row[createdAt],
        lastReadAt = row[lastReadAt],
        nextReadAt = row[nextReadAt],
        lastError = row[lastError],
    )

}

/** Append-only readings of the watched accounts. */
object WatchedAccountReadings : LongIdTable() {

    val watchedAccountId = reference("watched_account_id", WatchedAccounts, onDelete = ReferenceOption.CASCADE)
    val capturedAt = timestamp("captured_at")
    val followers = long("followers_count").nullable()
    val mediaCount = long("media_count").nullable()

    init {
        index(false, watchedAccountId, capturedAt)
    }

    fun toReading(row: ResultRow) = WatchedAccountReading(
        id = row[id].value,
        watchedAccountId = row[watchedAccountId].value,
        capturedAt = row[capturedAt],
        followers = row[followers],
        mediaCount = row[mediaCount],
    )

}
