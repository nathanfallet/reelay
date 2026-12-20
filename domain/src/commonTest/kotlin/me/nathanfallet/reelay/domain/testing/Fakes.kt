package me.nathanfallet.reelay.domain.testing

import me.nathanfallet.reelay.domain.models.metrics.RetentionCurve
import me.nathanfallet.reelay.domain.models.metrics.RetentionPoint
import me.nathanfallet.reelay.domain.models.metrics.RetentionSource
import me.nathanfallet.reelay.domain.models.accounts.*
import me.nathanfallet.reelay.domain.models.alerts.Alert
import me.nathanfallet.reelay.domain.models.alerts.AlertKind
import me.nathanfallet.reelay.domain.models.alerts.AlertPayload
import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.models.media.MediaAssetPayload
import me.nathanfallet.reelay.domain.models.media.MediaKind
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.posts.Post
import me.nathanfallet.reelay.domain.models.posts.PostPayload
import me.nathanfallet.reelay.domain.models.publications.*
import me.nathanfallet.reelay.domain.repositories.*
import me.nathanfallet.reelay.domain.services.JobQueue
import me.nathanfallet.reelay.domain.services.MediaLinks
import me.nathanfallet.reelay.domain.services.platforms.PlatformAdapter
import me.nathanfallet.reelay.domain.services.platforms.RemotePublication
import me.nathanfallet.reelay.domain.services.platforms.ResolvedPublication
import me.nathanfallet.reelay.domain.models.comments.*
import me.nathanfallet.reelay.domain.models.watch.*
import me.nathanfallet.reelay.domain.models.metrics.MetricSnapshot
import me.nathanfallet.reelay.domain.models.metrics.MetricValues
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

/** A clock the test moves by hand. */
class TestClock(var now: Instant = Instant.parse("2026-12-01T10:00:00Z")) : Clock {
    override fun now(): Instant = now
    fun advance(by: Duration) {
        now += by
    }
}

class FakeAccountsRepository(private val clock: Clock) : AccountsRepository {
    val accounts = mutableMapOf<Long, Account>()
    val tokens = mutableMapOf<Long, AccountTokens>()
    private var nextId = 1L

    fun add(
        platform: Platform = Platform.INSTAGRAM,
        username: String = "creator${nextId}",
        status: AccountStatus = AccountStatus.CONNECTED,
        maxPostsPerDay: Int? = null,
        minGapMinutes: Int? = null,
    ): Account {
        val now = clock.now()
        val account = Account(
            nextId++, platform, "remote-$nextId", username, null, null, status, null,
            maxPostsPerDay, minGapMinutes, null, null, now, now,
        )
        accounts[account.id] = account
        tokens[account.id] = AccountTokens("token-${account.id}")
        return account
    }

    override suspend fun list() = accounts.values.toList()
    override suspend fun get(id: Long) = accounts[id]
    override suspend fun getByRemoteId(platform: Platform, remoteId: String) =
        accounts.values.firstOrNull { it.platform == platform && it.remoteId == remoteId }

    override suspend fun upsertConnected(platform: Platform, connected: ConnectedAccount, nextTokenRefreshAt: Instant?): Account {
        val now = clock.now()
        val existing = getByRemoteId(platform, connected.remoteId)
        val account = (existing ?: Account(
            nextId++, platform, connected.remoteId, connected.username, null, null, AccountStatus.CONNECTED, null,
            null, null, null, null, now, now,
        )).copy(
            username = connected.username,
            displayName = connected.displayName,
            profilePictureUrl = connected.profilePictureUrl,
            status = AccountStatus.CONNECTED,
            statusMessage = null,
            tokenExpiresAt = connected.tokens.accessTokenExpiresAt,
            nextTokenRefreshAt = nextTokenRefreshAt,
            updatedAt = now,
        )
        accounts[account.id] = account
        tokens[account.id] = connected.tokens
        return account
    }

    override suspend fun getTokens(id: Long) = tokens[id]
    override suspend fun updateTokens(id: Long, tokens: AccountTokens, nextTokenRefreshAt: Instant?) {
        this.tokens[id] = tokens
        accounts[id] = accounts.getValue(id).copy(tokenExpiresAt = tokens.accessTokenExpiresAt, nextTokenRefreshAt = nextTokenRefreshAt)
    }

    override suspend fun updateStatus(id: Long, status: AccountStatus, message: String?) {
        accounts[id] = accounts.getValue(id).copy(status = status, statusMessage = message)
    }

    override suspend fun updateCadence(id: Long, maxPostsPerDay: Int?, minGapMinutes: Int?): Account? {
        val account = accounts[id] ?: return null
        return account.copy(maxPostsPerDay = maxPostsPerDay, minGapMinutes = minGapMinutes).also { accounts[id] = it }
    }

    override suspend fun listDueForTokenRefresh(now: Instant) = accounts.values.filter {
        it.status == AccountStatus.CONNECTED && it.nextTokenRefreshAt != null && it.nextTokenRefreshAt <= now
    }

    override suspend fun setNextTokenRefresh(id: Long, at: Instant?) {
        accounts[id] = accounts.getValue(id).copy(nextTokenRefreshAt = at)
    }

    val lastImports = mutableMapOf<Long, Instant>()
    val nextImports = mutableMapOf<Long, Instant>()
    val importErrors = mutableMapOf<Long, String>()
    override suspend fun listDueForImport(now: Instant) = accounts.values.filter {
        it.status == AccountStatus.CONNECTED && (nextImports[it.id]?.let { next -> next <= now } ?: true)
    }
    override suspend fun lastImportAt(id: Long) = lastImports[id]
    override suspend fun setNextImport(id: Long, at: Instant) {
        nextImports[id] = at
    }
    override suspend fun markImported(id: Long, at: Instant, next: Instant) {
        lastImports[id] = at
        nextImports[id] = next
        importErrors.remove(id)
    }
    override suspend fun markImportFailed(id: Long, error: String, next: Instant?) {
        importErrors[id] = error
        if (next != null) nextImports[id] = next
    }

    override suspend fun listDueForStats(now: Instant) = accounts.values.filter {
        it.status == AccountStatus.CONNECTED && (it.nextStatsAt?.let { next -> next <= now } ?: true)
    }
    override suspend fun setNextStats(id: Long, at: Instant) {
        accounts[id] = accounts.getValue(id).copy(nextStatsAt = at)
    }

    override suspend fun delete(id: Long) = accounts.remove(id) != null
}

class FakeAccountSnapshotsRepository : AccountSnapshotsRepository {
    val snapshots = mutableListOf<AccountSnapshot>()

    override suspend fun create(accountId: Long, capturedAt: Instant, stats: AccountStats) =
        AccountSnapshot(snapshots.size + 1L, accountId, capturedAt, stats).also { snapshots += it }

    override suspend fun listByAccount(accountId: Long, since: Instant?) =
        snapshots.filter { it.accountId == accountId && (since == null || it.capturedAt >= since) }.sortedBy { it.capturedAt }

    override suspend fun latestByAccounts(accountIds: Collection<Long>) =
        snapshots.filter { it.accountId in accountIds }.groupBy { it.accountId }.mapValues { (_, list) -> list.maxBy { it.capturedAt } }
}

class FakeMediaAssetsRepository(private val clock: Clock) : MediaAssetsRepository {
    val assets = mutableMapOf<Long, MediaAsset>()
    private var nextId = 1L

    fun video(durationSeconds: Double = 20.0) = add(MediaKind.VIDEO, "video/mp4", durationSeconds)
    fun image() = add(MediaKind.IMAGE, "image/jpeg", null)

    private fun add(kind: MediaKind, type: String, duration: Double?): MediaAsset {
        val id = nextId++
        val asset = MediaAsset(id, kind, "file$id", type, 100, "sha$id", duration, 1080, 1920, "key$id", clock.now())
        assets[id] = asset
        return asset
    }

    override suspend fun list(limit: Long, offset: Long) = assets.values.toList()
    override suspend fun get(id: Long) = assets[id]
    override suspend fun getAll(ids: Collection<Long>) = ids.mapNotNull { assets[it] }
    override suspend fun getBySha256(sha256: String) = assets.values.firstOrNull { it.sha256 == sha256 }
    override suspend fun create(payload: MediaAssetPayload): MediaAsset {
        val id = nextId++
        return MediaAsset(
            id, payload.kind, payload.fileName, payload.contentType, payload.sizeBytes, payload.sha256,
            payload.durationSeconds, payload.width, payload.height, payload.storageKey, clock.now(),
        ).also { assets[id] = it }
    }

    override suspend fun delete(id: Long) = assets.remove(id) != null
}

class FakePostsRepository(private val clock: Clock) : PostsRepository {
    val posts = mutableMapOf<Long, Post>()
    private var nextId = 1L

    private fun Post.with(payload: PostPayload) = copy(
        title = payload.title,
        caption = payload.caption,
        hashtags = payload.hashtags,
        mediaIds = payload.mediaIds,
        coverMediaId = payload.coverMediaId,
        thumbOffsetMs = payload.thumbOffsetMs,
        options = payload.options,
        scheduledAt = payload.scheduledAt,
        updatedAt = clock.now(),
    )

    override suspend fun list(limit: Long, offset: Long) =
        posts.values.sortedByDescending { it.id }.drop(offset.toInt()).take(limit.toInt())

    override suspend fun get(id: Long) = posts[id]
    override suspend fun getAll(ids: Collection<Long>) = ids.mapNotNull { posts[it] }
    override suspend fun create(payload: PostPayload, createdAt: Instant?): Post {
        val now = clock.now()
        val post = Post(nextId++, null, "", emptyList(), emptyList(), null, null, payload.options, null, createdAt ?: now, now).with(payload)
        posts[post.id] = post
        return post
    }

    override suspend fun update(id: Long, payload: PostPayload): Post? =
        posts[id]?.with(payload)?.also { posts[id] = it }

    override suspend fun delete(id: Long) = posts.remove(id) != null
    override suspend fun isMediaUsed(mediaId: Long) =
        posts.values.any { mediaId in it.mediaIds || it.coverMediaId == mediaId }
}

class FakePublicationsRepository(private val clock: Clock) : PublicationsRepository {
    val publications = mutableMapOf<Long, Publication>()
    private var nextId = 1L

    private val Publication.effectiveAt get() = publishedAt ?: scheduledAt

    override suspend fun get(id: Long) = publications[id]
    override suspend fun listByPost(postId: Long) = publications.values.filter { it.postId == postId }.sortedBy { it.id }
    override suspend fun listByPosts(postIds: Collection<Long>) = publications.values.filter { it.postId in postIds }
    override suspend fun listForAccountBetween(accountId: Long, from: Instant, to: Instant, states: Set<PublicationState>) =
        publications.values.filter { it.accountId == accountId && it.state in states && it.effectiveAt in from..to }

    override suspend fun remoteIds(accountId: Long) =
        publications.values.filter { it.accountId == accountId }.mapNotNull { it.remoteId }.toSet()

    override suspend fun listPublishedByAccount(accountId: Long, limit: Int) =
        publications.values.filter { it.accountId == accountId && it.state == PublicationState.PUBLISHED }
            .sortedByDescending { it.publishedAt }.take(limit)

    override suspend fun listByStates(states: Set<PublicationState>, accountId: Long?, limit: Int) =
        publications.values.filter { it.state in states && (accountId == null || it.accountId == accountId) }
            .sortedBy { it.scheduledAt }.take(limit)

    override suspend fun listPublished(accountId: Long?, platform: Platform?, limit: Int, offset: Int) =
        publications.values.filter {
            it.state == PublicationState.PUBLISHED && (accountId == null || it.accountId == accountId) &&
                (platform == null || it.platform == platform)
        }.sortedByDescending { it.publishedAt }.drop(offset).take(limit)

    override suspend fun create(
        postId: Long, accountId: Long, platform: Platform, method: PublicationMethod, state: PublicationState, scheduledAt: Instant,
    ): Publication {
        val now = clock.now()
        val publication = Publication(
            nextId++, postId, accountId, platform, method, state, scheduledAt, null, null, null, null, 0, null, null,
            0, null, null, now, now,
        )
        publications[publication.id] = publication
        return publication
    }

    override suspend fun update(publication: Publication): Publication {
        publications[publication.id] = publication
        return publication
    }

    override suspend fun transition(id: Long, from: Set<PublicationState>, to: PublicationState, updatedAt: Instant): Boolean {
        val publication = publications[id] ?: return false
        if (publication.state !in from) return false
        publications[id] = publication.copy(state = to, updatedAt = updatedAt)
        return true
    }

    override suspend fun setNextAttempt(id: Long, at: Instant?) {
        publications[id] = publications.getValue(id).copy(nextAttemptAt = at)
    }

    override suspend fun listDueForPublishing(now: Instant, limit: Int) = publications.values.filter {
        (it.state == PublicationState.SCHEDULED && it.scheduledAt <= now) ||
            (it.state in setOf(PublicationState.QUEUED, PublicationState.PUBLISHING, PublicationState.AWAITING_CREATOR) && it.nextAttemptAt != null && it.nextAttemptAt <= now)
    }.sortedBy { it.scheduledAt }.take(limit)

    override suspend fun listDueForSnapshot(now: Instant, limit: Int) =
        publications.values.filter { it.nextSnapshotAt != null && it.nextSnapshotAt <= now }.take(limit)

    override suspend fun listDueForComments(now: Instant, limit: Int) =
        publications.values.filter { it.nextCommentsPollAt != null && it.nextCommentsPollAt <= now }.take(limit)

    override suspend fun setNextSnapshot(id: Long, at: Instant?, snapshotCount: Int?) {
        val publication = publications.getValue(id)
        publications[id] = publication.copy(nextSnapshotAt = at, snapshotCount = snapshotCount ?: publication.snapshotCount)
    }

    override suspend fun setNextCommentsPoll(id: Long, at: Instant?) {
        publications[id] = publications.getValue(id).copy(nextCommentsPollAt = at)
    }

    override suspend fun recordCommentsPoll(id: Long, at: Instant, error: String?, next: Instant?) {
        val publication = publications.getValue(id)
        publications[id] = publication.copy(
            commentsPolledAt = if (error == null) at else publication.commentsPolledAt,
            commentsError = error,
            nextCommentsPollAt = next,
        )
    }

    override suspend fun findByRemoteId(platform: Platform, remoteId: String) =
        publications.values.filter { it.platform == platform && it.remoteId == remoteId }.maxByOrNull { it.id }
}

class FakeAlertsRepository : AlertsRepository {
    val alerts = mutableListOf<Alert>()

    override suspend fun create(payload: AlertPayload, createdAt: Instant) =
        Alert(alerts.size + 1L, payload.accountId, payload.publicationId, payload.kind, payload.message, createdAt, null)
            .also { alerts += it }

    override suspend fun list(accountId: Long?, includeAcknowledged: Boolean, limit: Int) =
        alerts.filter { (accountId == null || it.accountId == accountId) && (includeAcknowledged || it.acknowledgedAt == null) }
            .reversed().take(limit)

    override suspend fun exists(accountId: Long, publicationId: Long?, kind: AlertKind, since: Instant) =
        alerts.any { it.accountId == accountId && it.publicationId == publicationId && it.kind == kind && it.createdAt >= since }

    override suspend fun acknowledge(id: Long, at: Instant): Alert? {
        val index = alerts.indexOfFirst { it.id == id }
        if (index < 0) return null
        return alerts[index].copy(acknowledgedAt = at).also { alerts[index] = it }
    }
}

class FakeJobQueue : JobQueue {
    val published = mutableListOf<Long>()
    val snapshots = mutableListOf<Long>()
    val comments = mutableListOf<Long>()
    val tokenRefreshes = mutableListOf<Long>()

    override suspend fun enqueuePublish(publicationId: Long) {
        published += publicationId
    }

    override suspend fun enqueueSnapshot(publicationId: Long) {
        snapshots += publicationId
    }

    override suspend fun enqueueComments(publicationId: Long) {
        comments += publicationId
    }

    override suspend fun enqueueTokenRefresh(accountId: Long) {
        tokenRefreshes += accountId
    }

    val commentNotifications = mutableListOf<CommentNotification>()
    override suspend fun enqueueCommentNotification(notification: CommentNotification) {
        commentNotifications += notification
    }

    val imports = mutableListOf<Long>()
    override suspend fun enqueueImport(accountId: Long) {
        imports += accountId
    }

    val accountSnapshots = mutableListOf<Long>()
    override suspend fun enqueueAccountSnapshot(accountId: Long) {
        accountSnapshots += accountId
    }

    val watchReads = mutableListOf<Long>()
    override suspend fun enqueueWatchRead(watchedAccountId: Long) {
        watchReads += watchedAccountId
    }
}

class FakeMediaLinks : MediaLinks {
    override suspend fun publicUrl(asset: MediaAsset) = "https://reelay.example/media-files/${asset.id}"
    override fun verify(mediaId: Long, expiresAtEpochSeconds: Long, signature: String) = true
}

/**
 * A scriptable [PlatformAdapter]: declare its capabilities, queue the outcomes (or exceptions) of its
 * next publish calls, and read back what it was asked.
 */
class FakePlatformAdapter(
    override val platform: Platform = Platform.INSTAGRAM,
    override val capabilities: Set<Capability> = setOf(
        Capability.PUBLISH_VIDEO, Capability.PUBLISH_CAROUSEL, Capability.TRIAL_REEL, Capability.AI_LABEL,
        Capability.METRICS, Capability.READ_COMMENTS, Capability.REPLY_TO_COMMENT, Capability.PRIVATE_REPLY,
        Capability.IMPORT, Capability.ACCOUNT_STATS, Capability.ACCOUNT_DISCOVERY,
    ),
    override val publicationMethod: PublicationMethod = PublicationMethod.API_DIRECT,
    override val needsPublicMediaUrls: Boolean = true,
    private val problems: (Post, List<MediaAsset>) -> List<String> = { _, _ -> emptyList() },
) : PlatformAdapter {

    val publishResults = ArrayDeque<() -> PublishOutcome>()
    val publishRequests = mutableListOf<PublishRequest>()
    var metrics: (Publication) -> MetricValues = { MetricValues(views = 100) }
    var comments: (Publication) -> List<RemoteComment> = { emptyList() }
    var privateReply: (String, String) -> String = { commentId, _ -> "dm-$commentId" }
    /** The recipient a private reply reports (Instagram's `recipient_id`), by comment id. */
    var privateReplyRecipient: (String) -> String? = { null }
    var accountStats: (Account) -> AccountStats = { AccountStats(followers = 1000, following = 10, mediaCount = 50) }
    var publicReply: (String, String) -> String = { commentId, _ -> "reply-$commentId" }
    val privateReplies = mutableListOf<Pair<String, String>>()
    val publicReplies = mutableListOf<Pair<String, String>>()
    var resolved: (String) -> ResolvedPublication = { ResolvedPublication("remote-$it", "https://example.com/$it", null) }
    var retention: (Publication, Double) -> List<RetentionPoint>? = { _, _ -> null }
    var published: (Instant?) -> List<RemotePublication> = { emptyList() }
    val listedAfter = mutableListOf<Instant?>()
    var webhookSubscriptions = 0
    override suspend fun subscribeToCommentNotifications(account: Account, tokens: AccountTokens): Boolean {
        webhookSubscriptions++
        return true
    }

    override suspend fun listPublished(account: Account, tokens: AccountTokens, after: Instant?): List<RemotePublication> {
        listedAfter += after
        return published(after)
    }

    override suspend fun fetchRetention(account: Account, tokens: AccountTokens, publication: Publication, durationSeconds: Double) =
        retention(publication, durationSeconds)

    override suspend fun fetchMetrics(account: Account, tokens: AccountTokens, publication: Publication) = metrics(publication)
    override suspend fun fetchComments(account: Account, tokens: AccountTokens, publication: Publication) = comments(publication)
    override suspend fun replyToComment(account: Account, tokens: AccountTokens, commentRemoteId: String, text: String): String {
        publicReplies += commentRemoteId to text
        return publicReply(commentRemoteId, text)
    }

    override suspend fun fetchAccountStats(account: Account, tokens: AccountTokens) = accountStats(account)

    /** What a looked-up account returns, by username; a missing one is refused like a personal account. */
    val discoverable = mutableMapOf<String, DiscoveredAccount>()
    val discoveries = mutableListOf<Pair<Long, String>>()
    override suspend fun discoverAccount(account: Account, tokens: AccountTokens, username: String): DiscoveredAccount {
        discoveries += account.id to username
        return discoverable[username]
            ?: throw me.nathanfallet.reelay.domain.models.platforms.PlatformException.Rejected("@$username is not a professional account.")
    }

    override suspend fun sendPrivateReply(account: Account, tokens: AccountTokens, commentRemoteId: String, text: String): SentMessage {
        privateReplies += commentRemoteId to text
        return SentMessage(privateReply(commentRemoteId, text), privateReplyRecipient(commentRemoteId))
    }

    override suspend fun resolveManualPublication(account: Account, tokens: AccountTokens, reference: String) = resolved(reference)

    override fun validate(post: Post, media: List<MediaAsset>) = problems(post, media)
    override suspend fun isConfigured() = true
    override suspend fun authorizationRequest(redirectUri: String, state: String) =
        AuthorizationRequest("https://${platform.slug}.example/authorize?state=$state")

    override suspend fun completeAuthorization(code: String, redirectUri: String, codeVerifier: String?) =
        listOf(ConnectedAccount("remote-$code", "user-$code", null, null, AccountTokens("token-$code")))

    override suspend fun refreshTokens(account: Account, tokens: AccountTokens) = tokens.copy(accessToken = tokens.accessToken + "+")
    override fun nextTokenRefresh(tokens: AccountTokens, now: Instant): Instant? = null

    override suspend fun publish(account: Account, tokens: AccountTokens, request: PublishRequest): PublishOutcome {
        publishRequests += request
        return publishResults.removeFirst()()
    }
}

class FakeMetricSnapshotsRepository : MetricSnapshotsRepository {
    val snapshots = mutableListOf<MetricSnapshot>()

    override suspend fun create(publicationId: Long, capturedAt: Instant, ageMinutes: Long?, checkpoint: String?, values: MetricValues) =
        MetricSnapshot(snapshots.size + 1L, publicationId, capturedAt, ageMinutes, checkpoint, values).also { snapshots += it }

    override suspend fun listByPublication(publicationId: Long) =
        snapshots.filter { it.publicationId == publicationId }.sortedBy { it.capturedAt }

    override suspend fun latestByPublications(publicationIds: Collection<Long>) =
        snapshots.filter { it.publicationId in publicationIds }.groupBy { it.publicationId }
            .mapValues { (_, list) -> list.maxBy { it.capturedAt } }

    override suspend fun listByPublications(publicationIds: Collection<Long>) =
        snapshots.filter { it.publicationId in publicationIds }.groupBy { it.publicationId }
            .mapValues { (_, list) -> list.sortedBy { it.capturedAt } }
}

class FakeCommentsRepository : CommentsRepository {
    val comments = mutableListOf<Comment>()

    override suspend fun get(id: Long) = comments.firstOrNull { it.id == id }

    override suspend fun insertNew(
        publicationId: Long, accountId: Long, comments: List<RemoteComment>, fetchedAt: Instant,
        initialState: (RemoteComment) -> CommentReplyState,
    ): List<Comment> = comments.filter { remote -> this.comments.none { it.publicationId == publicationId && it.remoteId == remote.remoteId } }
        .map { remote ->
            Comment(
                this.comments.size + 1L, publicationId, accountId, remote.remoteId, remote.parentRemoteId, remote.authorRemoteId,
                remote.authorUsername, remote.text, remote.postedAt, remote.likeCount, initialState(remote), fetchedAt, fetchedAt,
            ).also { this.comments += it }
        }

    override suspend fun list(publicationId: Long?, accountId: Long?, states: Set<CommentReplyState>?, limit: Int, offset: Int) =
        comments.filter {
            (publicationId == null || it.publicationId == publicationId) && (accountId == null || it.accountId == accountId) &&
                (states == null || it.replyState in states)
        }.sortedByDescending { it.postedAt }.drop(offset).take(limit)

    override suspend fun count(states: Set<CommentReplyState>) = comments.count { it.replyState in states }.toLong()

    override suspend fun updateReplyState(id: Long, state: CommentReplyState, updatedAt: Instant): Comment? {
        val index = comments.indexOfFirst { it.id == id }
        if (index < 0) return null
        return comments[index].copy(replyState = state, updatedAt = updatedAt).also { comments[index] = it }
    }

    override suspend fun markRepliedByRemoteIds(publicationId: Long, parentRemoteIds: Collection<String>, updatedAt: Instant) {
        comments.replaceAll {
            if (it.publicationId == publicationId && it.remoteId in parentRemoteIds && it.replyState == CommentReplyState.UNANSWERED)
                it.copy(replyState = CommentReplyState.REPLIED, updatedAt = updatedAt) else it
        }
    }
}

class FakeCommentRepliesRepository : CommentRepliesRepository {
    val replies = mutableListOf<CommentReply>()

    override suspend fun create(commentId: Long, publicationId: Long, kind: ReplyKind, text: String, triggerId: Long?, createdAt: Instant) =
        CommentReply(replies.size + 1L, commentId, publicationId, kind, text, triggerId, DeliveryStatus.PENDING, null, null, createdAt)
            .also { replies += it }

    override suspend fun complete(id: Long, status: DeliveryStatus, remoteId: String?, error: String?): CommentReply? {
        val index = replies.indexOfFirst { it.id == id }
        if (index < 0) return null
        return replies[index].copy(status = status, remoteId = remoteId, error = error).also { replies[index] = it }
    }

    override suspend fun listByComment(commentId: Long) = replies.filter { it.commentId == commentId }
    override suspend fun listByComments(commentIds: Collection<Long>) = replies.filter { it.commentId in commentIds }.groupBy { it.commentId }
    override suspend fun hasPrivateReply(commentId: Long) =
        replies.any { it.commentId == commentId && it.kind == ReplyKind.PRIVATE_DM && it.status != DeliveryStatus.FAILED }

    override suspend fun list(kind: ReplyKind?, limit: Int, offset: Int) =
        replies.filter { kind == null || it.kind == kind }.reversed().drop(offset).take(limit)
}

class FakeCommentTriggersRepository(private val clock: Clock) : CommentTriggersRepository {
    val triggers = mutableListOf<CommentTrigger>()
    val deliveries = mutableListOf<TriggerDelivery>()

    override suspend fun get(id: Long) = triggers.firstOrNull { it.id == id }
    override suspend fun listByPost(postId: Long) = triggers.filter { it.postId == postId }
    override suspend fun create(payload: CommentTriggerPayload) =
        CommentTrigger(triggers.size + 1L, payload.postId, payload.keyword, payload.dmMessage, payload.publicReply, true, clock.now())
            .also { triggers += it }

    override suspend fun setActive(id: Long, active: Boolean): CommentTrigger? {
        val index = triggers.indexOfFirst { it.id == id }
        if (index < 0) return null
        return triggers[index].copy(active = active).also { triggers[index] = it }
    }

    override suspend fun delete(id: Long) = triggers.removeAll { it.id == id }

    override suspend fun reserveDelivery(
        triggerId: Long, postId: Long, publicationId: Long, commentId: Long, recipientKey: String, recipientUsername: String?,
        hasPublicReply: Boolean, createdAt: Instant,
    ): TriggerDelivery? {
        if (deliveries.any { it.postId == postId && it.recipientKey == recipientKey }) return null
        return TriggerDelivery(
            deliveries.size + 1L, triggerId, postId, publicationId, commentId, recipientKey, recipientUsername,
            DeliveryStatus.PENDING, null, if (hasPublicReply) DeliveryStatus.PENDING else null, null, createdAt, createdAt,
        ).also { deliveries += it }
    }

    override suspend fun updateDelivery(
        id: Long, dmStatus: DeliveryStatus, dmError: String?, publicReplyStatus: DeliveryStatus?, publicReplyError: String?, updatedAt: Instant,
        dmMessageId: String?, dmRecipientId: String?,
    ) {
        deliveries.replaceAll {
            if (it.id == id) it.copy(dmStatus = dmStatus, dmError = dmError, publicReplyStatus = publicReplyStatus,
                publicReplyError = publicReplyError, updatedAt = updatedAt, dmMessageId = dmMessageId, dmRecipientId = dmRecipientId) else it
        }
    }

    override suspend fun markDeliveriesSeen(recipientId: String, messageId: String?, upTo: Instant, seenAt: Instant): Int {
        var marked = 0
        deliveries.replaceAll {
            val match = it.dmStatus == DeliveryStatus.SENT && it.dmSeenAt == null && (
                (messageId != null && it.dmMessageId == messageId) ||
                    ((it.dmRecipientId == recipientId || it.recipientKey == recipientId) && it.createdAt <= upTo)
                )
            if (match) it.copy(dmSeenAt = seenAt).also { marked++ } else it
        }
        return marked
    }

    override suspend fun countSentByPublications(publicationIds: Collection<Long>) =
        deliveries.filter { it.publicationId in publicationIds && it.dmStatus == DeliveryStatus.SENT }
            .groupingBy { it.publicationId }.eachCount()

    override suspend fun summarizeDeliveries(postId: Long?): DeliverySummary {
        val scoped = deliveries.filter { postId == null || it.postId == postId }
        return DeliverySummary(
            sent = scoped.count { it.dmStatus == DeliveryStatus.SENT },
            failed = scoped.count { it.dmStatus == DeliveryStatus.FAILED },
            pending = scoped.count { it.dmStatus == DeliveryStatus.PENDING },
            seen = scoped.count { it.dmStatus == DeliveryStatus.SENT && it.dmSeenAt != null },
        )
    }

    override suspend fun listDeliveries(postId: Long?, limit: Int, offset: Int) =
        deliveries.filter { postId == null || it.postId == postId }.reversed().drop(offset).take(limit)
}

class FakeRetentionCurvesRepository : RetentionCurvesRepository {
    val curves = mutableListOf<RetentionCurve>()

    override suspend fun create(
        publicationId: Long,
        source: RetentionSource,
        durationSeconds: Double,
        points: List<RetentionPoint>,
        rawPoints: List<RetentionPoint>,
        note: String?,
        capturedAt: Instant,
    ) = RetentionCurve(curves.size + 1L, publicationId, source, durationSeconds, points, rawPoints, note, capturedAt).also { curves += it }

    override suspend fun listByPublication(publicationId: Long) =
        curves.filter { it.publicationId == publicationId }.sortedByDescending { it.capturedAt }
}

class FakeWatchedAccountsRepository : WatchedAccountsRepository {
    val accounts = mutableMapOf<Long, WatchedAccount>()
    val readings = mutableListOf<WatchedAccountReading>()
    var onDelete: (Long) -> Unit = {}
    private var nextId = 1L

    override suspend fun create(platform: Platform, username: String, niche: String?, now: Instant) =
        WatchedAccount(nextId++, platform, username, niche, null, now, null, null, null).also { accounts[it.id] = it }
    override suspend fun get(id: Long) = accounts[id]
    override suspend fun getByUsername(platform: Platform, username: String) =
        accounts.values.firstOrNull { it.platform == platform && it.username == username }
    override suspend fun list() = accounts.values.sortedBy { it.username }
    override suspend fun setNiche(id: Long, niche: String?) {
        accounts[id] = accounts.getValue(id).copy(niche = niche)
    }
    override suspend fun delete(id: Long): Boolean {
        readings.removeAll { it.watchedAccountId == id }
        onDelete(id)
        return accounts.remove(id) != null
    }
    override suspend fun listDue(now: Instant, limit: Int) =
        accounts.values.filter { it.nextReadAt?.let { next -> next <= now } ?: true }.take(limit)
    override suspend fun setNextRead(id: Long, at: Instant) {
        accounts[id] = accounts.getValue(id).copy(nextReadAt = at)
    }
    override suspend fun recordRead(id: Long, at: Instant, name: String?, error: String?, next: Instant) {
        val account = accounts.getValue(id)
        accounts[id] = if (error == null) account.copy(name = name ?: account.name, lastReadAt = at, lastError = null, nextReadAt = next)
        else account.copy(lastError = error, nextReadAt = next)
    }
    override suspend fun addReading(id: Long, capturedAt: Instant, followers: Long?, mediaCount: Long?) =
        WatchedAccountReading(readings.size + 1L, id, capturedAt, followers, mediaCount).also { readings += it }
    override suspend fun listReadings(id: Long, since: Instant?) =
        readings.filter { it.watchedAccountId == id && (since == null || it.capturedAt >= since) }.sortedBy { it.capturedAt }
    override suspend fun listReadingsByAccounts(ids: Collection<Long>, since: Instant?) =
        ids.associateWith { listReadings(it, since) }.filterValues { it.isNotEmpty() }
}

class FakeWatchedVideosRepository : WatchedVideosRepository {
    val videos = mutableMapOf<Long, WatchedVideo>()
    val readings = mutableListOf<WatchedVideoReading>()
    private var nextId = 1L

    override suspend fun upsert(watchedAccountId: Long, media: DiscoveredMedia, shortcode: String?, now: Instant): WatchedVideo {
        val existing = videos.values.firstOrNull { it.watchedAccountId == watchedAccountId && it.remoteId == media.remoteId }
        val video = existing?.copy(caption = media.caption, permalink = media.permalink ?: existing.permalink)
            ?: WatchedVideo(nextId++, watchedAccountId, media.remoteId, shortcode, media.permalink, media.mediaType, media.caption, media.publishedAt, now)
        videos[video.id] = video
        return video
    }
    override suspend fun addReading(videoId: Long, capturedAt: Instant, views: Long?, likes: Long?, comments: Long?) =
        WatchedVideoReading(readings.size + 1L, videoId, capturedAt, views, likes, comments).also { readings += it }
    override suspend fun listByAccounts(watchedAccountIds: Collection<Long>) =
        videos.values.filter { it.watchedAccountId in watchedAccountIds }
    override suspend fun listReadings(videoIds: Collection<Long>) =
        readings.filter { it.videoId in videoIds }.sortedBy { it.capturedAt }.groupBy { it.videoId }
    override suspend fun get(id: Long) = videos[id]
    override suspend fun findByShortcode(shortcode: String) = videos.values.firstOrNull { it.shortcode == shortcode }
    override suspend fun findByRemoteId(remoteId: String) = videos.values.firstOrNull { it.remoteId == remoteId }

    fun deleteAccount(watchedAccountId: Long) {
        val ids = videos.values.filter { it.watchedAccountId == watchedAccountId }.map { it.id }.toSet()
        readings.removeAll { it.videoId in ids }
        ids.forEach { videos.remove(it) }
    }
}
