package me.nathanfallet.reelay.presentation.mappers.accounts

import me.nathanfallet.reelay.api.responses.accounts.AccountResponse
import me.nathanfallet.reelay.api.responses.accounts.AccountSnapshotResponse
import me.nathanfallet.reelay.api.responses.accounts.AccountSnapshotsResponse
import me.nathanfallet.reelay.api.responses.accounts.CadenceVerdictResponse
import me.nathanfallet.reelay.api.responses.accounts.PlatformResponse
import me.nathanfallet.reelay.domain.models.accounts.Account
import me.nathanfallet.reelay.domain.models.accounts.AccountSnapshot
import me.nathanfallet.reelay.domain.models.platforms.PlatformInfo
import me.nathanfallet.reelay.domain.models.publications.CadenceVerdict

fun PlatformInfo.toPlatformResponse() = PlatformResponse(
    platform = platform.slug,
    label = platform.label,
    configured = configured,
    publicationMethod = publicationMethod.name,
    capabilities = capabilities.map { it.name }.sorted(),
)

fun Account.toAccountResponse() = AccountResponse(
    id = id,
    platform = platform.slug,
    username = username,
    displayName = displayName,
    profilePictureUrl = profilePictureUrl,
    status = status.name,
    statusMessage = statusMessage,
    maxPostsPerDay = maxPostsPerDay,
    minGapMinutes = minGapMinutes,
    tokenExpiresAt = tokenExpiresAt,
    createdAt = createdAt,
    lastImportAt = lastImportAt,
    nextImportAt = nextImportAt,
    lastImportError = lastImportError,
)

fun CadenceVerdict.toCadenceVerdictResponse() = CadenceVerdictResponse(
    accountId = accountId,
    username = username,
    at = at,
    maxPostsPerDay = rule.maxPostsPerDay,
    minGapMinutes = rule.minGapMinutes,
    allowed = allowed,
    reasons = reasons,
    nextAllowedAt = nextAllowedAt,
)

fun List<AccountSnapshot>.toResponse(accountId: Long) = AccountSnapshotsResponse(
    accountId = accountId,
    snapshots = map { AccountSnapshotResponse(it.capturedAt, it.stats.followers, it.stats.following, it.stats.mediaCount) },
)
