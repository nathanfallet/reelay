package me.nathanfallet.reelay.domain.usecases.metrics

import me.nathanfallet.reelay.domain.models.media.MediaKind
import me.nathanfallet.reelay.domain.models.metrics.RetentionCurve
import me.nathanfallet.reelay.domain.models.metrics.RetentionSource
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.repositories.MediaAssetsRepository
import me.nathanfallet.reelay.domain.repositories.PostsRepository
import me.nathanfallet.reelay.domain.repositories.PublicationsRepository
import me.nathanfallet.reelay.domain.repositories.RetentionCurvesRepository
import me.nathanfallet.reelay.domain.services.RetentionResampler
import me.nathanfallet.reelay.domain.services.platforms.PlatformAdapters
import me.nathanfallet.reelay.domain.services.platforms.PlatformSessions
import kotlin.time.Clock

/** The video length of a publication's post, from its first video. */
internal suspend fun videoDuration(
    publication: Publication,
    postsRepository: PostsRepository,
    mediaAssetsRepository: MediaAssetsRepository,
): Double? {
    val post = postsRepository.get(publication.postId) ?: return null
    return mediaAssetsRepository.getAll(post.mediaIds).firstOrNull { it.kind == MediaKind.VIDEO }?.durationSeconds
}

class ListRetentionCurvesUseCaseImpl(
    private val retentionCurvesRepository: RetentionCurvesRepository,
) : ListRetentionCurvesUseCase {
    override suspend fun invoke(publicationId: Long) = retentionCurvesRepository.listByPublication(publicationId)
}

class CaptureRetentionUseCaseImpl(
    private val publicationsRepository: PublicationsRepository,
    private val postsRepository: PostsRepository,
    private val mediaAssetsRepository: MediaAssetsRepository,
    private val retentionCurvesRepository: RetentionCurvesRepository,
    private val platformAdapters: PlatformAdapters,
    private val platformSessions: PlatformSessions,
    private val clock: Clock = Clock.System,
) : CaptureRetentionUseCase {

    override suspend fun invoke(publicationId: Long): RetentionCurve? {
        val publication = publicationsRepository.get(publicationId) ?: return null
        if (publication.state != PublicationState.PUBLISHED || publication.remoteId == null) return null
        if (!platformAdapters.supports(publication.platform, Capability.RETENTION_CURVE)) return null
        val duration = videoDuration(publication, postsRepository, mediaAssetsRepository) ?: return null
        val session = platformSessions.open(publication.accountId, Capability.RETENTION_CURVE)
        val raw = session.adapter.fetchRetention(session.account, session.tokens, publication, duration)
            ?.takeIf { it.size >= 2 } ?: return null
        return retentionCurvesRepository.create(
            publicationId = publication.id,
            source = RetentionSource.API,
            durationSeconds = duration,
            points = RetentionResampler.resample(raw, duration),
            rawPoints = raw,
            note = null,
            capturedAt = clock.now(),
        )
    }

}
