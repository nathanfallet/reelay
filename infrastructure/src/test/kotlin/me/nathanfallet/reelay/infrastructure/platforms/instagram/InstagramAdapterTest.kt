package me.nathanfallet.reelay.infrastructure.platforms.instagram

import io.ktor.client.*
import io.ktor.client.engine.mock.*
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.http.*
import io.ktor.http.content.*
import io.ktor.utils.io.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import me.nathanfallet.reelay.domain.models.accounts.*
import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.models.media.MediaKind
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.posts.Post
import me.nathanfallet.reelay.domain.models.posts.PostOptions
import me.nathanfallet.reelay.domain.models.posts.TrialReelStrategy
import me.nathanfallet.reelay.domain.models.publications.*
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.repositories.SettingsRepository
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** The Instagram adapter against a scripted Graph API: what it sends, and how it reads the answers. */
class InstagramAdapterTest {

    private val now = Instant.parse("2026-12-01T10:00:00Z")
    private val clock = object : Clock {
        override fun now() = now
    }

    private class Settings(private val values: Map<Setting, String>) : SettingsRepository {
        override suspend fun get(setting: Setting) = values[setting]
        override suspend fun storedKeys() = values.keys
        override suspend fun set(setting: Setting, value: String?) = Unit
    }

    /** A recorded request: method, path, query and form/JSON body. */
    data class Call(
        val method: HttpMethod, val path: String, val query: Parameters, val body: String, val authorization: String?,
        val host: String = "",
    )

    private val calls = mutableListOf<Call>()
    private val responses = ArrayDeque<Pair<(Call) -> Boolean, MockRequestHandleScope.(Call) -> HttpResponseData>>()

    private fun on(method: HttpMethod, path: String, respond: MockRequestHandleScope.(Call) -> HttpResponseData) {
        responses += ({ c: Call -> c.method == method && c.path == path } to respond)
    }

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK, headers: Headers = Headers.Empty) =
        respond(body, status, Headers.build {
            appendAll(headers)
            append(HttpHeaders.ContentType, "application/json")
        })

    private val engine = MockEngine { request ->
        val body = when (val content = request.body) {
            is TextContent -> content.text
            is FormDataContent -> content.formData.formUrlEncode()
            is OutgoingContent.ByteArrayContent -> content.bytes().decodeToString()
            else -> ""
        }
        val call = Call(
            request.method, request.url.encodedPath, request.url.parameters, body, request.headers[HttpHeaders.Authorization],
            request.url.host,
        )
        calls += call
        val index = responses.indexOfFirst { it.first(call) }
        check(index >= 0) { "Unexpected call ${call.method.value} ${call.path}" }
        responses.removeAt(index).second(this, call)
    }

    private fun adapter(extra: Map<Setting, String> = emptyMap()): InstagramAdapter {
        val httpClient = HttpClient(engine)
        val settings = RuntimeSettings(
            Settings(mapOf(Setting.INSTAGRAM_APP_ID to "app-id", Setting.INSTAGRAM_APP_SECRET to "app-secret") + extra)
        )
        return InstagramAdapter(httpClient, settings, InstagramGraph(httpClient, settings), clock)
    }

    private val adapter = adapter()

    /** An adapter set up for Unified login (a Meta app with a configuration ID). */
    private val unified = adapter(mapOf(Setting.INSTAGRAM_CONFIG_ID to "config-42"))
    private val unifiedTokens = AccountTokens("system-user-token", kind = InstagramAdapter.UNIFIED)

    private val account = Account(
        1, Platform.INSTAGRAM, "1784", "creator", null, null, AccountStatus.CONNECTED, null, null, null, null, null, now, now,
    )
    private val tokens = AccountTokens("secret-token")

    private fun asset(id: Long, kind: MediaKind = MediaKind.VIDEO) = MediaAsset(
        id, kind, "f$id", if (kind == MediaKind.VIDEO) "video/mp4" else "image/jpeg", 1000, "sha$id", 20.0, 1080, 1920, "k$id", now,
    )

    private fun request(media: List<MediaAsset>, options: PostOptions = PostOptions(), progress: String? = null): PublishRequest {
        val post = Post(1, null, "Hello", listOf("reels"), media.map { it.id }, null, 1500, options, null, now, now)
        val publication = Publication(
            1, 1, 1, Platform.INSTAGRAM, PublicationMethod.API_DIRECT, PublicationState.PUBLISHING, now,
            null, null, null, null, 0, null, progress, 0, null, null, now, now,
        )
        return PublishRequest(post, publication, media.map { PublishMedia(it, "https://reelay.example/media-files/${it.id}") }, null, progress)
    }

    @Test
    fun `connecting exchanges the code for a long-lived token and reads the profile`() = runTest {
        on(HttpMethod.Post, "/oauth/access_token") { json("""{"data":[{"access_token":"short","user_id":"1784","permissions":"instagram_business_basic,instagram_business_content_publish"}]}""") }
        on(HttpMethod.Get, "/access_token") { json("""{"access_token":"long","token_type":"bearer","expires_in":5184000}""") }
        on(HttpMethod.Get, "/v27.0/me") { json("""{"user_id":"1784","username":"creator","name":"Creator","id":"999"}""") }

        val connected = adapter.completeAuthorization("the-code#_", "https://reelay.example/oauth/instagram/callback", null).single()

        assertEquals("1784", connected.remoteId)
        assertEquals("creator", connected.username)
        assertEquals("long", connected.tokens.accessToken)
        assertEquals(Instant.parse("2027-01-30T10:00:00Z"), connected.tokens.accessTokenExpiresAt)
        assertEquals(listOf("instagram_business_basic", "instagram_business_content_publish"), connected.tokens.scopes)
        assertTrue(calls[0].body.contains("code=the-code&") || calls[0].body.endsWith("code=the-code"), "the trailing #_ is stripped")
        assertEquals("ig_exchange_token", calls[1].query["grant_type"])
        assertEquals("Bearer long", calls[2].authorization)
    }

    @Test
    fun `the authorization URL asks for every scope reelay uses`() = runTest {
        val url = Url(adapter.authorizationRequest("https://reelay.example/oauth/instagram/callback", "xyz").url)

        assertEquals("www.instagram.com", url.host)
        assertEquals("app-id", url.parameters["client_id"])
        assertEquals("xyz", url.parameters["state"])
        assertEquals(InstagramAdapter.SCOPES.joinToString(","), url.parameters["scope"])
    }

    @Test
    fun `a reel is a container with its options, polled until ready, then published`() = runTest {
        on(HttpMethod.Post, "/v27.0/me/media") { json("""{"id":"container-1"}""") }
        val options = PostOptions(aiGenerated = true, trialReel = TrialReelStrategy.SS_PERFORMANCE, shareToFeed = false)

        val created = adapter.publish(account, tokens, request(listOf(asset(1)), options)) as PublishOutcome.InProgress

        val form = parseQueryString(calls.single().body)
        assertEquals("REELS", form["media_type"])
        assertEquals("https://reelay.example/media-files/1", form["video_url"])
        assertEquals("Hello\n\n#reels", form["caption"])
        assertEquals("false", form["share_to_feed"])
        assertEquals("1500", form["thumb_offset"])
        assertEquals("""{"graduation_strategy":"SS_PERFORMANCE"}""", form["trial_params"])
        assertEquals("true", form["is_ai_generated"])

        on(HttpMethod.Get, "/v27.0/container-1") { json("""{"status_code":"IN_PROGRESS"}""") }
        val waiting = adapter.publish(account, tokens, request(listOf(asset(1)), options, created.progress))
        assertIs<PublishOutcome.InProgress>(waiting)

        on(HttpMethod.Get, "/v27.0/container-1") { json("""{"status_code":"FINISHED"}""") }
        on(HttpMethod.Post, "/v27.0/me/media_publish") { json("""{"id":"media-1"}""") }
        on(HttpMethod.Get, "/v27.0/media-1") { json("""{"permalink":"https://www.instagram.com/reel/ABC/","timestamp":"2026-12-01T10:05:00+0000"}""") }
        val published = adapter.publish(account, tokens, request(listOf(asset(1)), options, created.progress))

        assertEquals(PublishOutcome.Published("media-1", "https://www.instagram.com/reel/ABC/", Instant.parse("2026-12-01T10:05:00Z")), published)
        assertEquals("creation_id=container-1", calls.first { it.path.endsWith("media_publish") }.body)
    }

    @Test
    fun `a carousel creates its items, waits for them, then creates the parent`() = runTest {
        on(HttpMethod.Post, "/v27.0/me/media") { json("""{"id":"child-1"}""") }
        on(HttpMethod.Post, "/v27.0/me/media") { json("""{"id":"child-2"}""") }
        val media = listOf(asset(1, MediaKind.IMAGE), asset(2))

        val step1 = adapter.publish(account, tokens, request(media)) as PublishOutcome.InProgress
        val image = parseQueryString(calls[0].body)
        val video = parseQueryString(calls[1].body)
        assertEquals("true", image["is_carousel_item"])
        assertEquals("https://reelay.example/media-files/1", image["image_url"])
        assertEquals("VIDEO", video["media_type"])

        on(HttpMethod.Get, "/v27.0/child-1") { json("""{"status_code":"FINISHED"}""") }
        on(HttpMethod.Get, "/v27.0/child-2") { json("""{"status_code":"FINISHED"}""") }
        on(HttpMethod.Post, "/v27.0/me/media") { json("""{"id":"parent"}""") }
        val step2 = adapter.publish(account, tokens, request(media, progress = step1.progress)) as PublishOutcome.InProgress

        val parent = parseQueryString(calls.last().body)
        assertEquals("CAROUSEL", parent["media_type"])
        assertEquals("child-1,child-2", parent["children"])
        assertTrue(step2.progress.contains("parent"))
    }

    @Test
    fun `a container in error fails with Instagram's reason`() = runTest {
        on(HttpMethod.Get, "/v27.0/container-1") { json("""{"status_code":"ERROR","status":"Error: Media format not supported 2207026"}""") }

        val error = assertFailsWith<PlatformException.Rejected> {
            adapter.publish(account, tokens, request(listOf(asset(1)), progress = """{"container":"container-1"}"""))
        }

        assertTrue(error.message!!.contains("2207026"))
    }

    @Test
    fun `errors are classified, with the wait Meta announces`() = runTest {
        on(HttpMethod.Get, "/v27.0/m1") {
            json(
                """{"error":{"message":"Application request limit reached","code":80002}}""",
                HttpStatusCode.BadRequest,
                headersOf("X-Business-Use-Case-Usage", """{"1784":[{"type":"instagram","call_count":100,"estimated_time_to_regain_access":7}]}"""),
            )
        }
        on(HttpMethod.Get, "/v27.0/m2") { json("""{"error":{"message":"Error validating access token","code":190}}""", HttpStatusCode.BadRequest) }
        on(HttpMethod.Get, "/v27.0/m3") { json("""{"error":{"message":"Please retry","code":2,"is_transient":true}}""", HttpStatusCode.InternalServerError) }
        fun publication(id: String) = request(listOf(asset(1))).publication.copy(remoteId = id)

        val limited = assertFailsWith<PlatformException.RateLimited> { adapter.fetchMetrics(account, tokens, publication("m1")) }
        assertEquals(7.minutes, limited.retryAfter)
        assertFailsWith<PlatformException.AuthExpired> { adapter.fetchMetrics(account, tokens, publication("m2")) }
        assertFailsWith<PlatformException.Transient> { adapter.fetchMetrics(account, tokens, publication("m3")) }
    }

    @Test
    fun `a network failure never exposes the request URL or the token`() = runTest {
        val failing = HttpClient(MockEngine { throw java.io.IOException("connect to https://graph.instagram.com/?access_token=secret-token failed") })
        val settings = RuntimeSettings(Settings(emptyMap()))
        val offline = InstagramAdapter(failing, settings, InstagramGraph(failing, settings), clock)

        val error = assertFailsWith<PlatformException.Transient> {
            offline.replyToComment(account, tokens, "c1", "Thanks!")
        }

        assertFalse(error.message!!.contains("secret-token"))
    }

    @Test
    fun `insights map units, and a metric without data stays unknown`() = runTest {
        on(HttpMethod.Get, "/v27.0/media-1") { json("""{"media_type":"VIDEO","like_count":12,"comments_count":3}""") }
        on(HttpMethod.Get, "/v27.0/media-1/insights") {
            json(
                """{"data":[
                    {"name":"views","period":"lifetime","values":[{"value":1500}]},
                    {"name":"reach","period":"lifetime","values":[{"value":1200}]},
                    {"name":"ig_reels_avg_watch_time","values":[{"value":4200}]},
                    {"name":"reels_skip_rate","total_value":{"value":35.5}}
                ]}"""
            )
        }

        val metrics = adapter.fetchMetrics(account, tokens, request(listOf(asset(1))).publication.copy(remoteId = "media-1"))

        assertEquals(1500, metrics.views)
        assertEquals(1200, metrics.reach)
        assertEquals(4.2, metrics.averageWatchTimeSeconds)
        assertEquals(0.355, metrics.skipRate)
        assertEquals(12, metrics.likes, "falls back on the media's own counters")
        assertNull(metrics.shares, "no data is unknown, not zero")
        assertEquals(InstagramAdapter.REEL_METRICS.joinToString(","), calls[1].query["metric"])
    }

    @Test
    fun `a refused batch of insights is asked metric by metric`() = runTest {
        on(HttpMethod.Get, "/v27.0/media-1") { json("""{"media_type":"CAROUSEL_ALBUM"}""") }
        on(HttpMethod.Get, "/v27.0/media-1/insights") { json("""{"error":{"message":"metric not supported","code":100}}""", HttpStatusCode.BadRequest) }
        InstagramAdapter.CAROUSEL_METRICS.forEach { name ->
            on(HttpMethod.Get, "/v27.0/media-1/insights") {
                if (name == "views") json("""{"data":[{"name":"views","values":[{"value":42}]}]}""")
                else json("""{"error":{"message":"metric not supported","code":100}}""", HttpStatusCode.BadRequest)
            }
        }

        val metrics = adapter.fetchMetrics(account, tokens, request(listOf(asset(1))).publication.copy(remoteId = "media-1"))

        assertEquals(42, metrics.views)
        assertNull(metrics.reach)
        assertFalse(metrics.raw!!.contains("insightsRefused"), "some insights came back: no refusal to report")
    }

    @Test
    fun `insights refused altogether keep Meta's reason with the reading`() = runTest {
        on(HttpMethod.Get, "/v27.0/media-1") { json("""{"media_type":"VIDEO","like_count":5,"comments_count":1}""") }
        val refused = """{"error":{"message":"(#10) Application does not have permission for this action","code":10}}"""
        repeat(InstagramAdapter.REEL_METRICS.size + 1) {
            on(HttpMethod.Get, "/v27.0/media-1/insights") { json(refused, HttpStatusCode.Forbidden) }
        }

        val metrics = adapter.fetchMetrics(account, tokens, request(listOf(asset(1))).publication.copy(remoteId = "media-1"))

        assertEquals(5, metrics.likes)
        assertNull(metrics.views)
        assertTrue(metrics.raw!!.contains("Application does not have permission"), metrics.raw)
    }

    @Test
    fun `comments come with their replies, across pages`() = runTest {
        on(HttpMethod.Get, "/v27.0/media-1/comments") {
            json(
                """{"data":[{"id":"c1","text":"LINK","timestamp":"2026-12-01T10:10:00+0000","username":"fan","from":{"id":"u1","username":"fan"},
                    "replies":{"data":[{"id":"r1","text":"Sent!","timestamp":"2026-12-01T10:11:00+0000","username":"creator"}]}}],
                   "paging":{"next":"https://graph.instagram.com/v27.0/media-1/comments?after=abc"}}"""
            )
        }
        on(HttpMethod.Get, "/v27.0/media-1/comments") { json("""{"data":[{"id":"c2","text":"Nice","timestamp":"2026-12-01T09:00:00+0000","username":"other"}]}""") }

        val comments = adapter.fetchComments(account, tokens, request(listOf(asset(1))).publication.copy(remoteId = "media-1"))

        assertEquals(listOf("c1", "r1", "c2"), comments.map { it.remoteId })
        assertEquals("c1", comments[1].parentRemoteId)
        assertEquals("u1", comments[0].authorRemoteId)
        assertEquals("abc", calls[1].query["after"])
    }

    @Test
    fun `a private reply answers the comment in a DM`() = runTest {
        on(HttpMethod.Post, "/v27.0/me/messages") { json("""{"recipient_id":"u1","message_id":"m-1"}""") }

        val sent = adapter.sendPrivateReply(account, tokens, "c1", "Here is the link")

        assertEquals("m-1", sent.messageId)
        assertEquals("u1", sent.recipientId)
        val body = Json.parseToJsonElement(calls.single().body).jsonObject
        assertEquals("c1", body["recipient"]!!.jsonObject["comment_id"]!!.jsonPrimitive.content)
        assertEquals("Here is the link", body["message"]!!.jsonObject["text"]!!.jsonPrimitive.content)
        assertEquals("Bearer secret-token", calls.single().authorization)
    }

    @Test
    fun `the post is checked against Instagram's limits`() {
        val post = Post(1, null, "x".repeat(2200) + " #a #b", emptyList(), listOf(1), null, null, PostOptions(), null, now, now)

        val problems = adapter.validate(post, listOf(asset(1).copy(durationSeconds = 2.0)))

        assertEquals(2, problems.size)
        assertTrue(problems[0].contains("2,200") || problems[0].contains("2200"))
        assertTrue(problems[1].contains("at least 3 s"))
    }


    // ---- Unified login ----

    @Test
    fun `with a configuration ID, the login goes through Facebook Login for Business`() = runTest {
        val url = Url(unified.authorizationRequest("https://reelay.example/oauth/instagram/callback", "xyz").url)

        assertEquals("www.facebook.com", url.host)
        assertEquals("/dialog/oauth", url.encodedPath)
        assertEquals("app-id", url.parameters["client_id"])
        assertEquals("config-42", url.parameters["config_id"])
        assertEquals("code", url.parameters["response_type"])
        assertEquals("https://reelay.example/oauth/instagram/callback", url.parameters["redirect_uri"])
        assertEquals("xyz", url.parameters["state"])
        assertEquals("login", url.parameters["prompt"], "Instagram login is always offered")
        assertNull(url.parameters["scope"], "the configuration holds the permissions")
    }

    @Test
    fun `a Unified login connects every shared Instagram account with the system-user token`() = runTest {
        on(HttpMethod.Get, "/v27.0/oauth/access_token") { json("""{"access_token":"system-user-token","token_type":"bearer"}""") }
        on(HttpMethod.Get, "/v27.0/me/assigned_instagram_accounts") {
            json("""{"data":[{"id":"1784","username":"brand"},{"id":"1785","username":"other_brand"}]}""")
        }
        on(HttpMethod.Get, "/v27.0/1784") { json("""{"id":"1784","username":"brand","name":"Brand","profile_picture_url":"https://cdn/p.jpg"}""") }
        on(HttpMethod.Get, "/v27.0/1785") { json("""{"error":{"message":"Unsupported get request","code":100}}""", HttpStatusCode.BadRequest) }

        val connected = unified.completeAuthorization("the-code", "https://reelay.example/oauth/instagram/callback", null)

        assertEquals(listOf("1784", "1785"), connected.map { it.remoteId })
        assertEquals(listOf("brand", "other_brand"), connected.map { it.username }, "the list's username when the profile can't be read")
        assertEquals("Brand", connected[0].displayName)
        connected.forEach {
            assertEquals("system-user-token", it.tokens.accessToken)
            assertEquals(InstagramAdapter.UNIFIED, it.tokens.kind)
            assertNull(it.tokens.accessTokenExpiresAt)
        }
        val exchange = calls[0]
        assertEquals("graph.facebook.com", exchange.host)
        assertEquals("app-id", exchange.query["client_id"])
        assertEquals("app-secret", exchange.query["client_secret"])
        assertEquals("the-code", exchange.query["code"])
        assertTrue(calls.drop(1).all { it.host == "graph.facebook.com" && it.authorization == "Bearer system-user-token" })
        assertNull(unified.nextTokenRefresh(connected[0].tokens, now), "a system-user token is never refreshed")
    }

    @Test
    fun `a Unified login that shares no Instagram account is refused`() = runTest {
        on(HttpMethod.Get, "/v27.0/oauth/access_token") { json("""{"access_token":"system-user-token"}""") }
        on(HttpMethod.Get, "/v27.0/me/assigned_instagram_accounts") { json("""{"data":[]}""") }

        val error = assertFailsWith<PlatformException.Rejected> { unified.completeAuthorization("c", "https://reelay.example/cb", null) }
        assertTrue(error.message!!.contains("no Instagram account"))
    }

    @Test
    fun `a configuration without Instagram access explains what to check`() = runTest {
        on(HttpMethod.Get, "/v27.0/oauth/access_token") { json("""{"access_token":"system-user-token"}""") }
        on(HttpMethod.Get, "/v27.0/me/assigned_instagram_accounts") {
            json("""{"error":{"message":"(#100) Requires instagram_basic permission to manage the object","code":100}}""", HttpStatusCode.BadRequest)
        }

        val error = assertFailsWith<PlatformException.Rejected> { unified.completeAuthorization("c", "https://reelay.example/cb", null) }
        assertTrue(error.message!!.contains("API setup with Unified login"))
        assertTrue(error.message!!.contains("instagram_basic permission"), "Meta's own message is kept")
    }

    @Test
    fun `an account connected with Unified login calls graph facebook com with its own id`() = runTest {
        on(HttpMethod.Post, "/v27.0/1784/media") { json("""{"id":"container-1"}""") }
        on(HttpMethod.Post, "/v27.0/1784/messages") { json("""{"recipient_id":"r","message_id":"m-1"}""") }

        unified.publish(account, unifiedTokens, request(listOf(asset(1))))
        val messageId = unified.sendPrivateReply(account, unifiedTokens, "c1", "Here is the link").messageId

        assertEquals("m-1", messageId)
        assertTrue(calls.all { it.host == "graph.facebook.com" && it.authorization == "Bearer system-user-token" })
        assertEquals(unifiedTokens, unified.refreshTokens(account, unifiedTokens))
    }

    @Test
    fun `an account connected with Instagram login keeps graph instagram com and me`() = runTest {
        on(HttpMethod.Post, "/v27.0/me/media") { json("""{"id":"container-1"}""") }

        unified.publish(account, tokens, request(listOf(asset(1))))

        assertEquals("graph.instagram.com", calls.single().host)
    }

    @Test
    fun `the account's followers are read on the host of its login`() = runTest {
        on(HttpMethod.Get, "/v27.0/1784") { json("""{"followers_count":1520,"follows_count":12,"media_count":84,"id":"1784"}""") }
        on(HttpMethod.Get, "/v27.0/me") { json("""{"followers_count":900,"media_count":10}""") }

        val unifiedStats = unified.fetchAccountStats(account, unifiedTokens)
        val instagramStats = adapter.fetchAccountStats(account, tokens)

        assertEquals(AccountStats(1520, 12, 84), unifiedStats)
        assertEquals(AccountStats(900, null, 10), instagramStats)
        assertEquals("followers_count,follows_count,media_count", calls[0].query["fields"])
        assertEquals(listOf("graph.facebook.com", "graph.instagram.com"), calls.map { it.host })
    }

    @Test
    fun `another professional account is read through Business Discovery, views included`() = runTest {
        on(HttpMethod.Get, "/v27.0/1784") {
            json(
                """{"business_discovery":{"username":"creator.one","name":"Creator One","followers_count":52000,"media_count":120,
                "media":{"data":[{"id":"m1","caption":"Hit","media_type":"VIDEO","permalink":"https://www.instagram.com/reel/AbC1/",
                "timestamp":"2026-12-10T18:00:00+0000","like_count":250,"comments_count":12,"view_count":5000},
                {"id":"m2","media_type":"IMAGE","permalink":"https://www.instagram.com/p/XyZ2/","timestamp":"2026-12-09T08:00:00+0000",
                "comments_count":3}]}},"id":"1784"}"""
            )
        }

        val found = unified.discoverAccount(account, unifiedTokens, "creator.one")

        assertEquals("Creator One", found.name)
        assertEquals(52_000, found.followers)
        assertEquals(listOf(5000L, null), found.media.map { it.views })
        assertEquals(null, found.media[1].likes, "hidden likes stay absent")
        assertEquals("", found.media[1].caption)
        val fields = calls.single().query["fields"]!!
        assertTrue(fields.startsWith("business_discovery.username(creator.one){"))
        assertTrue("media.limit(50){" in fields && "view_count" in fields)
        assertEquals("graph.facebook.com", calls.single().host)
    }

    @Test
    fun `a refused Business Discovery says why, and points at the login on an Instagram login`() = runTest {
        on(HttpMethod.Get, "/v27.0/me") {
            json("""{"error":{"message":"Invalid user id","code":110,"error_subcode":2207013}}""", HttpStatusCode.BadRequest)
        }

        val error = assertFailsWith<PlatformException.Rejected> { adapter.discoverAccount(account, tokens, "private.person") }
        assertTrue("Facebook (Unified) login" in error.message!!)
        assertTrue("Invalid user id" in error.message!!)
    }

    @Test
    fun `comment webhooks are switched on for the account, on the host of its login`() = runTest {
        on(HttpMethod.Post, "/v27.0/1784/subscribed_apps") { json("""{"success":true}""") }
        on(HttpMethod.Post, "/v27.0/me/subscribed_apps") { json("""{"success":true}""") }

        assertTrue(unified.subscribeToCommentNotifications(account, unifiedTokens))
        assertTrue(adapter.subscribeToCommentNotifications(account, tokens))

        assertEquals(listOf("graph.facebook.com", "graph.instagram.com"), calls.map { it.host })
        assertTrue(calls.all { "subscribed_fields=comments%2Cmessaging_seen" in it.body || it.query["subscribed_fields"] == "comments,messaging_seen" })
    }

    @Test
    fun `a refused webhook subscription is reported, never thrown`() = runTest {
        repeat(2) {
            on(HttpMethod.Post, "/v27.0/me/subscribed_apps") {
                json("""{"error":{"message":"(#10) Application does not have permission for this action","code":10}}""", HttpStatusCode.BadRequest)
            }
        }

        assertFalse(adapter.subscribeToCommentNotifications(account, tokens))
    }

    @Test
    fun `without messaging access, the account still gets comment webhooks`() = runTest {
        on(HttpMethod.Post, "/v27.0/me/subscribed_apps") {
            json("""{"error":{"message":"(#200) Requires instagram_business_manage_messages","code":200}}""", HttpStatusCode.BadRequest)
        }
        on(HttpMethod.Post, "/v27.0/me/subscribed_apps") { json("""{"success":true}""") }

        assertTrue(adapter.subscribeToCommentNotifications(account, tokens))
        assertEquals(2, calls.size)
        assertTrue("messaging_seen" !in calls.last().body && calls.last().query["subscribed_fields"] != "comments,messaging_seen")
    }


    @Test
    fun `listPublished pages through every media until the last import`() = runTest {
        on(HttpMethod.Get, "/v27.0/me/media") {
            json("""{"data":[
                {"id":"m3","caption":"Newest","media_type":"VIDEO","permalink":"https://www.instagram.com/reel/m3/","timestamp":"2026-11-30T10:00:00+0000"},
                {"id":"m2","media_type":"IMAGE","permalink":"https://www.instagram.com/p/m2/","timestamp":"2026-11-20T10:00:00+0000"}
            ],"paging":{"next":"https://graph.instagram.com/v27.0/me/media?after=c1"}}""")
        }
        on(HttpMethod.Get, "/v27.0/me/media") {
            json("""{"data":[{"id":"m1","caption":"Old","media_type":"CAROUSEL_ALBUM","timestamp":"2026-01-01T10:00:00+0000"}]}""")
        }

        val listed = adapter.listPublished(account, tokens, after = Instant.parse("2026-06-01T00:00:00Z"))

        assertEquals(listOf("m3", "m2"), listed.map { it.remoteId })
        assertEquals("Newest", listed[0].caption)
        assertEquals("", listed[1].caption, "a media without caption")
        assertEquals("https://www.instagram.com/p/m2/", listed[1].remoteUrl)
        assertEquals(Instant.parse("2026-11-30T10:00:00Z"), listed[0].publishedAt)
        assertEquals("c1", calls[1].query["after"])
    }

    @Test
    fun `listPublished with Unified login reads the account's own node on graph facebook com`() = runTest {
        on(HttpMethod.Get, "/v27.0/1784/media") { json("""{"data":[{"id":"m1","timestamp":"2026-11-30T10:00:00+0000"}]}""") }

        val listed = unified.listPublished(account, unifiedTokens, after = null)

        assertEquals(listOf("m1"), listed.map { it.remoteId })
        assertEquals("graph.facebook.com", calls.single().host)
    }

    @Test
    fun `a photo is measured with the feed metrics`() = runTest {
        on(HttpMethod.Get, "/v27.0/m2") { json("""{"media_type":"IMAGE","like_count":3,"comments_count":1}""") }
        on(HttpMethod.Get, "/v27.0/m2/insights") { json("""{"data":[{"name":"reach","values":[{"value":40}]}]}""") }
        val publication = request(listOf(asset(1))).publication.copy(remoteId = "m2")

        val metrics = adapter.fetchMetrics(account, tokens, publication)

        assertEquals(InstagramAdapter.CAROUSEL_METRICS.joinToString(","), calls[1].query["metric"])
        assertEquals(40, metrics.reach)
    }

}
