package me.nathanfallet.reelay.domain.usecases.publications

import kotlinx.coroutines.CancellationException
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.posts.PostPayload
import me.nathanfallet.reelay.domain.models.publications.PublicationMethod
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.repositories.AccountsRepository
import me.nathanfallet.reelay.domain.repositories.PostsRepository
import me.nathanfallet.reelay.domain.repositories.PublicationsRepository
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import me.nathanfallet.reelay.domain.services.platforms.PlatformSessions
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

class ImportPublishedUseCaseImpl(
    private val accountsRepository: AccountsRepository,
    private val postsRepository: PostsRepository,
    private val publicationsRepository: PublicationsRepository,
    private val platformSessions: PlatformSessions,
    private val runtimeSettings: RuntimeSettings,
    private val clock: Clock = Clock.System,
) : ImportPublishedUseCase {

    override suspend fun invoke(accountId: Long): ImportResult {
        val now = clock.now()
        return try {
            val session = platformSessions.open(accountId, Capability.IMPORT)
            // Keeps the comment webhooks on, also for accounts connected before they existed.
            try {
                session.adapter.subscribeToCommentNotifications(session.account, session.tokens)
            } catch (e: PlatformException) {
                // Best effort: the polling covers the comments anyway.
            }
            // Look back a little before the last import: a post can show up in the list late.
            val after = accountsRepository.lastImportAt(accountId)?.minus(OVERLAP)
            val known = publicationsRepository.remoteIds(accountId)
            val fresh = session.adapter.listPublished(session.account, session.tokens, after)
                .filter { it.remoteId !in known }
                .distinctBy { it.remoteId }
                .sortedBy { it.publishedAt }
            val readsComments = Capability.READ_COMMENTS in session.adapter.capabilities
            val commentsMaxAge = runtimeSettings.int(Setting.COMMENTS_MAX_AGE_DAYS).days
            fresh.forEachIndexed { index, remote ->
                val post = postsRepository.create(
                    PostPayload(title = remote.title, caption = remote.caption, mediaIds = emptyList()),
                    createdAt = remote.publishedAt,
                )
                val publication = publicationsRepository.create(
                    post.id, accountId, session.account.platform, PublicationMethod.IMPORTED, PublicationState.PUBLISHED,
                    remote.publishedAt,
                )
                // Spread the first readings, so a long history doesn't hit the platform all at once.
                val firstReading = now + STAGGER * index
                publicationsRepository.update(
                    publication.copy(
                        remoteId = remote.remoteId,
                        remoteUrl = remote.remoteUrl,
                        publishedAt = remote.publishedAt,
                        snapshotCount = 0,
                        nextSnapshotAt = firstReading,
                        nextCommentsPollAt = firstReading.takeIf { readsComments && now - remote.publishedAt < commentsMaxAge },
                        updatedAt = now,
                    )
                )
            }
            accountsRepository.markImported(accountId, now, now + INTERVAL)
            ImportResult(fresh.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: PlatformException.RateLimited) {
            failed(accountId, e, now + e.retryAfter)
        } catch (e: PlatformException.AuthExpired) {
            accountsRepository.updateStatus(accountId, AccountStatus.NEEDS_REAUTH, e.message)
            failed(accountId, e, now + INTERVAL)
        } catch (e: PlatformException) {
            failed(accountId, e, now + INTERVAL)
        } catch (e: Exception) {
            // Unexpected: keep the reason on the account, and let the job be retried.
            accountsRepository.markImportFailed(accountId, e.message ?: e::class.simpleName.orEmpty(), null)
            throw e
        }
    }

    private suspend fun failed(accountId: Long, e: PlatformException, next: kotlin.time.Instant): ImportResult {
        val message = e.message ?: e::class.simpleName.orEmpty()
        accountsRepository.markImportFailed(accountId, message, next)
        return ImportResult(0, message)
    }

    companion object {
        /** How often an account is checked for posts published outside reelay. */
        val INTERVAL = 6.hours

        private val OVERLAP = 7.days
        private val STAGGER = 10.seconds
    }

}
