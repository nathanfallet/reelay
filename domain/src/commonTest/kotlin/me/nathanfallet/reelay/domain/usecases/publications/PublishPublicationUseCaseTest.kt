package me.nathanfallet.reelay.domain.usecases.publications

import kotlinx.coroutines.test.runTest
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.alerts.AlertKind
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.posts.PostPayload
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.models.publications.PublishOutcome
import me.nathanfallet.reelay.domain.testing.PublishingFixture
import kotlin.test.*
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class PublishPublicationUseCaseTest {

    private val f = PublishingFixture()
    private val adapter = f.adapter()

    private suspend fun queued(): Long {
        val account = f.accounts.add()
        val post = f.createPost(PostPayload(caption = "Hi", hashtags = listOf("tag"), mediaIds = listOf(f.media.video().id)), listOf(account.id))
        return post.publications.single().id
    }

    @Test
    fun `a published publication records its remote id and starts its metric schedule`() = runTest {
        val id = queued()
        adapter.publishResults += { PublishOutcome.Published("ig-1", "https://instagram.example/reel/1", f.clock.now) }

        f.publish(id)

        val publication = f.publications.publications.getValue(id)
        assertEquals(PublicationState.PUBLISHED, publication.state)
        assertEquals("ig-1", publication.remoteId)
        assertEquals(f.clock.now + 1.hours, publication.nextSnapshotAt)
        assertEquals(f.clock.now + 10.minutes, publication.nextCommentsPollAt)
        val request = adapter.publishRequests.single()
        assertEquals("Hi\n\n#tag", request.post.fullCaption)
        assertNotNull(request.media.single().publicUrl, "Instagram pulls media from a public URL")
    }

    @Test
    fun `a platform still processing is resumed later from its progress`() = runTest {
        val id = queued()
        adapter.publishResults += { PublishOutcome.InProgress("container-1", 30.seconds) }
        adapter.publishResults += { PublishOutcome.Published("ig-1", null, f.clock.now) }

        f.publish(id)
        assertEquals(PublicationState.PUBLISHING, f.publications.publications.getValue(id).state)

        f.clock.advance(31.seconds)
        f.dispatchDue()
        f.publish(id)

        assertEquals("container-1", adapter.publishRequests.last().progress)
        assertEquals(PublicationState.PUBLISHED, f.publications.publications.getValue(id).state)
    }

    @Test
    fun `an inbox draft is checked again until the platform gives the posted video`() = runTest {
        val id = queued()
        adapter.publishResults += { PublishOutcome.AwaitingCreator("draft-1", "In the inbox.", checkAfter = 10.minutes) }
        adapter.publishResults += { throw PlatformException.Transient("503") }
        adapter.publishResults += { PublishOutcome.Published("tt-1", null, f.clock.now) }

        f.publish(id)
        val awaiting = f.publications.publications.getValue(id)
        assertEquals(PublicationState.AWAITING_CREATOR, awaiting.state)
        assertEquals(f.clock.now + 10.minutes, awaiting.nextAttemptAt)

        f.clock.advance(11.minutes)
        f.dispatchDue()
        f.publish(id)
        val stillAwaiting = f.publications.publications.getValue(id)
        assertEquals(PublicationState.AWAITING_CREATOR, stillAwaiting.state, "a passing error keeps the draft waiting")
        assertEquals(0, stillAwaiting.attempts)

        f.clock.advance(31.minutes)
        f.dispatchDue()
        f.publish(id)

        assertEquals("draft-1", adapter.publishRequests.last().progress)
        val published = f.publications.publications.getValue(id)
        assertEquals(PublicationState.PUBLISHED, published.state)
        assertEquals("tt-1", published.remoteId)
    }

    @Test
    fun `a draft with nothing left to check is not called again`() = runTest {
        val id = queued()
        adapter.publishResults += { PublishOutcome.AwaitingCreator("draft-1", "In the inbox.") }

        f.publish(id)
        f.clock.advance(1.hours)
        f.dispatchDue()

        assertNull(f.publications.publications.getValue(id).nextAttemptAt)
        assertEquals(1, adapter.publishRequests.size)
    }

    @Test
    fun `a rate limit waits as long as the platform asks, without spending an attempt`() = runTest {
        val id = queued()
        adapter.publishResults += { throw PlatformException.RateLimited("Too many calls.", 1.hours) }

        f.publish(id)

        val publication = f.publications.publications.getValue(id)
        assertEquals(PublicationState.PUBLISHING, publication.state)
        assertEquals(0, publication.attempts)
        assertEquals(f.clock.now + 1.hours, publication.nextAttemptAt)
    }

    @Test
    fun `temporary errors are retried, then the publication fails with an alert`() = runTest {
        val id = queued()
        repeat(5) { adapter.publishResults += { throw PlatformException.Transient("502 Bad Gateway") } }

        repeat(5) {
            f.publish(id)
            f.clock.advance(1.hours)
        }

        val publication = f.publications.publications.getValue(id)
        assertEquals(PublicationState.FAILED, publication.state)
        assertTrue(publication.error!!.contains("gave up after 5 attempts"))
        assertEquals(AlertKind.PUBLISH_FAILED, f.alerts.alerts.single().kind)
    }

    @Test
    fun `expired authorization fails the publication and asks for a reconnection`() = runTest {
        val id = queued()
        adapter.publishResults += { throw PlatformException.AuthExpired("Token expired.") }

        f.publish(id)

        val publication = f.publications.publications.getValue(id)
        assertEquals(PublicationState.FAILED, publication.state)
        assertEquals(AccountStatus.NEEDS_REAUTH, f.accounts.accounts.getValue(publication.accountId).status)
        assertEquals(setOf(AlertKind.AUTH_EXPIRED, AlertKind.PUBLISH_FAILED), f.alerts.alerts.map { it.kind }.toSet())
    }

    @Test
    fun `a cancelled or already published publication is left alone`() = runTest {
        val id = queued()
        f.cancelPost(f.publications.publications.getValue(id).postId)

        f.publish(id)

        assertTrue(adapter.publishRequests.isEmpty())
        assertEquals(PublicationState.CANCELLED, f.publications.publications.getValue(id).state)
    }

    @Test
    fun `a job lost after queueing is queued again once its lease runs out`() = runTest {
        val id = queued()
        assertEquals(listOf(id), f.jobs.published)

        f.dispatchDue()
        assertEquals(listOf(id), f.jobs.published, "still leased")

        f.clock.advance(16.minutes)
        f.dispatchDue()
        assertEquals(listOf(id, id), f.jobs.published)
    }

    @Test
    fun `a failed publication can be retried from scratch`() = runTest {
        val id = queued()
        adapter.publishResults += { throw PlatformException.Rejected("Video too short.") }
        adapter.publishResults += { PublishOutcome.Published("ig-2", null, f.clock.now) }
        f.publish(id)
        assertEquals(PublicationState.FAILED, f.publications.publications.getValue(id).state)

        val retried = f.retry(id)!!
        f.publish(id)

        assertEquals(PublicationState.QUEUED, retried.state)
        assertNull(retried.error)
        assertEquals(PublicationState.PUBLISHED, f.publications.publications.getValue(id).state)
    }

}
