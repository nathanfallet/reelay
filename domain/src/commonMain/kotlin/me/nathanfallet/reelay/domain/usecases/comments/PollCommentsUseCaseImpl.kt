package me.nathanfallet.reelay.domain.usecases.comments

import kotlinx.coroutines.CancellationException
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.comments.*
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.repositories.*
import me.nathanfallet.reelay.domain.services.CommentResponder
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import me.nathanfallet.reelay.domain.services.platforms.PlatformSession
import me.nathanfallet.reelay.domain.services.platforms.PlatformSessions
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class PollCommentsUseCaseImpl(
    private val publicationsRepository: PublicationsRepository,
    private val commentsRepository: CommentsRepository,
    private val commentRepliesRepository: CommentRepliesRepository,
    private val commentTriggersRepository: CommentTriggersRepository,
    private val accountsRepository: AccountsRepository,
    private val platformSessions: PlatformSessions,
    private val commentResponder: CommentResponder,
    private val runtimeSettings: RuntimeSettings,
    private val clock: Clock = Clock.System,
) : PollCommentsUseCase {

    private val ingestor = CommentIngestor(
        commentsRepository, commentRepliesRepository, commentTriggersRepository, commentResponder, clock,
    )

    override suspend fun invoke(publicationId: Long): CommentsPollResult {
        val publication = publicationsRepository.get(publicationId) ?: return CommentsPollResult(0, "Publication not found.")
        if (publication.state != PublicationState.PUBLISHED || publication.remoteId == null) {
            publicationsRepository.setNextCommentsPoll(publication.id, null)
            return CommentsPollResult(0, "The publication is not live.")
        }
        val now = clock.now()
        return try {
            val session = platformSessions.open(publication.accountId, Capability.READ_COMMENTS)
            val remote = session.adapter.fetchComments(session.account, session.tokens, publication)
            val fresh = ingestor.ingest(publication, session, remote)
            publicationsRepository.recordCommentsPoll(publication.id, now, null, nextPoll(publication))
            CommentsPollResult(fresh.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: PlatformException.RateLimited) {
            failed(publication, e, now + e.retryAfter)
        } catch (e: PlatformException.AuthExpired) {
            accountsRepository.updateStatus(publication.accountId, AccountStatus.NEEDS_REAUTH, e.message)
            failed(publication, e, now + 6.hours)
        } catch (e: PlatformException.Unsupported) {
            // The platform can't give comments at all: there is nothing to retry.
            failed(publication, e, null)
        } catch (e: PlatformException) {
            // Refused or transient (a permission, a media the platform no longer finds, an outage):
            // read again later rather than giving up for good, until the publication is too old.
            failed(publication, e, nextPoll(publication, retry = true))
        } catch (e: Exception) {
            // Unexpected: keep the reason and the schedule, then let the job log it and retry.
            publicationsRepository.recordCommentsPoll(
                publication.id, now, e.message ?: e::class.simpleName.orEmpty(), nextPoll(publication),
            )
            throw e
        }
    }

    private suspend fun failed(publication: Publication, e: PlatformException, next: Instant?): CommentsPollResult {
        val message = e.message ?: e::class.simpleName.orEmpty()
        publicationsRepository.recordCommentsPoll(publication.id, clock.now(), message, next)
        return CommentsPollResult(0, message)
    }

    private suspend fun interval() = runtimeSettings.int(Setting.COMMENTS_POLL_MINUTES).coerceAtLeast(1).minutes

    private suspend fun nextPoll(publication: Publication, retry: Boolean = false): Instant? {
        val now = clock.now()
        val age = now - (publication.publishedAt ?: now)
        if (age > runtimeSettings.int(Setting.COMMENTS_MAX_AGE_DAYS).days) return null
        if (retry) return now + 1.hours
        return now + interval() * if (age < 2.days) 1 else 6
    }

    companion object {
        val PRIVATE_REPLY_WINDOW = CommentIngestor.PRIVATE_REPLY_WINDOW
    }

}
