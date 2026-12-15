package me.nathanfallet.reelay.presentation.routes.comments

import io.ktor.client.plugins.*
import io.ktor.http.*
import io.ktor.server.testing.*
import io.mockk.coEvery
import io.mockk.mockk
import me.nathanfallet.reelay.domain.models.comments.*
import me.nathanfallet.reelay.domain.usecases.comments.CommentsPollResult
import me.nathanfallet.reelay.domain.usecases.comments.ListCommentsUseCase
import me.nathanfallet.reelay.domain.usecases.comments.PollCommentsUseCase
import me.nathanfallet.reelay.domain.usecases.comments.ReplyNotAllowedException
import me.nathanfallet.reelay.domain.usecases.comments.ReplyToCommentUseCase
import me.nathanfallet.reelay.domain.usecases.comments.SetCommentIgnoredUseCase
import me.nathanfallet.reelay.presentation.routes.Fixtures
import me.nathanfallet.reelay.presentation.routes.routesUnderTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CommentsRoutesTest {

    private val listComments = mockk<ListCommentsUseCase>()
    private val reply = mockk<ReplyToCommentUseCase>()
    private val setIgnored = mockk<SetCommentIgnoredUseCase>()
    private val poll = mockk<PollCommentsUseCase>()

    private fun ApplicationTestBuilder.client() = routesUnderTest {
        commentsRoutes(CommentsRoutesDependencies(listComments, reply, setIgnored, poll))
    }

    @Test
    fun `reads a publication's comments now, and says why a read failed`() = testApplication {
        coEvery { poll(139) } returns CommentsPollResult(2)
        coEvery { poll(140) } returns CommentsPollResult(0, "Instagram: (#10) Application does not have permission")
        val client = client()

        assertEquals(2, client.comments.poll(139).newComments)
        assertEquals("Instagram: (#10) Application does not have permission", client.comments.poll(140).error)
    }

    @Test
    fun `lists the unanswered comments with their replies`() = testApplication {
        val sent = CommentReply(70, 40, 20, ReplyKind.PUBLIC, "Thanks!", null, DeliveryStatus.SENT, "r1", null, Fixtures.now)
        coEvery { listComments(null, 1, setOf(CommentReplyState.UNANSWERED), 50, 0) } returns
                listOf(CommentDetail(Fixtures.comment, listOf(sent)))

        val comment = client().comments.getAll(states = listOf("unanswered"), accountId = 1).comments.single()
        assertEquals("fan", comment.authorUsername)
        assertEquals(listOf("Thanks!"), comment.replies.map { it.text })
    }

    @Test
    fun `replies privately`() = testApplication {
        coEvery { reply(40, "Check your DMs", true) } returns
                CommentReply(71, 40, 20, ReplyKind.PRIVATE_DM, "Check your DMs", null, DeliveryStatus.SENT, "m1", null, Fixtures.now)

        assertEquals("PRIVATE_DM", client().comments.reply(40, "Check your DMs", private = true).kind)
    }

    @Test
    fun `a reply the platform does not allow is a 400`() = testApplication {
        coEvery { reply(40, "Hi", true) } throws ReplyNotAllowedException("The private reply window (7 days) is over.")

        val error = assertFailsWith<ClientRequestException> { client().comments.reply(40, "Hi", private = true) }
        assertEquals(HttpStatusCode.BadRequest, error.response.status)
    }

    @Test
    fun `ignores a comment`() = testApplication {
        coEvery { setIgnored(40, true) } returns Fixtures.comment.copy(replyState = CommentReplyState.IGNORED)

        assertEquals("IGNORED", client().comments.ignore(40).replyState)
    }
}
