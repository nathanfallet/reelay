package me.nathanfallet.reelay.presentation.routes.posts

import io.ktor.client.plugins.*
import io.ktor.http.*
import io.ktor.server.testing.*
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import me.nathanfallet.reelay.api.requests.posts.PostRequest
import me.nathanfallet.reelay.api.requests.posts.TriggerRequest
import me.nathanfallet.reelay.domain.models.accounts.CadenceRule
import me.nathanfallet.reelay.domain.models.comments.CommentTriggerPayload
import me.nathanfallet.reelay.domain.models.comments.DeliveryStatus
import me.nathanfallet.reelay.domain.models.comments.DeliverySummary
import me.nathanfallet.reelay.domain.models.comments.TriggerDelivery
import me.nathanfallet.reelay.domain.models.posts.PostLockedException
import me.nathanfallet.reelay.domain.models.posts.PostOptions
import me.nathanfallet.reelay.domain.models.posts.PostPayload
import me.nathanfallet.reelay.domain.models.posts.TrialReelStrategy
import me.nathanfallet.reelay.domain.models.publications.CadenceVerdict
import me.nathanfallet.reelay.domain.models.publications.CadenceViolationException
import me.nathanfallet.reelay.domain.usecases.comments.*
import me.nathanfallet.reelay.domain.usecases.posts.*
import me.nathanfallet.reelay.domain.usecases.publications.RegisterManualPublicationUseCase
import me.nathanfallet.reelay.presentation.routes.Fixtures
import me.nathanfallet.reelay.presentation.routes.routesUnderTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.hours

class PostsRoutesTest {

    private val listPosts = mockk<ListPostsUseCase>()
    private val getPost = mockk<GetPostUseCase>()
    private val createPost = mockk<CreatePostUseCase>()
    private val updatePost = mockk<UpdatePostUseCase>()
    private val cancelPost = mockk<CancelPostUseCase>()
    private val deletePost = mockk<DeletePostUseCase>()
    private val registerManual = mockk<RegisterManualPublicationUseCase>()
    private val createTrigger = mockk<CreateCommentTriggerUseCase>()
    private val listTriggers = mockk<ListCommentTriggersUseCase>()
    private val setTriggerActive = mockk<SetCommentTriggerActiveUseCase>()
    private val deleteTrigger = mockk<DeleteCommentTriggerUseCase>()
    private val listDeliveries = mockk<ListTriggerDeliveriesUseCase>()

    private fun ApplicationTestBuilder.client() = routesUnderTest {
        postsRoutes(
            PostsRoutesDependencies(
                listPosts, getPost, createPost, updatePost, cancelPost, deletePost, registerManual,
                createTrigger, listTriggers, setTriggerActive, deleteTrigger, listDeliveries,
            )
        )
    }

    @Test
    fun `the DM log says who opened the DM, with the post's counts`() = testApplication {
        val delivery = TriggerDelivery(
            1, 2, 10, 20, 30, "igsid-1", "ana", DeliveryStatus.SENT, null, null, null, Fixtures.now, Fixtures.now,
            dmMessageId = "mid-1", dmRecipientId = "igsid-1", dmSeenAt = Fixtures.now + 1.hours,
        )
        coEvery { listDeliveries(10, 50, 0) } returns listOf(delivery)
        coEvery { listDeliveries.summary(10) } returns DeliverySummary(sent = 1, failed = 2, pending = 0, seen = 1)

        val log = client().posts.dmLog(10)

        assertEquals(Fixtures.now + 1.hours, log.deliveries.single().dmSeenAt)
        assertEquals("mid-1", log.deliveries.single().dmMessageId)
        assertEquals(1, log.summary?.seen)
        assertEquals(2, log.summary?.failed)
    }

    @Test
    fun `creating a post passes the payload and the accounts`() = testApplication {
        val at = Fixtures.now + 2.hours
        val payload = PostPayload(
            caption = "Three tips", hashtags = listOf("tips"), mediaIds = listOf(5),
            options = PostOptions(aiGenerated = true, trialReel = TrialReelStrategy.SS_PERFORMANCE), scheduledAt = at,
        )
        coEvery { createPost(payload, listOf(1)) } returns Fixtures.detail

        val created = client().posts.create(
            PostRequest(
                caption = "Three tips", hashtags = listOf(" tips "), mediaIds = listOf(5), aiGenerated = true,
                trialReel = "ss_performance", scheduledAt = at, accountIds = listOf(1),
            )
        )
        assertEquals(10, created.id)
        assertEquals("PUBLISHED", created.status)
        assertEquals(listOf(20L), created.publications.map { it.id })
        coVerify { createPost(payload, listOf(1)) }
    }

    @Test
    fun `a cadence refusal is a 400 that explains it`() = testApplication {
        val verdict = CadenceVerdict(
            1, "creator", Fixtures.now, CadenceRule(4, 90), false,
            listOf("4 posts already in the 24 h around this time."), Fixtures.now + 3.hours,
        )
        coEvery { createPost(any(), any()) } throws CadenceViolationException(listOf(verdict))

        val error = assertFailsWith<ClientRequestException> {
            client().posts.create(PostRequest(caption = "x", mediaIds = listOf(5), accountIds = listOf(1)))
        }
        assertEquals(HttpStatusCode.BadRequest, error.response.status)
    }

    @Test
    fun `an unknown trial reel strategy is a 400`() = testApplication {
        val error = assertFailsWith<ClientRequestException> {
            client().posts.create(PostRequest(caption = "x", mediaIds = listOf(5), trialReel = "SOMETIMES"))
        }
        assertEquals(HttpStatusCode.BadRequest, error.response.status)
    }

    @Test
    fun `deleting a live post is a 409`() = testApplication {
        coEvery { deletePost(10) } throws PostLockedException("This post has publications that are live.")

        val error = assertFailsWith<ClientRequestException> { client().posts.delete(10) }
        assertEquals(HttpStatusCode.Conflict, error.response.status)
    }

    @Test
    fun `cancels a post`() = testApplication {
        coEvery { cancelPost(10, null) } returns Fixtures.detail

        assertEquals(10, client().posts.cancel(10).id)
    }

    @Test
    fun `creates and lists comment triggers`() = testApplication {
        coEvery { createTrigger(CommentTriggerPayload(10, "GUIDE", "Here it is", "Sent you a DM!")) } returns Fixtures.trigger
        coEvery { listTriggers(10) } returns listOf(Fixtures.trigger)

        val client = client()
        val created = client.posts.createTrigger(10, TriggerRequest("GUIDE", "Here it is", "Sent you a DM!"))
        assertEquals("GUIDE", created.keyword)
        assertEquals(listOf(60L), client.posts.triggers(10).triggers.map { it.id })
    }

    @Test
    fun `an invalid trigger is a 400 with the reason`() = testApplication {
        coEvery { createTrigger(any()) } throws InvalidTriggerException("TikTok does not support private replies.")

        val error = assertFailsWith<ClientRequestException> {
            client().posts.createTrigger(10, TriggerRequest("GUIDE", "Here it is"))
        }
        assertEquals(HttpStatusCode.BadRequest, error.response.status)
    }
}
