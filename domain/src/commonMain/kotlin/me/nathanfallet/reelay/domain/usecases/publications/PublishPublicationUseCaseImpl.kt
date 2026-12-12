package me.nathanfallet.reelay.domain.usecases.publications

import kotlinx.coroutines.CancellationException
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.alerts.AlertKind
import me.nathanfallet.reelay.domain.models.alerts.AlertPayload
import me.nathanfallet.reelay.domain.models.metrics.SnapshotSchedule
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.publications.*
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.repositories.*
import me.nathanfallet.reelay.domain.services.MediaLinks
import me.nathanfallet.reelay.domain.services.MissingSettingException
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import me.nathanfallet.reelay.domain.services.platforms.PlatformAdapters
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class PublishPublicationUseCaseImpl(
    private val publicationsRepository: PublicationsRepository,
    private val postsRepository: PostsRepository,
    private val accountsRepository: AccountsRepository,
    private val mediaAssetsRepository: MediaAssetsRepository,
    private val alertsRepository: AlertsRepository,
    private val platformAdapters: PlatformAdapters,
    private val mediaLinks: MediaLinks,
    private val runtimeSettings: RuntimeSettings,
    private val clock: Clock = Clock.System,
) : PublishPublicationUseCase {

    override suspend fun invoke(publicationId: Long) {
        var publication = publicationsRepository.get(publicationId) ?: return
        when (publication.state) {
            PublicationState.QUEUED -> {
                val started = publicationsRepository.transition(
                    publication.id, setOf(PublicationState.QUEUED), PublicationState.PUBLISHING, clock.now(),
                )
                if (!started) return
                publication = publication.copy(state = PublicationState.PUBLISHING)
            }

            PublicationState.PUBLISHING, PublicationState.AWAITING_CREATOR -> Unit
            else -> return
        }

        try {
            record(publication, attempt(publication))
        } catch (e: CancellationException) {
            throw e
        } catch (e: PlatformException.RateLimited) {
            retryLater(publication, e.retryAfter, e.message, countsAsAttempt = false)
        } catch (e: PlatformException.Transient) {
            retryOrFail(publication, e.message ?: "Temporary platform error.")
        } catch (e: PlatformException.AuthExpired) {
            accountsRepository.updateStatus(publication.accountId, AccountStatus.NEEDS_REAUTH, e.message)
            raise(publication, AlertKind.AUTH_EXPIRED, "The account must be reconnected: ${e.message}", once = true)
            fail(publication, e.message ?: "The account must be reconnected.")
        } catch (e: PlatformException) {
            fail(publication, e.message ?: "The platform refused the publication.")
        } catch (e: MissingSettingException) {
            fail(publication, e.message ?: "A setting is missing.")
        } catch (e: Exception) {
            retryOrFail(publication, "Unexpected error: ${e.message ?: e::class.simpleName}")
        }
    }

    private suspend fun attempt(publication: Publication): PublishOutcome {
        val post = postsRepository.get(publication.postId) ?: throw PlatformException.Rejected("The post no longer exists.")
        val account = accountsRepository.get(publication.accountId)
            ?: throw PlatformException.Rejected("The account no longer exists.")
        if (account.status != AccountStatus.CONNECTED) {
            throw PlatformException.AuthExpired("@${account.username} is not connected (${account.statusMessage ?: account.status.name}).")
        }
        val tokens = accountsRepository.getTokens(account.id)
            ?: throw PlatformException.AuthExpired("@${account.username} has no tokens.")

        val assets = mediaAssetsRepository.getAll(post.mediaIds).associateBy { it.id }
        val media = post.mediaIds.map { assets[it] ?: throw PlatformException.Rejected("Media $it no longer exists.") }
        val adapter = platformAdapters.require(account.platform, platformAdapters.publishCapability(account.platform, media))
        suspend fun link(asset: me.nathanfallet.reelay.domain.models.media.MediaAsset) =
            PublishMedia(asset, if (adapter.needsPublicMediaUrls) mediaLinks.publicUrl(asset) else null)

        val cover = post.coverMediaId?.let { mediaAssetsRepository.get(it) }?.let { link(it) }
        val request = PublishRequest(post, publication, media.map { link(it) }, cover, publication.progress)
        return adapter.publish(account, tokens, request)
    }

    private suspend fun record(publication: Publication, outcome: PublishOutcome) {
        val now = clock.now()
        val updated = when (outcome) {
            is PublishOutcome.Published -> {
                val readsComments = platformAdapters.supports(publication.platform, Capability.READ_COMMENTS)
                publication.copy(
                    state = PublicationState.PUBLISHED,
                    remoteId = outcome.remoteId,
                    remoteUrl = outcome.remoteUrl,
                    publishedAt = outcome.publishedAt,
                    error = null,
                    nextAttemptAt = null,
                    snapshotCount = 0,
                    nextSnapshotAt = SnapshotSchedule.dueAt(
                        outcome.publishedAt, 0, runtimeSettings.int(Setting.METRICS_MAX_AGE_DAYS),
                    ),
                    nextCommentsPollAt = if (readsComments) now + runtimeSettings.int(Setting.COMMENTS_POLL_MINUTES).minutes else null,
                )
            }

            is PublishOutcome.InProgress -> publication.copy(
                state = PublicationState.PUBLISHING,
                progress = outcome.progress,
                error = null,
                nextAttemptAt = now + outcome.retryAfter,
            )

            is PublishOutcome.AwaitingCreator -> publication.copy(
                state = PublicationState.AWAITING_CREATOR,
                progress = outcome.progress,
                error = null,
                nextAttemptAt = outcome.checkAfter?.let { now + it },
            )
        }
        publicationsRepository.update(updated.copy(updatedAt = now))
    }

    private suspend fun retryLater(publication: Publication, delay: Duration, reason: String?, countsAsAttempt: Boolean) {
        val now = clock.now()
        // A draft already in the creator's inbox stays there while reelay looks for the posted video.
        val awaiting = publication.state == PublicationState.AWAITING_CREATOR
        publicationsRepository.update(
            publication.copy(
                state = if (awaiting) PublicationState.AWAITING_CREATOR else PublicationState.PUBLISHING,
                attempts = publication.attempts + if (countsAsAttempt) 1 else 0,
                error = reason,
                nextAttemptAt = now + delay,
                updatedAt = now,
            )
        )
    }

    private suspend fun retryOrFail(publication: Publication, reason: String) {
        if (publication.state == PublicationState.AWAITING_CREATOR) {
            // Looking for a posted draft never gives up on a passing error: the draft itself is fine.
            return retryLater(publication, AWAITING_RETRY, reason, countsAsAttempt = false)
        }
        val attempts = publication.attempts + 1
        if (attempts >= MAX_ATTEMPTS) {
            fail(publication.copy(attempts = attempts), "$reason (gave up after $attempts attempts)")
        } else {
            retryLater(publication, BACKOFF[attempts - 1], reason, countsAsAttempt = true)
        }
    }

    private suspend fun fail(publication: Publication, reason: String) {
        val now = clock.now()
        publicationsRepository.update(
            publication.copy(state = PublicationState.FAILED, error = reason, nextAttemptAt = null, updatedAt = now)
        )
        raise(publication, AlertKind.PUBLISH_FAILED, "Post #${publication.postId} could not be published: $reason", once = false)
    }

    private suspend fun raise(publication: Publication, kind: AlertKind, message: String, once: Boolean) {
        val now = clock.now()
        if (once && alertsRepository.exists(publication.accountId, null, kind, now - 24.hours)) return
        alertsRepository.create(
            AlertPayload(publication.accountId, if (once) null else publication.id, kind, message), now,
        )
    }

    companion object {
        const val MAX_ATTEMPTS = 5
        private val BACKOFF = listOf(1.minutes, 5.minutes, 15.minutes, 30.minutes)
        private val AWAITING_RETRY = 30.minutes
    }

}
