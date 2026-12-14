package me.nathanfallet.reelay.domain.usecases.metrics

import kotlinx.coroutines.CancellationException
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.metrics.MetricSnapshot
import me.nathanfallet.reelay.domain.models.metrics.SnapshotSchedule
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.repositories.AccountsRepository
import me.nathanfallet.reelay.domain.repositories.MetricSnapshotsRepository
import me.nathanfallet.reelay.domain.repositories.PublicationsRepository
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import me.nathanfallet.reelay.domain.services.platforms.PlatformSessions
import me.nathanfallet.reelay.domain.usecases.alerts.DetectThrottlingUseCase
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class CaptureSnapshotUseCaseImpl(
    private val publicationsRepository: PublicationsRepository,
    private val metricSnapshotsRepository: MetricSnapshotsRepository,
    private val accountsRepository: AccountsRepository,
    private val platformSessions: PlatformSessions,
    private val detectThrottlingUseCase: DetectThrottlingUseCase,
    private val runtimeSettings: RuntimeSettings,
    private val captureRetentionUseCase: CaptureRetentionUseCase? = null,
    private val clock: Clock = Clock.System,
) : CaptureSnapshotUseCase {

    override suspend fun invoke(publicationId: Long, scheduled: Boolean): MetricSnapshot? {
        val publication = publicationsRepository.get(publicationId) ?: return null
        if (publication.state != PublicationState.PUBLISHED || publication.remoteId == null) {
            if (scheduled) publicationsRepository.setNextSnapshot(publication.id, null)
            return null
        }
        if (!scheduled) return capture(publication, checkpoint = null)
        return try {
            val publishedAt = publication.publishedAt ?: clock.now()
            // A reading due to a checkpoint is labelled with it; a regular refresh in between is not.
            val maxAge = runtimeSettings.int(Setting.METRICS_MAX_AGE_DAYS)
            val atCheckpoint = SnapshotSchedule.dueAt(publishedAt, publication.snapshotCount, maxAge)?.let { it <= clock.now() } == true
            val checkpoint = if (atCheckpoint) SnapshotSchedule.labelFor(clock.now() - publishedAt) else null
            val snapshot = capture(publication, checkpoint)
            scheduleNext(publication)
            detectThrottlingUseCase(publication.id)
            if (checkpoint != null && (checkpoint in RETENTION_CHECKPOINTS || checkpoint.startsWith("W"))) captureRetention(publication)
            snapshot
        } catch (e: CancellationException) {
            throw e
        } catch (e: PlatformException.RateLimited) {
            retryAt(publication, clock.now() + e.retryAfter)
        } catch (e: PlatformException.AuthExpired) {
            accountsRepository.updateStatus(publication.accountId, AccountStatus.NEEDS_REAUTH, e.message)
            retryAt(publication, clock.now() + 6.hours)
        } catch (e: PlatformException.Rejected) {
            // The media is gone (deleted on the platform): its history stays, the readings stop.
            publicationsRepository.setNextSnapshot(publication.id, null)
            null
        } catch (e: PlatformException.Unsupported) {
            publicationsRepository.setNextSnapshot(publication.id, null)
            null
        } catch (e: Exception) {
            retryAt(publication, clock.now() + 15.minutes)
        }
    }

    /**
     * Platform retention curves lag two to three days (YouTube Analytics): read one at D+3, D+7 and
     * weekly. A failure there never costs the metrics reading.
     */
    private suspend fun captureRetention(publication: Publication) {
        val capture = captureRetentionUseCase ?: return
        try {
            capture(publication.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The next checkpoint tries again.
        }
    }

    private suspend fun capture(publication: Publication, checkpoint: String?): MetricSnapshot {
        val session = platformSessions.open(publication.accountId, Capability.METRICS)
        val values = session.adapter.fetchMetrics(session.account, session.tokens, publication)
        val now = clock.now()
        return metricSnapshotsRepository.create(
            publicationId = publication.id,
            capturedAt = now,
            ageMinutes = publication.publishedAt?.let { (now - it).inWholeMinutes },
            checkpoint = checkpoint,
            values = values,
        )
    }

    /**
     * The next reading: the next checkpoint still ahead, or the regular refresh when it comes first
     * (always, once past the checkpoints). [Publication.snapshotCount] keeps the index of the next
     * checkpoint, so a refresh never skips one.
     */
    private suspend fun scheduleNext(publication: Publication) {
        val publishedAt = publication.publishedAt ?: return publicationsRepository.setNextSnapshot(publication.id, null)
        val maxAge = runtimeSettings.int(Setting.METRICS_MAX_AGE_DAYS)
        val now = clock.now()
        var index = publication.snapshotCount
        var next = SnapshotSchedule.dueAt(publishedAt, index, maxAge)
        while (next != null && next <= now) {
            index++
            next = SnapshotSchedule.dueAt(publishedAt, index, maxAge)
        }
        val refresh = now + runtimeSettings.int(Setting.METRICS_REFRESH_HOURS).coerceAtLeast(1).hours
        publicationsRepository.setNextSnapshot(publication.id, if (next == null || refresh < next) refresh else next, snapshotCount = index)
    }

    private suspend fun retryAt(publication: Publication, at: kotlin.time.Instant): MetricSnapshot? {
        publicationsRepository.setNextSnapshot(publication.id, at)
        return null
    }

    companion object {
        private val RETENTION_CHECKPOINTS = setOf("D3", "D7")
    }

}
