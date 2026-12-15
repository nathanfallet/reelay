package me.nathanfallet.reelay.domain.usecases.comments

import kotlinx.coroutines.test.runTest
import me.nathanfallet.reelay.domain.models.comments.CommentNotification
import me.nathanfallet.reelay.domain.models.comments.CommentTriggerPayload
import me.nathanfallet.reelay.domain.models.comments.DeliverySummary
import me.nathanfallet.reelay.domain.models.comments.DmSeen
import me.nathanfallet.reelay.domain.models.comments.RemoteComment
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.testing.PublishingFixture
import kotlin.test.*
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class CommentPollingAndNotificationsTest {

    private val f = PublishingFixture()
    private val adapter = f.adapter()

    private fun remote(id: String, text: String, author: String = "fan") =
        RemoteComment(id, null, "u-$author", author, text, f.clock.now, null)

    @Test
    fun `a refused read is recorded and retried in an hour instead of stopping for good`() = runTest {
        val publication = f.livePublication(f.accounts.add())
        adapter.comments = { throw PlatformException.Rejected("Instagram: (#10) Application does not have permission") }

        val result = f.pollComments(publication.id)

        val stored = f.publications.publications.getValue(publication.id)
        assertEquals("Instagram: (#10) Application does not have permission", result.error)
        assertEquals(result.error, stored.commentsError)
        assertEquals(f.clock.now + 1.hours, stored.nextCommentsPollAt, "still polled")
        assertNull(stored.commentsPolledAt)

        adapter.comments = { listOf(remote("c1", "hello")) }
        assertEquals(1, f.pollComments(publication.id).newComments)
        val healed = f.publications.publications.getValue(publication.id)
        assertNull(healed.commentsError, "a successful read clears the error")
        assertEquals(f.clock.now, healed.commentsPolledAt)
    }

    @Test
    fun `an unexpected failure is recorded, keeps the schedule, and reaches the job to be logged`() = runTest {
        val publication = f.livePublication(f.accounts.add())
        adapter.comments = { throw IllegalStateException("boom") }

        assertFailsWith<IllegalStateException> { f.pollComments(publication.id) }

        val stored = f.publications.publications.getValue(publication.id)
        assertEquals("boom", stored.commentsError)
        assertEquals(f.clock.now + 10.minutes, stored.nextCommentsPollAt)
    }

    @Test
    fun `a due read is leased for 5 minutes only`() = runTest {
        val publication = f.livePublication(f.accounts.add())
        f.publications.setNextCommentsPoll(publication.id, f.clock.now)

        assertEquals(1, f.dispatchCommentPolls())

        assertEquals(listOf(publication.id), f.jobs.comments)
        assertEquals(f.clock.now + 5.minutes, f.publications.publications.getValue(publication.id).nextCommentsPollAt)
    }

    @Test
    fun `a pushed comment is answered at once, and the next poll never answers it twice`() = runTest {
        val account = f.accounts.add()
        val publication = f.livePublication(account)
        f.createTrigger(CommentTriggerPayload(publication.postId, "SAUCE", "Here it is", "Sent you a DM!"))
        val comment = remote("c1", "Sauces please 🍅")

        assertEquals(1, f.queueCommentNotifications(listOf(CommentNotification(Platform.INSTAGRAM, account.remoteId, publication.remoteId!!, comment))))
        val queued = f.jobs.commentNotifications.single()
        assertTrue(f.receiveCommentNotification(queued))

        assertEquals(listOf("c1"), adapter.privateReplies.map { it.first })
        adapter.comments = { listOf(comment) }
        f.pollComments(publication.id)
        assertEquals(1, adapter.privateReplies.size, "already known: no second DM")
        assertEquals(1, f.comments.comments.size)
    }

    @Test
    fun `a pushed comment on a media reelay doesn't know is ignored`() = runTest {
        val account = f.accounts.add()
        f.livePublication(account)

        assertFalse(f.receiveCommentNotification(CommentNotification(Platform.INSTAGRAM, account.remoteId, "unknown-media", remote("c1", "hi"))))
        assertTrue(f.comments.comments.isEmpty())
    }

    @Test
    fun `a read receipt marks the DMs that person opened, and the summary counts them`() = runTest {
        val account = f.accounts.add()
        val publication = f.livePublication(account)
        f.createTrigger(CommentTriggerPayload(publication.postId, "SAUCE", "Here it is"))
        adapter.privateReply = { commentId, _ -> "mid-$commentId" }
        adapter.privateReplyRecipient = { commentId -> "igsid-$commentId" }
        adapter.comments = { listOf(remote("c1", "sauce", author = "ana"), remote("c2", "sauce!", author = "bob")) }
        f.pollComments(publication.id)

        val sent = f.triggers.deliveries.associateBy { it.dmMessageId }
        assertEquals("igsid-c1", sent.getValue("mid-c1").dmRecipientId, "what Instagram returned is kept")

        val seenAt = f.clock.now + 3.minutes
        // By the message id...
        assertEquals(1, f.recordDmSeen(listOf(DmSeen(Platform.INSTAGRAM, account.remoteId, "igsid-c1", "mid-c1", seenAt, seenAt))))
        // ...or by the person, for every message up to the receipt (a later message of the thread was read).
        assertEquals(1, f.recordDmSeen(listOf(DmSeen(Platform.INSTAGRAM, account.remoteId, "igsid-c2", "mid-other", seenAt, seenAt))))
        // A conversation reelay never wrote in, or a receipt already recorded, changes nothing.
        assertEquals(0, f.recordDmSeen(listOf(DmSeen(Platform.INSTAGRAM, account.remoteId, "igsid-c1", "mid-c1", seenAt, seenAt))))
        assertEquals(0, f.recordDmSeen(listOf(DmSeen(Platform.INSTAGRAM, account.remoteId, "stranger", null, seenAt, seenAt))))

        assertTrue(f.triggers.deliveries.all { it.dmSeenAt == seenAt })
        assertEquals(DeliverySummary(sent = 2, failed = 0, pending = 0, seen = 2), f.listDeliveries.summary(publication.postId))
    }

    @Test
    fun `a receipt older than the DM does not mark it`() = runTest {
        val account = f.accounts.add()
        val publication = f.livePublication(account)
        f.createTrigger(CommentTriggerPayload(publication.postId, "SAUCE", "Here it is"))
        adapter.comments = { listOf(remote("c1", "sauce", author = "ana")) }
        f.pollComments(publication.id)

        val before = f.clock.now - 1.hours
        assertEquals(0, f.recordDmSeen(listOf(DmSeen(Platform.INSTAGRAM, account.remoteId, "u-ana", null, before, before))))
        assertEquals(1, f.recordDmSeen(listOf(DmSeen(Platform.INSTAGRAM, account.remoteId, "u-ana", null, f.clock.now, f.clock.now))))
        assertEquals(DeliverySummary(sent = 1, failed = 0, pending = 0, seen = 1), f.listDeliveries.summary())
    }

}
