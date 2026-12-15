package me.nathanfallet.reelay.presentation.routes.webhooks

import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.routing.routing
import io.ktor.server.testing.*
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import me.nathanfallet.reelay.domain.models.comments.CommentNotification
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.repositories.SettingsRepository
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import me.nathanfallet.reelay.domain.usecases.comments.QueueCommentNotificationsUseCase
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class InstagramWebhookRoutesTest {

    private val now = Instant.parse("2026-12-15T20:00:00Z")
    private val settings = mockk<SettingsRepository>().also { repository ->
        coEvery { repository.get(any()) } returns null
        coEvery { repository.get(Setting.INSTAGRAM_WEBHOOK_VERIFY_TOKEN) } returns "verify-me"
        coEvery { repository.get(Setting.INSTAGRAM_APP_SECRET) } returns "app-secret"
    }
    private val queue = mockk<QueueCommentNotificationsUseCase>(relaxed = true)

    private fun ApplicationTestBuilder.serve() = application {
        routing { instagramWebhookRoutes(InstagramWebhookRoutesDependencies(queue, RuntimeSettings(settings))) }
    }

    private fun sign(body: String, secret: String = "app-secret") = "sha256=" +
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(secret.toByteArray(), "HmacSHA256")) }
            .doFinal(body.toByteArray()).joinToString("") { "%02x".format(it) }

    private val unifiedLogin = """
        {"object":"instagram","entry":[{"id":"17841400000000001","time":1765828800,"changes":[{"field":"comments",
        "value":{"from":{"id":"990","username":"someone"},"comment_id":"18000000000000042","parent_id":null,
        "text":"Sauce stp","media":{"id":"18000000000000139","media_product_type":"REELS"}}}]}]}
    """.trimIndent()

    private val instagramLogin = """
        {"object":"instagram","entry":[{"id":"17841400000000001","time":1765828800000,"field":"comments",
        "value":{"id":"18000000000000043","from":{"id":"991","username":"other"},"text":"recette ?",
        "media":{"id":"18000000000000139"},"parent_id":"18000000000000042"}}]}
    """.trimIndent()

    @Test
    fun `answers Meta's verification only with the right verify token`() = testApplication {
        serve()
        val ok = client.get("/webhooks/instagram?hub.mode=subscribe&hub.verify_token=verify-me&hub.challenge=1158201444")
        assertEquals(HttpStatusCode.OK, ok.status)
        assertEquals("1158201444", ok.bodyAsText())

        val wrong = client.get("/webhooks/instagram?hub.mode=subscribe&hub.verify_token=nope&hub.challenge=1")
        assertEquals(HttpStatusCode.Forbidden, wrong.status)
    }

    @Test
    fun `queues the comments of a signed notification`() = testApplication {
        serve()
        val queued = slot<List<CommentNotification>>()
        coEvery { queue(capture(queued)) } returns 1

        val response = client.post("/webhooks/instagram") {
            header("X-Hub-Signature-256", sign(unifiedLogin))
            contentType(ContentType.Application.Json)
            setBody(unifiedLogin)
        }

        assertEquals(HttpStatusCode.OK, response.status)
        val notification = queued.captured.single()
        assertEquals("18000000000000139", notification.mediaRemoteId)
        assertEquals("18000000000000042", notification.comment.remoteId)
        assertEquals("Sauce stp", notification.comment.text)
    }

    @Test
    fun `refuses a notification whose signature does not match`() = testApplication {
        serve()
        val response = client.post("/webhooks/instagram") {
            header("X-Hub-Signature-256", sign(unifiedLogin, secret = "someone-else"))
            contentType(ContentType.Application.Json)
            setBody(unifiedLogin)
        }

        assertEquals(HttpStatusCode.Forbidden, response.status)
        coVerify(exactly = 0) { queue(any()) }
    }

    @Test
    fun `checks the signature against the exact bytes`() {
        assertTrue(validSignature(unifiedLogin.toByteArray(), sign(unifiedLogin), "app-secret"))
        assertFalse(validSignature("$unifiedLogin ".toByteArray(), sign(unifiedLogin), "app-secret"))
        assertFalse(validSignature(unifiedLogin.toByteArray(), null, "app-secret"))
    }

    @Test
    fun `reads both payload shapes`() {
        val unified = parseInstagramComments(Json.parseToJsonElement(unifiedLogin).jsonObject, now).single()
        assertEquals("17841400000000001", unified.accountRemoteId)
        assertEquals("990", unified.comment.authorRemoteId)
        assertEquals("someone", unified.comment.authorUsername)
        assertEquals(null, unified.comment.parentRemoteId)
        assertEquals(Instant.fromEpochSeconds(1765828800), unified.comment.postedAt)

        val instagram = parseInstagramComments(Json.parseToJsonElement(instagramLogin).jsonObject, now).single()
        assertEquals("18000000000000043", instagram.comment.remoteId)
        assertEquals("18000000000000042", instagram.comment.parentRemoteId)
        assertEquals(Instant.fromEpochMilliseconds(1765828800000), instagram.comment.postedAt)
    }

    @Test
    fun `ignores other objects and fields`() {
        val page = """{"object":"page","entry":[]}"""
        val mentions = """{"object":"instagram","entry":[{"id":"1","time":1,"changes":[{"field":"mentions","value":{}}]}]}"""
        assertEquals(emptyList(), parseInstagramComments(Json.parseToJsonElement(page).jsonObject, now))
        assertEquals(emptyList(), parseInstagramComments(Json.parseToJsonElement(mentions).jsonObject, now))
    }

}
