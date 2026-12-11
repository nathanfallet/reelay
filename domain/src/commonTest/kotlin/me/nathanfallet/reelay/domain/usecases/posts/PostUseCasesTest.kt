package me.nathanfallet.reelay.domain.usecases.posts

import kotlinx.coroutines.test.runTest
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.posts.*
import me.nathanfallet.reelay.domain.models.publications.CadenceViolationException
import me.nathanfallet.reelay.domain.models.publications.PublicationMethod
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.testing.FakePlatformAdapter
import me.nathanfallet.reelay.domain.testing.PublishingFixture
import kotlin.test.*
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class PostUseCasesTest {

    private val f = PublishingFixture(
        adapters = listOf(
            FakePlatformAdapter(),
            FakePlatformAdapter(
                platform = Platform.TIKTOK,
                capabilities = setOf(Capability.INBOX_DRAFT, Capability.METRICS),
                publicationMethod = PublicationMethod.INBOX_DRAFT,
                needsPublicMediaUrls = false,
            ),
        ),
    )

    private fun reel(at: kotlin.time.Instant? = null) = PostPayload(caption = "Hello", mediaIds = listOf(f.media.video().id), scheduledAt = at)

    @Test
    fun `a scheduled post gets one scheduled publication per account, with the platform's method`() = runTest {
        val ig = f.accounts.add()
        val tt = f.accounts.add(platform = Platform.TIKTOK)
        val at = f.clock.now + 3.hours

        val detail = f.createPost(reel(at), listOf(ig.id, tt.id, ig.id))

        assertEquals(PostStatus.SCHEDULED, detail.status)
        assertEquals(listOf(ig.id, tt.id), detail.publications.map { it.accountId })
        assertEquals(listOf(PublicationMethod.API_DIRECT, PublicationMethod.INBOX_DRAFT), detail.publications.map { it.method })
        assertTrue(detail.publications.all { it.scheduledAt == at && it.state == PublicationState.SCHEDULED })
        assertTrue(f.jobs.published.isEmpty())
    }

    @Test
    fun `a post without a time is queued right away`() = runTest {
        val ig = f.accounts.add()

        val detail = f.createPost(reel(), listOf(ig.id))

        assertEquals(PublicationState.QUEUED, detail.publications.single().state)
        assertEquals(listOf(detail.publications.single().id), f.jobs.published)
    }

    @Test
    fun `a post without accounts is a draft`() = runTest {
        val detail = f.createPost(reel(), emptyList())

        assertEquals(PostStatus.DRAFT, detail.status)
    }

    @Test
    fun `the cadence guard refuses the whole post, explains why and suggests a slot`() = runTest {
        val busy = f.accounts.add(username = "busy")
        val free = f.accounts.add(username = "free")
        f.createPost(reel(f.clock.now + 1.hours), listOf(busy.id))

        val error = assertFailsWith<CadenceViolationException> {
            f.createPost(reel(f.clock.now + 90.minutes), listOf(free.id, busy.id))
        }

        assertTrue(error.message!!.startsWith("@busy: Another publication is planned"))
        assertEquals(f.clock.now + 150.minutes, error.verdicts.single().nextAllowedAt)
        assertEquals(1, f.posts.posts.size, "nothing is stored when a target is refused")
        assertTrue(f.publications.publications.values.none { it.accountId == free.id })
    }

    @Test
    fun `an account's own rule overrides the defaults`() = runTest {
        val relaxed = f.accounts.add(minGapMinutes = 10)
        f.createPost(reel(f.clock.now + 1.hours), listOf(relaxed.id))

        f.createPost(reel(f.clock.now + 80.minutes), listOf(relaxed.id))

        assertEquals(2, f.publications.publications.size)
    }

    @Test
    fun `a carousel is refused where the platform cannot publish one, before anything is stored`() = runTest {
        val tt = f.accounts.add(platform = Platform.TIKTOK, username = "tt")
        val carousel = PostPayload(caption = "x", mediaIds = listOf(f.media.image().id, f.media.image().id))

        val error = assertFailsWith<InvalidPostException> { f.createPost(carousel, listOf(tt.id)) }

        assertTrue(error.problems.single().contains("@tt"))
        assertTrue(f.posts.posts.isEmpty())
    }

    @Test
    fun `media problems are all reported at once`() = runTest {
        val image = f.media.image()

        val error = assertFailsWith<InvalidPostException> {
            f.createPost(
                PostPayload(caption = "x", mediaIds = listOf(image.id, 99), options = PostOptions(trialReel = TrialReelStrategy.MANUAL)),
                emptyList(),
            )
        }

        assertEquals(2, error.problems.size)
    }

    @Test
    fun `the platform's own limits are checked when scheduling`() = runTest {
        val fixture = PublishingFixture(
            adapters = listOf(FakePlatformAdapter(problems = { post, _ -> if (post.caption.length > 5) listOf("Caption too long.") else emptyList() })),
        )
        val account = fixture.accounts.add(username = "me")

        val error = assertFailsWith<InvalidPostException> {
            fixture.createPost(PostPayload(caption = "Too long", mediaIds = listOf(fixture.media.video().id)), listOf(account.id))
        }

        assertEquals(listOf("@me (Instagram): Caption too long."), error.problems)
    }

    @Test
    fun `moving a post does not count its own publications against the cadence`() = runTest {
        val ig = f.accounts.add()
        val detail = f.createPost(reel(f.clock.now + 1.hours), listOf(ig.id))

        val moved = f.updatePost(detail.post.id, reel(f.clock.now + 2.hours).copy(caption = "New"))!!

        assertEquals("New", moved.post.caption)
        assertEquals(f.clock.now + 2.hours, moved.publications.single().scheduledAt)
    }

    @Test
    fun `changing the accounts cancels the removed ones and adds the new ones`() = runTest {
        val a = f.accounts.add()
        val b = f.accounts.add()
        val detail = f.createPost(reel(f.clock.now + 1.hours), listOf(a.id))

        val updated = f.updatePost(detail.post.id, reel(f.clock.now + 1.hours), listOf(b.id))!!

        assertEquals(
            listOf(a.id to PublicationState.CANCELLED, b.id to PublicationState.SCHEDULED),
            updated.publications.map { it.accountId to it.state },
        )
    }

    @Test
    fun `a post is locked once it is live, and cannot be deleted`() = runTest {
        val ig = f.accounts.add()
        val detail = f.createPost(reel(), listOf(ig.id))
        val publication = detail.publications.single()
        f.publications.update(publication.copy(state = PublicationState.PUBLISHED, publishedAt = f.clock.now))

        assertFailsWith<PostLockedException> { f.updatePost(detail.post.id, reel()) }
        assertFailsWith<PostLockedException> { f.deletePost(detail.post.id) }
    }

    @Test
    fun `cancelling stops what has not started and keeps what is live`() = runTest {
        val a = f.accounts.add()
        val b = f.accounts.add()
        val detail = f.createPost(reel(f.clock.now + 1.hours), listOf(a.id, b.id))
        val live = detail.publications.first()
        f.publications.update(live.copy(state = PublicationState.PUBLISHED, publishedAt = f.clock.now))

        val cancelled = f.cancelPost(detail.post.id)!!

        assertEquals(listOf(PublicationState.PUBLISHED, PublicationState.CANCELLED), cancelled.publications.map { it.state })
        assertEquals(PostStatus.PUBLISHED, cancelled.status)
    }

}
