package me.nathanfallet.reelay.domain.usecases.comments

import kotlinx.coroutines.test.runTest
import me.nathanfallet.reelay.domain.models.comments.*
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.publications.PublicationMethod
import me.nathanfallet.reelay.domain.testing.FakePlatformAdapter
import me.nathanfallet.reelay.domain.testing.PublishingFixture
import kotlin.test.*
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class CommentsUseCasesTest {

    private val f = PublishingFixture(
        adapters = listOf(
            FakePlatformAdapter(),
            FakePlatformAdapter(
                platform = Platform.YOUTUBE,
                capabilities = setOf(Capability.PUBLISH_VIDEO, Capability.READ_COMMENTS, Capability.REPLY_TO_COMMENT),
                publicationMethod = PublicationMethod.API_DIRECT,
            ),
        ),
    )
    private val adapter = f.adapter()

    private fun remote(id: String, text: String, author: String? = "fan", authorId: String? = "u-$author", parent: String? = null, at: Instant = f.clock.now) =
        RemoteComment(id, parent, authorId, author, text, at, null)

    @Test
    fun `new comments are stored once, the account's own comments and what they answer are recognized`() = runTest {
        val account = f.accounts.add(username = "creator")
        val publication = f.livePublication(account)
        adapter.comments = {
            listOf(
                remote("c1", "Great!"),
                remote("c2", "How?", author = "other"),
                remote("r1", "Like this", author = "creator", authorId = account.remoteId, parent = "c2"),
            )
        }

        f.pollComments(publication.id)
        f.pollComments(publication.id)

        assertEquals(
            listOf("c1" to CommentReplyState.UNANSWERED, "c2" to CommentReplyState.REPLIED, "r1" to CommentReplyState.OWN),
            f.comments.comments.map { it.remoteId to it.replyState },
        )
        assertEquals(f.clock.now + 10.minutes, f.publications.publications.getValue(publication.id).nextCommentsPollAt)
    }

    @Test
    fun `a trigger sends one DM per person per post, then the public reply, and journals both`() = runTest {
        val publication = f.livePublication(f.accounts.add())
        f.createTrigger(CommentTriggerPayload(publication.postId, "LINK", "Here it is: https://example.com", "Sent you a DM!"))
        adapter.comments = { listOf(remote("c1", "link please"), remote("c2", "LINK!!"), remote("c3", "unlinked"), remote("c4", "link", author = "b")) }

        f.pollComments(publication.id)

        assertEquals(listOf("c1", "c4"), adapter.privateReplies.map { it.first }, "c2 is the same person, c3 is not the word")
        assertEquals(listOf("c1" to "Sent you a DM!", "c4" to "Sent you a DM!"), adapter.publicReplies)
        assertTrue(f.triggers.deliveries.all { it.dmStatus == DeliveryStatus.SENT && it.publicReplyStatus == DeliveryStatus.SENT })
        assertEquals(CommentReplyState.REPLIED, f.comments.comments.first { it.remoteId == "c1" }.replyState)
        assertEquals(CommentReplyState.UNANSWERED, f.comments.comments.first { it.remoteId == "c2" }.replyState)
    }

    @Test
    fun `a person who commented on another publication of the same post gets nothing more`() = runTest {
        val first = f.livePublication(f.accounts.add())
        val second = f.publications.update(
            f.publications.create(first.postId, f.accounts.add().id, Platform.INSTAGRAM, PublicationMethod.API_DIRECT,
                me.nathanfallet.reelay.domain.models.publications.PublicationState.PUBLISHED, f.clock.now)
                .copy(remoteId = "other", publishedAt = f.clock.now)
        )
        f.createTrigger(CommentTriggerPayload(first.postId, "link", "Here"))
        adapter.comments = { listOf(remote("c-${it.id}", "link")) }

        f.pollComments(first.id)
        f.pollComments(second.id)

        assertEquals(1, adapter.privateReplies.size)
    }

    @Test
    fun `a failed DM is journaled with its reason and no public reply goes out`() = runTest {
        val publication = f.livePublication(f.accounts.add())
        f.createTrigger(CommentTriggerPayload(publication.postId, "link", "Here", "Check your DMs"))
        adapter.privateReply = { _, _ -> throw PlatformException.Rejected("The user cannot receive messages.") }
        adapter.comments = { listOf(remote("c1", "link")) }

        f.pollComments(publication.id)

        val delivery = f.triggers.deliveries.single()
        assertEquals(DeliveryStatus.FAILED, delivery.dmStatus)
        assertEquals("The user cannot receive messages.", delivery.dmError)
        assertEquals(DeliveryStatus.FAILED, delivery.publicReplyStatus)
        assertTrue(adapter.publicReplies.isEmpty())
        assertEquals(CommentReplyState.UNANSWERED, f.comments.comments.single().replyState)
    }

    @Test
    fun `comments older than the private reply window do not trigger`() = runTest {
        val publication = f.livePublication(f.accounts.add())
        f.createTrigger(CommentTriggerPayload(publication.postId, "link", "Here"))
        adapter.comments = { listOf(remote("c1", "link", at = f.clock.now - 8.days)) }

        f.pollComments(publication.id)

        assertTrue(adapter.privateReplies.isEmpty())
        assertEquals(1, f.comments.comments.size)
    }

    @Test
    fun `a trigger is refused on a post whose platforms cannot send a private reply`() = runTest {
        val youtube = f.accounts.add(platform = Platform.YOUTUBE)
        val publication = f.livePublication(youtube)

        assertFailsWith<InvalidTriggerException> {
            f.createTrigger(CommentTriggerPayload(publication.postId, "link", "Here"))
        }
    }

    @Test
    fun `replying publicly or privately goes through the platform, once privately`() = runTest {
        val publication = f.livePublication(f.accounts.add())
        adapter.comments = { listOf(remote("c1", "Question?")) }
        f.pollComments(publication.id)
        val comment = f.comments.comments.single()

        val reply = f.replyToComment(comment.id, "Answer")!!
        val dm = f.replyToComment(comment.id, "Details", privately = true)!!

        assertEquals(DeliveryStatus.SENT, reply.status)
        assertEquals(ReplyKind.PRIVATE_DM, dm.kind)
        assertEquals(CommentReplyState.REPLIED, f.comments.comments.single().replyState)
        assertFailsWith<ReplyNotAllowedException> { f.replyToComment(comment.id, "Again", privately = true) }
    }

    @Test
    fun `an ignored comment leaves the unanswered list, and can come back`() = runTest {
        val publication = f.livePublication(f.accounts.add())
        adapter.comments = { listOf(remote("c1", "spam")) }
        f.pollComments(publication.id)
        val id = f.comments.comments.single().id

        f.setIgnored(id)
        assertEquals(0, f.comments.count(setOf(CommentReplyState.UNANSWERED)))
        f.setIgnored(id, ignored = false)
        assertEquals(1, f.comments.count(setOf(CommentReplyState.UNANSWERED)))
    }

    @Test
    fun `polling slows down after two days and stops at the maximum age`() = runTest {
        val publication = f.livePublication(f.accounts.add())

        f.clock.advance(3.days)
        f.pollComments(publication.id)
        assertEquals(f.clock.now + 60.minutes, f.publications.publications.getValue(publication.id).nextCommentsPollAt)

        f.clock.advance(30.days)
        f.pollComments(publication.id)
        assertNull(f.publications.publications.getValue(publication.id).nextCommentsPollAt)
    }

    @Test
    fun `keywords match whole words, case-insensitively`() {
        val trigger = CommentTrigger(1, 1, "free guide", "x", null, true, Instant.DISTANT_PAST)
        assertTrue(trigger.matches("Send me the FREE GUIDE please"))
        assertFalse(trigger.matches("free guides"))
        assertTrue(CommentTrigger(1, 1, "🔥", "x", null, true, Instant.DISTANT_PAST).matches("so good🔥"))
    }

}
