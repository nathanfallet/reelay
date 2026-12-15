package me.nathanfallet.reelay.domain.repositories

import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.models.publications.PublicationMethod
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import kotlin.time.Instant

/** Reads and writes the publications (a post on one account). */
interface PublicationsRepository {

    suspend fun get(id: Long): Publication?

    suspend fun listByPost(postId: Long): List<Publication>

    suspend fun listByPosts(postIds: Collection<Long>): List<Publication>

    /** An account's publications in [states] whose effective time (live time, else scheduled time) is within [from, to]. */
    suspend fun listForAccountBetween(
        accountId: Long,
        from: Instant,
        to: Instant,
        states: Set<PublicationState>,
    ): List<Publication>

    /** The remote ids of every publication of an account (to recognize the posts it already knows). */
    suspend fun remoteIds(accountId: Long): Set<String>

    /** An account's live publications, newest first. */
    suspend fun listPublishedByAccount(accountId: Long, limit: Int): List<Publication>

    /** Publications in [states], soonest first, optionally for one account. */
    suspend fun listByStates(states: Set<PublicationState>, accountId: Long? = null, limit: Int = 100): List<Publication>

    /** Live publications, newest first, optionally for one account or platform. */
    suspend fun listPublished(accountId: Long?, platform: Platform?, limit: Int, offset: Int): List<Publication>

    suspend fun create(
        postId: Long,
        accountId: Long,
        platform: Platform,
        method: PublicationMethod,
        state: PublicationState,
        scheduledAt: Instant,
    ): Publication

    /** Saves every mutable field of [publication] (state, ids, error, attempts, schedule…). */
    suspend fun update(publication: Publication): Publication

    /**
     * Atomically moves a publication from [from] to [to]. False when it was not in [from] any more —
     * someone else got it first (a cancel, another worker).
     */
    suspend fun transition(id: Long, from: Set<PublicationState>, to: PublicationState, updatedAt: Instant): Boolean

    /** Sets when the worker may next pick the publication up (a lease against double processing). */
    suspend fun setNextAttempt(id: Long, at: Instant?)

    /**
     * Publications the worker should pick up at [now]: scheduled ones whose time has come, and queued or
     * publishing ones whose [Publication.nextAttemptAt] has passed (a resume, or a job that was lost).
     */
    suspend fun listDueForPublishing(now: Instant, limit: Int): List<Publication>

    /** Publications whose next metric snapshot is due at [now]. */
    suspend fun listDueForSnapshot(now: Instant, limit: Int): List<Publication>

    /** Publications whose next comment poll is due at [now]. */
    suspend fun listDueForComments(now: Instant, limit: Int): List<Publication>

    suspend fun setNextSnapshot(id: Long, at: Instant?, snapshotCount: Int? = null)

    suspend fun setNextCommentsPoll(id: Long, at: Instant?)

    /** Records a comments read: [error] null when it worked (then [at] is the last success), and the next one. */
    suspend fun recordCommentsPoll(id: Long, at: Instant, error: String?, next: Instant?)

    /** The publication a platform knows as [remoteId] (a media id), if reelay has it. */
    suspend fun findByRemoteId(platform: Platform, remoteId: String): Publication?

}
