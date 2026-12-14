package me.nathanfallet.reelay.infrastructure.platforms.tiktok

import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import me.nathanfallet.reelay.domain.models.accounts.Account
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.accounts.AccountTokens
import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.models.media.MediaKind
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.posts.Post
import me.nathanfallet.reelay.domain.models.posts.PostOptions
import me.nathanfallet.reelay.domain.models.publications.*
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.infrastructure.platforms.ScriptedHttp
import me.nathanfallet.reelay.infrastructure.platforms.ZeroMediaStorage
import me.nathanfallet.reelay.infrastructure.platforms.runtimeSettings
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** The TikTok adapter against scripted TikTok APIs: inbox drafts followed to the posted video, and its counts. */
class TikTokAdapterTest {

    private var now = Instant.parse("2026-12-01T10:00:00Z")
    private val clock = object : Clock {
        override fun now() = now
    }
    private val http = ScriptedHttp()
    private val storage = ZeroMediaStorage()
    private val adapter = TikTokAdapter(
        http.client,
        runtimeSettings(Setting.TIKTOK_CLIENT_KEY to "client-key", Setting.TIKTOK_CLIENT_SECRET to "client-secret"),
        storage,
        clock = clock,
    )

    private val account = Account(
        1, Platform.TIKTOK, "open-1", "creator", null, null, AccountStatus.CONNECTED, null, null, null, null, null, now, now,
    )
    private val tokens = AccountTokens("secret-token", "refresh-1")

    private fun video(size: Long) = MediaAsset(1, MediaKind.VIDEO, "clip.mp4", "video/mp4", size, "sha", 20.0, 1080, 1920, "key-1", now)

    private fun request(size: Long = 1000, progress: String? = null): PublishRequest {
        val post = Post(1, null, "Hello", listOf("fyp"), listOf(1), null, null, PostOptions(), null, now, now)
        val publication = Publication(
            1, 1, 1, Platform.TIKTOK, PublicationMethod.INBOX_DRAFT, PublicationState.PUBLISHING, now,
            null, null, null, null, 0, null, progress, 0, null, null, now, now,
        )
        return PublishRequest(post, publication, listOf(PublishMedia(video(size), null)), null, progress)
    }

    private fun ok(data: String) = """{"data":$data,"error":{"code":"ok","message":"","log_id":"l"}}"""

    @Test
    fun `the authorization URL uses the client key and comma-separated scopes`() = runTest {
        val url = Url(adapter.authorizationRequest("https://reelay.example/oauth/tiktok/callback", "xyz").url)

        assertEquals("www.tiktok.com", url.host)
        assertEquals("client-key", url.parameters["client_key"])
        assertEquals(TikTokAdapter.SCOPES.joinToString(","), url.parameters["scope"])
        assertEquals("code", url.parameters["response_type"])
    }

    @Test
    fun `connecting exchanges the code and reads the user`() = runTest {
        with(http) {
            on(HttpMethod.Post, "/v2/oauth/token/") {
                json("""{"access_token":"access","expires_in":86400,"refresh_token":"refresh","refresh_expires_in":31536000,"open_id":"open-1","scope":"user.info.basic,user.info.profile,video.upload,video.list","token_type":"Bearer"}""")
            }
            on(HttpMethod.Get, "/v2/user/info/") { json(ok("""{"user":{"open_id":"open-1","display_name":"Creator","username":"creator","avatar_url":"https://tt.example/a.jpg"}}""")) }
        }

        val connected = adapter.completeAuthorization("the-code", "https://reelay.example/cb", null).single()

        assertEquals("open-1", connected.remoteId)
        assertEquals("creator", connected.username)
        assertEquals(listOf("user.info.basic", "user.info.profile", "video.upload", "video.list"), connected.tokens.scopes)
        assertEquals(now + 86400.seconds, connected.tokens.accessTokenExpiresAt)
        assertEquals("client-key", http.calls[0].form["client_key"])
        assertEquals("authorization_code", http.calls[0].form["grant_type"])
    }

    @Test
    fun `a refresh stores the rotated refresh token, a revoked one asks to reconnect`() = runTest {
        with(http) {
            on(HttpMethod.Post, "/v2/oauth/token/") { json("""{"access_token":"new","expires_in":86400,"refresh_token":"refresh-2","scope":"video.list"}""") }
            on(HttpMethod.Post, "/v2/oauth/token/") { json("""{"error":"invalid_grant","error_description":"Refresh token is invalid or expired."}""", HttpStatusCode.BadRequest) }
        }

        assertEquals("refresh-2", adapter.refreshTokens(account, tokens).refreshToken)
        assertEquals("refresh-1", http.calls[0].form["refresh_token"])
        assertFailsWith<PlatformException.AuthExpired> { adapter.refreshTokens(account, tokens) }
    }

    @Test
    fun `a draft is uploaded in sequential chunks, the last one taking the remainder`() = runTest {
        val size = TikTokAdapter.CHUNK_BYTES * 2 + 5 * 1024 * 1024
        with(http) {
            on(HttpMethod.Post, "/v2/post/publish/inbox/video/init/") { json(ok("""{"publish_id":"p-1","upload_url":"https://upload.example/u-1"}""")) }
            on(HttpMethod.Put, "/u-1") { respond("", HttpStatusCode.PartialContent) }
            on(HttpMethod.Put, "/u-1") { respond("", HttpStatusCode.Created) }
        }

        val outcome = assertIs<PublishOutcome.InProgress>(adapter.publish(account, tokens, request(size)))

        val source = Json.parseToJsonElement(http.calls[0].body).jsonObject["source_info"]!!.jsonObject
        assertEquals("FILE_UPLOAD", source["source"]!!.jsonPrimitive.content)
        assertEquals(size, source["video_size"]!!.jsonPrimitive.long)
        assertEquals(TikTokAdapter.CHUNK_BYTES, source["chunk_size"]!!.jsonPrimitive.long)
        assertEquals(2L, source["total_chunk_count"]!!.jsonPrimitive.long)
        assertEquals("bytes 0-${TikTokAdapter.CHUNK_BYTES - 1}/$size", http.calls[1].headers[HttpHeaders.ContentRange])
        assertEquals("bytes ${TikTokAdapter.CHUNK_BYTES}-${size - 1}/$size", http.calls[2].headers[HttpHeaders.ContentRange])
        assertEquals("video/mp4", http.calls[2].contentType)
        assertNull(http.calls[1].headers[HttpHeaders.Authorization], "the upload URL carries its own authorization")
        assertEquals("p-1", Json.parseToJsonElement(outcome.progress).jsonObject["publishId"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a small video is one chunk of its own size`() = runTest {
        with(http) {
            on(HttpMethod.Post, "/v2/post/publish/inbox/video/init/") { json(ok("""{"publish_id":"p-1","upload_url":"https://upload.example/u-1"}""")) }
            on(HttpMethod.Put, "/u-1") { respond("", HttpStatusCode.Created) }
        }

        adapter.publish(account, tokens, request(1000))

        val source = Json.parseToJsonElement(http.calls[0].body).jsonObject["source_info"]!!.jsonObject
        assertEquals(1000L, source["chunk_size"]!!.jsonPrimitive.long)
        assertEquals(1L, source["total_chunk_count"]!!.jsonPrimitive.long)
    }

    @Test
    fun `a draft in the inbox is followed until TikTok gives the public video`() = runTest {
        with(http) {
            on(HttpMethod.Post, "/v2/post/publish/status/fetch/") { json(ok("""{"status":"SEND_TO_USER_INBOX"}""")) }
        }

        val awaiting = assertIs<PublishOutcome.AwaitingCreator>(adapter.publish(account, tokens, request(progress = """{"publishId":"p-1"}""")))
        assertEquals(10.minutes, awaiting.checkAfter)
        assertContains(awaiting.message, "inbox")
        assertEquals("""{"publish_id":"p-1"}""", http.calls[0].body)

        now += 2.minutes.plus(1.days)
        with(http) {
            on(HttpMethod.Post, "/v2/post/publish/status/fetch/") { json(ok("""{"status":"PUBLISH_COMPLETE","publicaly_available_post_id":[7300000000000000001]}""")) }
            on(HttpMethod.Post, "/v2/video/query/") {
                json(ok("""{"videos":[{"id":"7300000000000000001","create_time":1764590400,"share_url":"https://www.tiktok.com/@creator/video/7300000000000000001"}]}"""))
            }
        }

        val published = assertIs<PublishOutcome.Published>(adapter.publish(account, tokens, request(progress = awaiting.progress)))
        assertEquals("7300000000000000001", published.remoteId)
        assertEquals(Instant.fromEpochSeconds(1764590400), published.publishedAt)
        assertEquals("""{"filters":{"video_ids":["7300000000000000001"]}}""", http.calls.last().body)
    }

    @Test
    fun `a draft never posted stops being checked after a week`() = runTest {
        val sent = now
        now += 8.days
        with(http) { on(HttpMethod.Post, "/v2/post/publish/status/fetch/") { json(ok("""{"status":"SEND_TO_USER_INBOX"}""")) } }

        val progress = """{"publishId":"p-1","inboxAt":${sent.epochSeconds}}"""
        val awaiting = assertIs<PublishOutcome.AwaitingCreator>(adapter.publish(account, tokens, request(progress = progress)))

        assertNull(awaiting.checkAfter)
        assertContains(awaiting.message, "stopped looking")
    }

    @Test
    fun `a failed draft says why, and TikTok's own hiccups are retried`() = runTest {
        with(http) {
            on(HttpMethod.Post, "/v2/post/publish/status/fetch/") { json(ok("""{"status":"FAILED","fail_reason":"duration_check_failed"}""")) }
            on(HttpMethod.Post, "/v2/post/publish/status/fetch/") { json(ok("""{"status":"FAILED","fail_reason":"internal"}""")) }
        }

        val rejected = assertFailsWith<PlatformException.Rejected> { adapter.publish(account, tokens, request(progress = """{"publishId":"p-1"}""")) }
        assertContains(rejected.message.orEmpty(), "duration_check_failed")
        assertFailsWith<PlatformException.Transient> { adapter.publish(account, tokens, request(progress = """{"publishId":"p-1"}""")) }
    }

    @Test
    fun `too many pending drafts wait instead of failing`() = runTest {
        with(http) {
            on(HttpMethod.Post, "/v2/post/publish/inbox/video/init/") {
                json("""{"error":{"code":"spam_risk_too_many_pending_share","message":"Too many pending shares.","log_id":"l"}}""", HttpStatusCode.Forbidden)
            }
        }

        assertFailsWith<PlatformException.RateLimited> { adapter.publish(account, tokens, request()) }
    }

    @Test
    fun `metrics are the Display API counts, and a private video has none`() = runTest {
        with(http) {
            on(HttpMethod.Post, "/v2/video/query/") {
                json(ok("""{"videos":[{"id":"73","view_count":5400,"like_count":300,"comment_count":12,"share_count":9}]}"""))
            }
            on(HttpMethod.Post, "/v2/video/query/") { json(ok("""{"videos":[]}""")) }
        }
        val publication = request().publication.copy(remoteId = "73")

        val metrics = adapter.fetchMetrics(account, tokens, publication)

        assertEquals(5400L, metrics.views)
        assertEquals(300L, metrics.likes)
        assertEquals(12L, metrics.comments)
        assertEquals(9L, metrics.shares)
        assertNull(metrics.saves)
        assertNull(metrics.averageWatchTimeSeconds)
        assertContains(http.calls[0].query["fields"].orEmpty(), "view_count")
        assertFailsWith<PlatformException.Rejected> { adapter.fetchMetrics(account, tokens, publication) }
    }

    @Test
    fun `a video is recognized from its link or id`() {
        assertEquals("7300000000000000001", TikTokAdapter.videoId("https://www.tiktok.com/@creator/video/7300000000000000001?lang=en"))
        assertEquals("7300000000000000001", TikTokAdapter.videoId("7300000000000000001"))
        assertNull(TikTokAdapter.videoId("https://example.com/hello"))
    }


    @Test
    fun `listPublished pages through the public videos and stops at the last import`() = runTest {
        with(http) {
            on(HttpMethod.Post, "/v2/video/list/") {
                json(ok("""{"videos":[{"id":"v3","title":"","video_description":"Newest #fyp","create_time":1764500000,"share_url":"https://www.tiktok.com/@creator/video/v3"}],"cursor":1764500000000,"has_more":true}"""))
            }
            on(HttpMethod.Post, "/v2/video/list/") {
                json(ok("""{"videos":[{"id":"v2","video_description":"Middle","create_time":1764400000},{"id":"v1","video_description":"Old","create_time":1700000000}],"cursor":1700000000000,"has_more":true}"""))
            }
        }

        val listed = adapter.listPublished(account, tokens, after = Instant.fromEpochSeconds(1764000000))

        assertEquals(listOf("v3", "v2"), listed.map { it.remoteId }, "stops at the first video already imported")
        assertEquals("Newest #fyp", listed[0].caption)
        assertEquals("https://www.tiktok.com/@creator/video/v3", listed[0].remoteUrl)
        assertEquals(Instant.fromEpochSeconds(1764400000), listed[1].publishedAt)
        assertEquals("""{"max_count":20}""", http.calls[0].body)
        assertEquals("""{"max_count":20,"cursor":1764500000000}""", http.calls[1].body)
        assertTrue(http.calls[0].query["fields"]!!.contains("video_description"))
        assertEquals(2, http.calls.size)
    }

}
