package me.nathanfallet.reelay.infrastructure.database.repositories

import kotlinx.coroutines.test.runTest
import me.nathanfallet.reelay.domain.models.accounts.AccountStats
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.accounts.AccountTokens
import me.nathanfallet.reelay.domain.models.accounts.ConnectedAccount
import me.nathanfallet.reelay.domain.models.comments.CommentReplyState
import me.nathanfallet.reelay.domain.models.comments.CommentTriggerPayload
import me.nathanfallet.reelay.domain.models.comments.DeliveryStatus
import me.nathanfallet.reelay.domain.models.comments.DeliverySummary
import me.nathanfallet.reelay.domain.models.comments.RemoteComment
import me.nathanfallet.reelay.domain.models.media.MediaAssetPayload
import me.nathanfallet.reelay.domain.models.media.MediaKind
import me.nathanfallet.reelay.domain.models.metrics.MetricValues
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.posts.PostOptions
import me.nathanfallet.reelay.domain.models.posts.PostPayload
import me.nathanfallet.reelay.domain.models.posts.TrialReelStrategy
import me.nathanfallet.reelay.domain.models.publications.PublicationMethod
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.models.watch.DiscoveredMedia
import me.nathanfallet.reelay.infrastructure.database.TransactionManager
import me.nathanfallet.reelay.infrastructure.database.migratedH2
import me.nathanfallet.reelay.infrastructure.database.migratedMySQL
import me.nathanfallet.reelay.infrastructure.database.tables.Accounts
import me.nathanfallet.reelay.infrastructure.secrets.SecretCipher
import org.jetbrains.exposed.v1.jdbc.selectAll
import kotlin.test.*
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** The repositories of the normalized model, on a migrated database: H2 and a real MySQL below. */
abstract class DomainRepositoriesContract(private val transactionManager: TransactionManager) {
    private val cipher = SecretCipher(ByteArray(32) { 9 })
    private val accounts = AccountsDatabaseRepository(transactionManager, cipher)
    private val media = MediaAssetsDatabaseRepository(transactionManager)
    private val posts = PostsDatabaseRepository(transactionManager)
    private val publications = PublicationsDatabaseRepository(transactionManager)
    private val snapshots = MetricSnapshotsDatabaseRepository(transactionManager)
    private val comments = CommentsDatabaseRepository(transactionManager)
    private val triggers = CommentTriggersDatabaseRepository(transactionManager)
    private val watched = WatchedAccountsDatabaseRepository(transactionManager)
    private val watchedVideos = WatchedVideosDatabaseRepository(transactionManager)

    private val t0 = Instant.parse("2026-12-01T10:00:00Z")
    private val tokens = AccountTokens("secret-access-token", accessTokenExpiresAt = t0 + 1440.hours)

    private suspend fun account() = accounts.upsertConnected(
        Platform.INSTAGRAM,
        ConnectedAccount("1784", "example_creator", "Example Creator", null, tokens),
        nextTokenRefreshAt = t0 + 168.hours,
    )

    private suspend fun asset(sha: String) = media.create(
        MediaAssetPayload(MediaKind.VIDEO, "$sha.mp4", "video/mp4", 10, sha, 12.5, 1080, 1920, "k/$sha")
    )

    @Test
    fun `tokens are sealed at rest and reconnecting never duplicates an account`() = runTest {
        val first = account()
        accounts.updateStatus(first.id, AccountStatus.NEEDS_REAUTH, "expired")
        val again = account()

        assertEquals(first.id, again.id)
        assertEquals(AccountStatus.CONNECTED, again.status)
        assertEquals(tokens, accounts.getTokens(first.id))
        val raw = transactionManager.transaction { Accounts.selectAll().single()[Accounts.tokens]!! }
        assertFalse(raw.contains("secret-access-token"))
    }

    @Test
    fun `a post keeps its media order and options, and media in use is known`() = runTest {
        val a = asset("a")
        val b = asset("b")
        val unused = asset("c")
        val post = posts.create(
            PostPayload(
                caption = "Hello", hashtags = listOf("one", "#two"), mediaIds = listOf(b.id, a.id),
                options = PostOptions(aiGenerated = true, trialReel = TrialReelStrategy.MANUAL),
            )
        )

        val read = posts.get(post.id)!!
        assertEquals(listOf(b.id, a.id), read.mediaIds)
        assertEquals(TrialReelStrategy.MANUAL, read.options.trialReel)
        assertEquals("Hello\n\n#one #two", read.fullCaption)
        assertTrue(posts.isMediaUsed(a.id))
        assertFalse(posts.isMediaUsed(unused.id))

        val updated = posts.update(post.id, PostPayload(caption = "Bye", mediaIds = listOf(a.id)))!!
        assertEquals(listOf(a.id), updated.mediaIds)
        assertFalse(posts.isMediaUsed(b.id))
    }

    @Test
    fun `publications are found by effective time, transitioned once, and listed when due`() = runTest {
        val account = account()
        val post = posts.create(PostPayload(caption = "x", mediaIds = listOf(asset("d").id)))
        val p1 = publications.create(post.id, account.id, Platform.INSTAGRAM, PublicationMethod.API_DIRECT, PublicationState.SCHEDULED, t0)
        val p2 = publications.create(post.id, account.id, Platform.INSTAGRAM, PublicationMethod.API_DIRECT, PublicationState.SCHEDULED, t0 + 5.hours)
        // Published later than planned: its live time counts, not its schedule.
        publications.update(p2.copy(state = PublicationState.PUBLISHED, publishedAt = t0 + 30.hours))

        val window = publications.listForAccountBetween(
            account.id, t0 - 1.hours, t0 + 10.hours, setOf(PublicationState.SCHEDULED, PublicationState.PUBLISHED),
        )
        assertEquals(listOf(p1.id), window.map { it.id })

        assertEquals(listOf(p1.id), publications.listDueForPublishing(t0 + 1.minutes, 10).map { it.id })
        assertTrue(publications.transition(p1.id, setOf(PublicationState.SCHEDULED), PublicationState.QUEUED, t0))
        assertFalse(publications.transition(p1.id, setOf(PublicationState.SCHEDULED), PublicationState.QUEUED, t0))
        assertTrue(publications.listDueForPublishing(t0 + 1.minutes, 10).isEmpty())

        publications.setNextSnapshot(p2.id, t0 + 31.hours, snapshotCount = 1)
        assertEquals(listOf(p2.id), publications.listDueForSnapshot(t0 + 32.hours, 10).map { it.id })
        snapshots.create(p2.id, t0 + 31.hours, 60, "H1", MetricValues(views = 5, reach = null))
        snapshots.create(p2.id, t0 + 32.hours, 120, "H2", MetricValues(views = 9))
        val latest = snapshots.latestByPublications(listOf(p2.id))[p2.id]!!
        assertEquals(9, latest.values.views)
        assertNull(snapshots.listByPublication(p2.id).first().values.reach)
        val byPublication = snapshots.listByPublications(listOf(p1.id, p2.id))
        assertEquals(listOf(5L, 9L), byPublication.getValue(p2.id).map { it.values.views }, "oldest first")
        assertFalse(p1.id in byPublication, "a publication without readings is absent")
        assertTrue(snapshots.listByPublications(emptyList()).isEmpty())
    }

    @Test
    fun `comments are inserted once, and a trigger fires once per person per post`() = runTest {
        val account = account()
        val post = posts.create(PostPayload(caption = "x", mediaIds = listOf(asset("e").id)))
        val publication = publications.create(post.id, account.id, Platform.INSTAGRAM, PublicationMethod.API_DIRECT, PublicationState.PUBLISHED, t0)
        val remote = RemoteComment("c1", null, "u1", "fan", "LINK please", t0, null)

        val inserted = comments.insertNew(publication.id, account.id, listOf(remote), t0) { CommentReplyState.UNANSWERED }
        val again = comments.insertNew(publication.id, account.id, listOf(remote), t0) { CommentReplyState.UNANSWERED }
        assertEquals(1, inserted.size)
        assertTrue(again.isEmpty())
        assertEquals(1L, comments.count(setOf(CommentReplyState.UNANSWERED)))

        val trigger = triggers.create(CommentTriggerPayload(post.id, "link", "Here it is"))
        val first = triggers.reserveDelivery(trigger.id, post.id, publication.id, inserted.single().id, "u1", "fan", false, t0)
        val second = triggers.reserveDelivery(trigger.id, post.id, publication.id, inserted.single().id, "u1", "fan", false, t0)
        assertNotNull(first)
        assertNull(second)
        assertEquals(1, triggers.listDeliveries(post.id, 10, 0).size)
    }

    @Test
    fun `an account's readings are kept in order, and the reading is scheduled`() = runTest {
        val account = account()
        val snapshots = AccountSnapshotsDatabaseRepository(transactionManager)
        assertEquals(listOf(account.id), accounts.listDueForStats(t0).map { it.id }, "never read: due")

        snapshots.create(account.id, t0, AccountStats(followers = 1000, following = 10, mediaCount = 50))
        snapshots.create(account.id, t0 + 6.hours, AccountStats(followers = 1012, following = null, mediaCount = 51))
        accounts.setNextStats(account.id, t0 + 12.hours)

        assertTrue(accounts.listDueForStats(t0 + 7.hours).isEmpty())
        assertEquals(t0 + 12.hours, accounts.get(account.id)!!.nextStatsAt)
        assertEquals(listOf(1000L, 1012L), snapshots.listByAccount(account.id, null).map { it.stats.followers })
        assertEquals(listOf(1012L), snapshots.listByAccount(account.id, t0 + 1.hours).map { it.stats.followers })
        assertNull(snapshots.listByAccount(account.id, t0 + 1.hours).single().stats.following)
        assertEquals(t0 + 6.hours, snapshots.latestByAccounts(listOf(account.id, 999)).getValue(account.id).capturedAt)
        assertTrue(snapshots.latestByAccounts(emptyList()).isEmpty())
    }

    @Test
    fun `a watched account keeps its readings and posts, each post once, and unfollowing removes them all`() = runTest {
        val account = watched.create(Platform.INSTAGRAM, "creator.one", "fitness", t0)
        assertEquals(account, watched.getByUsername(Platform.INSTAGRAM, "creator.one"))
        assertEquals(listOf(account.id), watched.listDue(t0, 10).map { it.id }, "never read: due")

        watched.addReading(account.id, t0, 52_000, 120)
        watched.addReading(account.id, t0 + 24.hours, 52_300, null)
        watched.recordRead(account.id, t0 + 24.hours, "Creator One", null, t0 + 48.hours)
        assertTrue(watched.listDue(t0 + 30.hours, 10).isEmpty())
        watched.recordRead(account.id, t0 + 48.hours, null, "refused", t0 + 54.hours)
        val read = watched.get(account.id)!!
        assertEquals("Creator One", read.name)
        assertEquals(t0 + 24.hours, read.lastReadAt, "a failure keeps the last success")
        assertEquals("refused", read.lastError)
        assertEquals(listOf(52_300L), watched.listReadings(account.id, t0 + 1.hours).map { it.followers })

        val media = DiscoveredMedia("m1", "https://www.instagram.com/reel/AbC1/", "VIDEO", "Hit", t0 - 2.days, 5_000, 250, 12)
        val video = watchedVideos.upsert(account.id, media, "AbC1", t0)
        assertEquals(video.id, watchedVideos.upsert(account.id, media.copy(caption = "Hit, edited"), "AbC1", t0 + 24.hours).id)
        watchedVideos.addReading(video.id, t0, 5_000, 250, 12)
        watchedVideos.addReading(video.id, t0 + 24.hours, 6_000, null, 15)
        assertEquals("Hit, edited", watchedVideos.findByShortcode("AbC1")!!.caption)
        assertEquals(t0, watchedVideos.findByRemoteId("m1")!!.firstSeenAt)
        assertEquals(listOf(5_000L, 6_000L), watchedVideos.listReadings(listOf(video.id)).getValue(video.id).map { it.views })
        assertNull(watchedVideos.listReadings(listOf(video.id)).getValue(video.id).last().likes)

        assertTrue(watched.delete(account.id))
        assertNull(watchedVideos.get(video.id))
        assertTrue(watchedVideos.listReadings(listOf(video.id)).isEmpty())
    }

    @Test
    fun `a read receipt marks the DMs sent to that person, and the summary counts them`() = runTest {
        val account = account()
        val post = posts.create(PostPayload(caption = "x", mediaIds = listOf(asset("h").id)))
        val publication = publications.create(post.id, account.id, Platform.INSTAGRAM, PublicationMethod.API_DIRECT, PublicationState.PUBLISHED, t0)
        val stored = comments.insertNew(
            publication.id, account.id,
            listOf(RemoteComment("c1", null, "u1", "ana", "sauce", t0, null), RemoteComment("c2", null, "u2", "bob", "sauce", t0, null),
                RemoteComment("c3", null, "u3", "cam", "sauce", t0, null)),
            t0,
        ) { CommentReplyState.UNANSWERED }.associateBy { it.remoteId }
        val trigger = triggers.create(CommentTriggerPayload(post.id, "sauce", "Here it is"))
        fun reserve(remoteId: String, person: String) = suspend {
            triggers.reserveDelivery(trigger.id, post.id, publication.id, stored.getValue(remoteId).id, person, null, false, t0)!!
        }
        val ana = reserve("c1", "u1")()
        val bob = reserve("c2", "u2")()
        val cam = reserve("c3", "u3")()
        triggers.updateDelivery(ana.id, DeliveryStatus.SENT, null, null, null, t0, dmMessageId = "mid-1", dmRecipientId = "igsid-1")
        triggers.updateDelivery(bob.id, DeliveryStatus.SENT, null, null, null, t0, dmMessageId = "mid-2", dmRecipientId = "igsid-2")
        triggers.updateDelivery(cam.id, DeliveryStatus.FAILED, "outside the window", null, null, t0)

        val seenAt = t0 + 3.minutes
        assertEquals(1, triggers.markDeliveriesSeen("igsid-1", "mid-1", seenAt, seenAt))
        assertEquals(1, triggers.markDeliveriesSeen("igsid-2", "mid-later", seenAt, seenAt), "by person, up to the receipt")
        assertEquals(0, triggers.markDeliveriesSeen("igsid-1", "mid-1", seenAt + 1.minutes, seenAt + 1.minutes), "already seen")
        assertEquals(0, triggers.markDeliveriesSeen("u3", null, seenAt, seenAt), "a failed DM is never seen")

        val log = triggers.listDeliveries(post.id, 10, 0).associateBy { it.id }
        assertEquals(seenAt, log.getValue(ana.id).dmSeenAt)
        assertEquals("igsid-1", log.getValue(ana.id).dmRecipientId)
        assertEquals("mid-2", log.getValue(bob.id).dmMessageId)
        assertNull(log.getValue(cam.id).dmSeenAt)
        assertEquals(DeliverySummary(sent = 2, failed = 1, pending = 0, seen = 2), triggers.summarizeDeliveries(post.id))
        assertEquals(DeliverySummary(sent = 2, failed = 1, pending = 0, seen = 2), triggers.summarizeDeliveries(null))
        assertEquals(mapOf(publication.id to 2), triggers.countSentByPublications(listOf(publication.id, 999)))
        assertTrue(triggers.countSentByPublications(emptyList()).isEmpty())
    }

    @Test
    fun `a queued publication whose lease ran out is due again, and deleting a post removes its publications`() = runTest {
        val account = account()
        val post = posts.create(PostPayload(caption = "x", mediaIds = listOf(asset("f").id)))
        val publication = publications.create(post.id, account.id, Platform.INSTAGRAM, PublicationMethod.API_DIRECT, PublicationState.QUEUED, t0)

        publications.setNextAttempt(publication.id, t0 + 15.minutes)
        assertTrue(publications.listDueForPublishing(t0 + 10.minutes, 10).isEmpty())
        assertEquals(listOf(publication.id), publications.listDueForPublishing(t0 + 16.minutes, 10).map { it.id })

        assertTrue(posts.delete(post.id))
        assertNull(publications.get(publication.id))
    }


    @Test
    fun `imports are scheduled per account, and an imported post keeps its publication date`() = runTest {
        val account = account()
        assertEquals(listOf(account.id), accounts.listDueForImport(t0).map { it.id }, "never imported: due")
        assertNull(accounts.lastImportAt(account.id))

        accounts.markImported(account.id, t0, t0 + 6.hours)
        assertEquals(t0, accounts.lastImportAt(account.id))
        assertTrue(accounts.listDueForImport(t0 + 1.hours).isEmpty())
        assertEquals(listOf(account.id), accounts.listDueForImport(t0 + 6.hours).map { it.id })
        accounts.setNextImport(account.id, t0 + 7.hours)
        assertTrue(accounts.listDueForImport(t0 + 6.hours).isEmpty())
        accounts.markImportFailed(account.id, "Instagram said no 🙅", t0 + 8.hours)
        assertEquals("Instagram said no 🙅", accounts.get(account.id)!!.lastImportError)
        assertEquals(t0 + 8.hours, accounts.get(account.id)!!.nextImportAt)
        accounts.markImported(account.id, t0, t0 + 6.hours)
        assertNull(accounts.get(account.id)!!.lastImportError)
        accounts.setNextImport(account.id, t0 + 7.hours)

        val post = posts.create(PostPayload(caption = "An old reel 🥗", mediaIds = emptyList()), createdAt = t0 - 400.days)
        assertEquals(t0 - 400.days, posts.get(post.id)!!.createdAt)
        val publication = publications.create(post.id, account.id, Platform.INSTAGRAM, PublicationMethod.IMPORTED, PublicationState.PUBLISHED, t0)
        publications.update(publication.copy(remoteId = "media-1"))
        publications.create(post.id, account.id, Platform.INSTAGRAM, PublicationMethod.API_DIRECT, PublicationState.SCHEDULED, t0)
        assertEquals(setOf("media-1"), publications.remoteIds(account.id))
        assertEquals(PublicationMethod.IMPORTED, publications.get(publication.id)!!.method)
    }

    @Test
    fun `a comments read keeps its last error until a success, and a media is found by its remote id`() = runTest {
        val account = account()
        val post = posts.create(PostPayload(caption = "x", mediaIds = listOf(asset("g").id)))
        val publication = publications.create(post.id, account.id, Platform.INSTAGRAM, PublicationMethod.API_DIRECT, PublicationState.PUBLISHED, t0)
        publications.update(publication.copy(remoteId = "media-139"))

        publications.recordCommentsPoll(publication.id, t0, null, t0 + 5.minutes)
        publications.recordCommentsPoll(publication.id, t0 + 5.minutes, "Instagram refused the read 🙅", t0 + 1.hours)
        val failed = publications.get(publication.id)!!
        assertEquals(t0, failed.commentsPolledAt, "a failed read keeps the last successful one")
        assertEquals("Instagram refused the read 🙅", failed.commentsError)
        assertEquals(t0 + 1.hours, failed.nextCommentsPollAt)

        publications.recordCommentsPoll(publication.id, t0 + 1.hours, null, null)
        val recovered = publications.get(publication.id)!!
        assertEquals(t0 + 1.hours, recovered.commentsPolledAt)
        assertNull(recovered.commentsError)
        assertNull(recovered.nextCommentsPollAt)

        assertEquals(publication.id, publications.findByRemoteId(Platform.INSTAGRAM, "media-139")?.id)
        assertNull(publications.findByRemoteId(Platform.TIKTOK, "media-139"))
        assertNull(publications.findByRemoteId(Platform.INSTAGRAM, "unknown"))
    }

}

class DomainRepositoriesTest : DomainRepositoriesContract(migratedH2())

/** MySQL, where types and charsets don't always behave like H2's (skipped without Docker). */
class DomainRepositoriesOnMySQLTest : DomainRepositoriesContract(migratedMySQL())
