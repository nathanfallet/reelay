package me.nathanfallet.reelay.domain.usecases.metrics

import kotlinx.coroutines.test.runTest
import me.nathanfallet.reelay.domain.models.alerts.AlertKind
import me.nathanfallet.reelay.domain.models.metrics.MetricValues
import me.nathanfallet.reelay.domain.models.metrics.SnapshotSchedule
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.testing.PublishingFixture
import kotlin.test.*
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class MetricsUseCasesTest {

    private val f = PublishingFixture()
    private val adapter = f.adapter()

    /** Runs the scheduled readings of [publication] up to [age], as the scheduler would. */
    private suspend fun runUntil(publication: Publication, age: kotlin.time.Duration) {
        val end = publication.publishedAt!! + age
        while (true) {
            val next = f.publications.publications.getValue(publication.id).nextSnapshotAt ?: return
            if (next > end) return
            f.clock.now = next
            f.captureSnapshot(publication.id)
        }
    }

    @Test
    fun `the schedule is H1, H2, H6, H24, D3, D7, then weekly, up to the maximum age`() {
        val labels = (0 until 9).map { SnapshotSchedule.checkpoint(it).first }
        assertEquals(listOf("H1", "H2", "H6", "H24", "D3", "D7", "W2", "W3", "W4"), labels)
        assertNull(SnapshotSchedule.dueAt(f.clock.now, 20, maxAgeDays = 90))
    }

    @Test
    fun `readings are appended at each checkpoint and labelled, with daily refreshes in between`() = runTest {
        val publication = f.livePublication(f.accounts.add())

        runUntil(publication, 8.days)

        val history = f.snapshots.listByPublication(publication.id)
        val checkpoints = history.filter { it.checkpoint != null }
        assertEquals(listOf("H1", "H2", "H6", "H24", "D3", "D7"), checkpoints.map { it.checkpoint })
        assertEquals(listOf(60L, 120L, 360L, 1440L, 4320L, 10080L), checkpoints.map { it.ageMinutes })
        val refreshes = history.filter { it.checkpoint == null }
        assertEquals(listOf(2, 4, 5, 6, 8), refreshes.map { (it.ageMinutes!! / 1440).toInt() }, "every 24 h, between checkpoints")
        assertEquals(publication.publishedAt!! + 9.days, f.publications.publications.getValue(publication.id).nextSnapshotAt)
    }

    @Test
    fun `a post past every checkpoint keeps being refreshed`() = runTest {
        val publication = f.livePublication(f.accounts.add())
        f.clock.now = publication.publishedAt!! + 400.days

        f.captureSnapshot(publication.id)
        f.clock.now = f.publications.publications.getValue(publication.id).nextSnapshotAt!!
        f.captureSnapshot(publication.id)

        assertEquals(2, f.snapshots.snapshots.size)
        assertNull(f.snapshots.snapshots.last().checkpoint, "a refresh is not a checkpoint")
        assertEquals(publication.publishedAt!! + 402.days, f.publications.publications.getValue(publication.id).nextSnapshotAt)
    }

    @Test
    fun `a late reading is labelled by its real age and the schedule resumes ahead`() = runTest {
        val publication = f.livePublication(f.accounts.add())
        f.clock.now = publication.publishedAt!! + 30.hours

        f.captureSnapshot(publication.id)

        assertEquals("H24", f.snapshots.snapshots.single().checkpoint)
        // The daily refresh comes before D3.
        assertEquals(publication.publishedAt!! + 54.hours, f.publications.publications.getValue(publication.id).nextSnapshotAt)
    }

    @Test
    fun `the top ranks publications with and without views together`() = runTest {
        val account = f.accounts.add()
        val withViews = f.livePublication(account)
        val withoutViews = f.livePublication(account)
        val unread = f.livePublication(account)
        f.clock.advance(1.hours)
        adapter.metrics = { MetricValues(views = 120, reach = 80) }
        f.captureSnapshot(withViews.id)
        adapter.metrics = { MetricValues(likes = 3) }
        f.captureSnapshot(withoutViews.id)

        val top = TopPublicationsUseCaseImpl(
            f.publications, PublicationStatsAssembler(f.posts, f.accounts, f.snapshots), f.clock,
        )(null, null, days = 7, limit = 5)

        assertEquals(withViews.id, top.first().publication.id)
        assertEquals(setOf(withoutViews.id, unread.id), top.drop(1).map { it.publication.id }.toSet())
    }

    @Test
    fun `an unknown metric stays null in the history`() = runTest {
        val publication = f.livePublication(f.accounts.add())
        adapter.metrics = { MetricValues(views = 12, reach = null) }
        f.clock.advance(1.hours)

        f.captureSnapshot(publication.id)

        assertNull(f.snapshots.snapshots.single().values.reach)
    }

    @Test
    fun `a rate limit moves the reading without losing the checkpoint`() = runTest {
        val publication = f.livePublication(f.accounts.add())
        adapter.metrics = { throw PlatformException.RateLimited("slow down", 20.minutes) }
        f.clock.advance(1.hours)

        f.captureSnapshot(publication.id)

        val updated = f.publications.publications.getValue(publication.id)
        assertEquals(f.clock.now + 20.minutes, updated.nextSnapshotAt)
        assertEquals(0, updated.snapshotCount)
        assertTrue(f.snapshots.snapshots.isEmpty())
    }

    @Test
    fun `a due reading is queued once while its job runs`() = runTest {
        val publication = f.livePublication(f.accounts.add())
        f.clock.advance(1.hours)

        assertEquals(1, f.dispatchSnapshots())
        assertEquals(0, f.dispatchSnapshots())
        assertEquals(listOf(publication.id), f.jobs.snapshots)
    }

    @Test
    fun `few views two hours after going live raise one alert`() = runTest {
        val publication = f.livePublication(f.accounts.add(username = "quiet"))
        adapter.metrics = { MetricValues(views = 4) }

        runUntil(publication, 6.hours)

        val alert = f.alerts.alerts.single()
        assertEquals(AlertKind.LOW_VIEWS_EARLY, alert.kind)
        assertTrue(alert.message.startsWith("@quiet: post #${publication.postId} has 4 views 2 h after going live"))
    }

    @Test
    fun `a streak far under the account median raises one alert, comparing posts at the same age`() = runTest {
        val account = f.accounts.add(username = "creator")
        adapter.metrics = { MetricValues(views = 1000) }
        repeat(4) {
            val old = f.livePublication(account)
            runUntil(old, 2.days)
            f.clock.advance(1.days)
        }
        adapter.metrics = { MetricValues(views = 50) }
        repeat(3) {
            val throttled = f.livePublication(account)
            runUntil(throttled, 6.hours)
            f.clock.advance(1.days)
        }

        val alerts = f.alerts.alerts.filter { it.kind == AlertKind.BELOW_MEDIAN_STREAK }
        assertEquals(1, alerts.size)
        assertTrue(alerts.single().message.contains("50, 50, 50 views"))
        assertTrue(alerts.single().message.contains("median (1000)"))
    }

    @Test
    fun `a healthy streak raises nothing`() = runTest {
        val account = f.accounts.add()
        repeat(6) {
            val publication = f.livePublication(account)
            runUntil(publication, 1.days)
            f.clock.advance(1.days)
        }

        assertTrue(f.alerts.alerts.isEmpty())
    }

    @Test
    fun `a post published by hand is registered and measured right away`() = runTest {
        val account = f.accounts.add()
        val post = f.createPost(me.nathanfallet.reelay.domain.models.posts.PostPayload(caption = "x", mediaIds = listOf(f.media.video().id)), emptyList())

        val publication = f.registerManual(post.post.id, account.id, "https://www.instagram.com/reel/ABC/")!!

        assertEquals("remote-https://www.instagram.com/reel/ABC/", publication.remoteId)
        assertEquals(f.clock.now, publication.nextSnapshotAt)
        assertEquals(f.clock.now, publication.nextCommentsPollAt)
        f.captureSnapshot(publication.id)
        assertEquals(1, f.snapshots.snapshots.size)
    }

}
