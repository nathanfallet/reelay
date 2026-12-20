package me.nathanfallet.reelay.infrastructure.database.tables

import me.nathanfallet.reelay.domain.models.accounts.Account
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.platforms.Platform
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.datetime.timestamp

object Accounts : LongIdTable() {

    val platform = enumerationByName("platform", 20, Platform::class)
    val remoteId = varchar("remote_id", 255)
    val username = varchar("username", 255)
    val displayName = text("display_name").nullable()
    val profilePictureUrl = text("profile_picture_url").nullable()
    val status = enumerationByName("status", 20, AccountStatus::class)
    val statusMessage = text("status_message").nullable()
    val maxPostsPerDay = integer("max_posts_per_day").nullable()
    val minGapMinutes = integer("min_gap_minutes").nullable()

    /** The OAuth tokens, as a sealed envelope (context `account:<platform>:<remoteId>`). */
    val tokens = text("tokens").nullable()
    val tokenExpiresAt = timestamp("token_expires_at").nullable()
    val nextTokenRefreshAt = timestamp("next_token_refresh_at").nullable()
    val lastImportAt = timestamp("last_import_at").nullable()
    val nextImportAt = timestamp("next_import_at").nullable()
    val lastImportError = text("last_import_error").nullable()
    val nextStatsAt = timestamp("next_stats_at").nullable()
    val createdAt = timestamp("created_at")
    val updatedAt = timestamp("updated_at")

    init {
        uniqueIndex(platform, remoteId)
    }

    fun toAccount(row: ResultRow) = Account(
        id = row[id].value,
        platform = row[platform],
        remoteId = row[remoteId],
        username = row[username],
        displayName = row[displayName],
        profilePictureUrl = row[profilePictureUrl],
        status = row[status],
        statusMessage = row[statusMessage],
        maxPostsPerDay = row[maxPostsPerDay],
        minGapMinutes = row[minGapMinutes],
        tokenExpiresAt = row[tokenExpiresAt],
        nextTokenRefreshAt = row[nextTokenRefreshAt],
        createdAt = row[createdAt],
        updatedAt = row[updatedAt],
        lastImportAt = row[lastImportAt],
        nextImportAt = row[nextImportAt],
        lastImportError = row[lastImportError],
        nextStatsAt = row[nextStatsAt],
    )

}
