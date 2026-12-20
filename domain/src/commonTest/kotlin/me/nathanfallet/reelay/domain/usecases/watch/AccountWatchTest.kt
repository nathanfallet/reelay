package me.nathanfallet.reelay.domain.usecases.watch

import kotlinx.coroutines.test.runTest
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.watch.DiscoveredAccount
import me.nathanfallet.reelay.domain.models.watch.DiscoveredMedia
import me.nathanfallet.reelay.domain.testing.PublishingFixture
import kotlin.test.*
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

class AccountWatchTest {

    private val f = PublishingFixture()
    private val adapter = f.adapter()

    private fun media(code: String, age: Duration, views: Long?, likes: Long? = views?.div(20), caption: String = "caption $code") =
        DiscoveredMedia(code, "https://www.instagram.com/reel/$code/", "VIDEO", caption, f.clock.now - age, views, likes, views?.div(100))

    private fun creator(followers: Long, vararg media: DiscoveredMedia) =
        DiscoveredAccount("creator.one", "Creator One", followers, 120, media.toList())

    /** Five settled posts around 1,000 views, a hit at 5×, then a flop. */
    private fun history() = arrayOf(
        media("h", 9.days, 300), media("g", 10.days, 5_000),
        media("f", 20.days, 1_000), media("e", 25.days, 1_100), media("d", 30.days, 900),
        media("c", 35.days, 1_200), media("b", 40.days, 1_000),
    )

    @Test
    fun `following reads the account at once, and a personal account is refused with nothing kept`() = runTest {
        f.accounts.add()
        adapter.discoverable["creator.one"] = creator(52_000, *history())

        val detail = f.watchReader("@Creator.One", "fitness")
        assertEquals("creator.one", detail.summary.account.username)
        assertEquals("Creator One", detail.summary.account.name)
        assertEquals("fitness", detail.summary.account.niche)
        assertEquals(52_000, detail.summary.followers)
        assertEquals(7, detail.summary.videosTracked)
        assertEquals(f.clock.now + 24.hours, f.watchedAccounts.accounts.values.single().nextReadAt)

        val error = assertFailsWith<PlatformException.Rejected> { f.watchReader("private.person") }
        assertEquals("@private.person is not a professional account.", error.message)
        assertEquals(1, f.watchedAccounts.accounts.size)

        f.watchReader("creator.one", "food")
        assertEquals("food", f.watchedAccounts.accounts.values.single().niche, "following again only changes the niche")
        assertFailsWith<IllegalArgumentException> { f.watchReader("not a username!") }
    }

    @Test
    fun `without a connected account nothing can be read`() = runTest {
        val error = assertFailsWith<PlatformException.Rejected> { f.watchReader("creator.one") }
        assertEquals(AccountWatchReader.NO_READER, error.message)
    }

    @Test
    fun `settled posts are compared at a week, the hits and the flops come out with what they share`() = runTest {
        f.accounts.add()
        adapter.discoverable["creator.one"] = creator(52_000, *history())
        val id = f.watchReader("creator.one", "fitness").summary.account.id

        val report = f.watchAnalytics(minMultiple = 3.0, days = 30, niche = "FITNESS", watchedAccountId = null, limit = 10)
        val hit = report.outliers.single()
        assertEquals("g", hit.video.remoteId)
        assertEquals(168, hit.comparedAtHours)
        assertEquals(1_000, hit.accountMedian)
        assertEquals(5.0, hit.medianMultiple)
        assertEquals(5.0, hit.likeRate)
        assertEquals("h", report.flops.single().video.remoteId)
        assertEquals(1050, report.flops.single().accountMedian, "the hit counts in the flop's median")
        assertEquals(1, report.winners.count)
        assertEquals(mapOf("VIDEO" to 1), report.winners.mediaTypes)

        val summary = f.watchAnalytics().single()
        assertEquals(1, summary.outliers30d)
        assertEquals(1, summary.flops30d)
        assertTrue(f.watchAnalytics(3.0, 30, "food", null, 10).outliers.isEmpty())
        assertEquals(id, summary.account.id)
    }

    @Test
    fun `a young post is compared at its own age, never before a day`() = runTest {
        f.accounts.add()
        adapter.discoverable["creator.one"] = creator(52_000, *history())
        f.watchReader("creator.one")
        // Three posts published after following, read every day: 400 views at a day, 800 at two.
        repeat(3) { i ->
            val code = "n$i"
            val published = f.clock.now + 1.hours
            f.clock.advance(1.days)
            adapter.discoverable["creator.one"] = creator(52_000, media(code, f.clock.now - published, 400))
            f.watchReader(f.watchedAccounts.accounts.keys.single())
            f.clock.advance(1.days)
            adapter.discoverable["creator.one"] = creator(52_000, media(code, f.clock.now - published, 800))
            f.watchReader(f.watchedAccounts.accounts.keys.single())
            f.clock.advance(1.hours)
        }
        // A new one at 2,400 views after 23 hours, then 4,800 after 47.
        val published = f.clock.now
        f.clock.advance(23.hours)
        adapter.discoverable["creator.one"] = creator(52_000, media("new", 23.hours, 2_400))
        f.watchReader(f.watchedAccounts.accounts.keys.single())
        val young = f.watchAnalytics("https://www.instagram.com/reel/new/?igsh=abc")!!.stats
        assertEquals(23, young.comparedAtHours)
        assertEquals(400, young.accountMedian, "the previous posts at the same age")
        assertEquals(6.0, young.medianMultiple)
        assertTrue(f.watchAnalytics(3.0, 30, null, null, 10).outliers.none { it.video.remoteId == "new" }, "no verdict under a day")

        f.clock.advance(24.hours)
        adapter.discoverable["creator.one"] = creator(52_000, media("new", f.clock.now - published, 4_800))
        f.watchReader(f.watchedAccounts.accounts.keys.single())
        val timeline = f.watchAnalytics("new")!!
        assertEquals(47, timeline.stats.comparedAtHours)
        assertEquals(2, timeline.readings.size)
        assertEquals("new", f.watchAnalytics(3.0, 30, null, null, 10).outliers.first().video.remoteId)
    }

    @Test
    fun `due accounts are queued once a day, and a failed read is kept and retried`() = runTest {
        f.accounts.add()
        adapter.discoverable["creator.one"] = creator(52_000, *history())
        val id = f.watchReader("creator.one").summary.account.id

        assertEquals(0, f.watchReader())
        f.clock.advance(24.hours)
        assertEquals(1, f.watchReader())
        assertEquals(listOf(id), f.jobs.watchReads)
        assertEquals(0, f.watchReader(), "leased while the reading runs")

        adapter.discoverable.clear()
        val detail = f.watchReader(id)!!
        assertEquals("@creator.one is not a professional account.", detail.summary.account.lastError)
        assertEquals(f.clock.now + 6.hours, f.watchedAccounts.accounts.getValue(id).nextReadAt)

        assertTrue(f.unfollow(id))
        assertTrue(f.watchedVideos.videos.isEmpty())
        assertNull(f.watchReader(id))
    }

    @Test
    fun `usernames and links are read the way people paste them`() {
        assertEquals("some.name", WatchLinks.username(" @Some.Name "))
        assertEquals("some_name", WatchLinks.username("https://www.instagram.com/some_name/"))
        assertNull(WatchLinks.username("https://www.instagram.com/reel/ABC123/"))
        assertEquals("ABC-12_x", WatchLinks.shortcode("https://www.instagram.com/reel/ABC-12_x/?igsh=1"))
        assertEquals("XYZ", WatchLinks.shortcode("instagram.com/some.name/p/XYZ"))
        assertNull(WatchLinks.shortcode("hello"))
    }

}
