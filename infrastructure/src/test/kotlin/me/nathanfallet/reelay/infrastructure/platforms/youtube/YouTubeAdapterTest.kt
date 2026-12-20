package me.nathanfallet.reelay.infrastructure.platforms.youtube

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
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** The YouTube adapter against scripted Google APIs: what it sends, and how it reads the answers. */
class YouTubeAdapterTest {

    private val now = Instant.parse("2026-12-01T10:00:00Z")
    private val clock = object : Clock {
        override fun now() = now
    }
    private val http = ScriptedHttp()
    private val storage = ZeroMediaStorage()
    private val adapter = YouTubeAdapter(
        http.client,
        runtimeSettings(Setting.YOUTUBE_CLIENT_ID to "client-id", Setting.YOUTUBE_CLIENT_SECRET to "client-secret"),
        storage,
        clock = clock,
    )

    private val account = Account(
        1, Platform.YOUTUBE, "UC123", "creator", null, null, AccountStatus.CONNECTED, null, null, null, null, null, now, now,
    )
    private val tokens = AccountTokens("secret-token", "refresh-1")

    private fun video(size: Long = 1000, duration: Double = 20.0, width: Int = 1080, height: Int = 1920) =
        MediaAsset(1, MediaKind.VIDEO, "clip.mp4", "video/mp4", size, "sha", duration, width, height, "key-1", now)

    private fun post(title: String? = null, caption: String = "First line\nMore", options: PostOptions = PostOptions()) =
        Post(1, title, caption, listOf("shorts", "#fun"), listOf(1), null, null, options, null, now, now)

    private fun publication(remoteId: String? = null, publishedAt: Instant? = null) = Publication(
        1, 1, 1, Platform.YOUTUBE, PublicationMethod.API_DIRECT, PublicationState.PUBLISHED, now,
        remoteId, null, publishedAt, null, 0, null, null, 0, null, null, now, now,
    )

    private fun request(asset: MediaAsset = video(), post: Post = post(), progress: String? = null) =
        PublishRequest(post, publication(), listOf(PublishMedia(asset, null)), null, progress)

    @Test
    fun `the authorization URL asks for offline access and every scope`() = runTest {
        val url = Url(adapter.authorizationRequest("https://reelay.example/oauth/youtube/callback", "xyz").url)

        assertEquals("accounts.google.com", url.host)
        assertEquals("client-id", url.parameters["client_id"])
        assertEquals("offline", url.parameters["access_type"])
        assertEquals("consent", url.parameters["prompt"])
        assertEquals(YouTubeAdapter.SCOPES.joinToString(" "), url.parameters["scope"])
        assertEquals("xyz", url.parameters["state"])
    }

    @Test
    fun `connecting exchanges the code and reads the channel`() = runTest {
        with(http) {
            on(HttpMethod.Post, "/token") {
                json("""{"access_token":"access","refresh_token":"refresh","expires_in":3599,"scope":"${YouTubeAdapter.SCOPES.joinToString(" ")}"}""")
            }
            on(HttpMethod.Get, "/youtube/v3/channels") {
                json("""{"items":[{"id":"UC123","snippet":{"title":"My Channel","customUrl":"@mychannel","thumbnails":{"default":{"url":"https://yt.example/a.jpg"}}}}]}""")
            }
        }

        val connected = adapter.completeAuthorization("the-code", "https://reelay.example/cb", null).single()

        assertEquals("UC123", connected.remoteId)
        assertEquals("mychannel", connected.username)
        assertEquals("My Channel", connected.displayName)
        assertEquals("refresh", connected.tokens.refreshToken)
        assertEquals(now + 3599.seconds, connected.tokens.accessTokenExpiresAt)
        assertEquals("authorization_code", http.calls[0].form["grant_type"])
        assertEquals("Bearer access", http.calls[1].headers[HttpHeaders.Authorization])
        assertEquals("true", http.calls[1].query["mine"])
    }

    @Test
    fun `a consent without refresh token is refused with the way out`() = runTest {
        with(http) { on(HttpMethod.Post, "/token") { json("""{"access_token":"access","expires_in":3599}""") } }

        val error = assertFailsWith<PlatformException.Rejected> { adapter.completeAuthorization("c", "https://reelay.example/cb", null) }
        assertContains(error.message.orEmpty(), "refresh token")
    }

    @Test
    fun `a refresh keeps the refresh token Google does not resend, and a revoked one asks to reconnect`() = runTest {
        with(http) {
            on(HttpMethod.Post, "/token") { json("""{"access_token":"new","expires_in":3599}""") }
            on(HttpMethod.Post, "/token") { json("""{"error":"invalid_grant","error_description":"Token has been revoked."}""", HttpStatusCode.BadRequest) }
        }

        val refreshed = adapter.refreshTokens(account, tokens)
        assertEquals("new", refreshed.accessToken)
        assertEquals("refresh-1", refreshed.refreshToken)
        assertEquals("refresh_token", http.calls[0].form["grant_type"])

        assertFailsWith<PlatformException.AuthExpired> { adapter.refreshTokens(account, tokens) }
    }

    @Test
    fun `a small video is uploaded in one resumable session with its metadata`() = runTest {
        with(http) {
            on(HttpMethod.Post, "/upload/youtube/v3/videos") {
                respond("", HttpStatusCode.OK, headersOf(HttpHeaders.Location, "https://upload.example/session-1"))
            }
            on(HttpMethod.Put, "/session-1") { json("""{"id":"abcdefghijk"}""") }
        }

        val outcome = adapter.publish(account, tokens, request(post = post(options = PostOptions(aiGenerated = true))))

        val published = assertIs<PublishOutcome.Published>(outcome)
        assertEquals("abcdefghijk", published.remoteId)
        assertEquals("https://www.youtube.com/shorts/abcdefghijk", published.remoteUrl)
        val start = http.calls[0]
        assertEquals("resumable", start.query["uploadType"])
        assertEquals("1000", start.headers["X-Upload-Content-Length"])
        val metadata = Json.parseToJsonElement(start.body).jsonObject
        val snippet = metadata["snippet"]!!.jsonObject
        assertEquals("First line", snippet["title"]!!.jsonPrimitive.content)
        assertEquals(listOf("shorts", "fun"), snippet["tags"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(true, metadata["status"]!!.jsonObject["containsSyntheticMedia"]!!.jsonPrimitive.boolean)
        assertEquals("bytes 0-999/1000", http.calls[1].headers[HttpHeaders.ContentRange])
        assertEquals(1000, http.calls[1].bodySize)
    }

    @Test
    fun `a large video is sent one chunk per call, resumed from what YouTube holds`() = runTest {
        val size = YouTubeAdapter.CHUNK_BYTES * 2L + 10
        with(http) {
            on(HttpMethod.Post, "/upload/youtube/v3/videos") {
                respond("", HttpStatusCode.OK, headersOf(HttpHeaders.Location, "https://upload.example/session-2"))
            }
            on(HttpMethod.Put, "/session-2") { respond("", HttpStatusCode(308, "Resume Incomplete"), headersOf("Range", "bytes=0-${YouTubeAdapter.CHUNK_BYTES - 1}")) }
        }

        val first = assertIs<PublishOutcome.InProgress>(adapter.publish(account, tokens, request(video(size))))
        assertEquals("https://upload.example/session-2", Json.parseToJsonElement(first.progress).jsonObject["uploadUrl"]!!.jsonPrimitive.content)

        with(http) {
            // Status query: YouTube holds the first chunk, then the second one goes.
            on(HttpMethod.Put, "/session-2") { respond("", HttpStatusCode(308, "Resume Incomplete"), headersOf("Range", "bytes=0-${YouTubeAdapter.CHUNK_BYTES - 1}")) }
            on(HttpMethod.Put, "/session-2") { respond("", HttpStatusCode(308, "Resume Incomplete"), headersOf("Range", "bytes=0-${YouTubeAdapter.CHUNK_BYTES * 2 - 1}")) }
        }
        adapter.publish(account, tokens, request(video(size), progress = first.progress))

        assertEquals("bytes */$size", http.calls[2].headers[HttpHeaders.ContentRange])
        assertEquals("bytes ${YouTubeAdapter.CHUNK_BYTES}-${YouTubeAdapter.CHUNK_BYTES * 2 - 1}/$size", http.calls[3].headers[HttpHeaders.ContentRange])
        assertEquals(YouTubeAdapter.CHUNK_BYTES.toLong(), storage.reads.last().first)
    }

    @Test
    fun `the daily quota waits until Pacific midnight, a rate limit a few minutes`() = runTest {
        with(http) {
            on(HttpMethod.Post, "/upload/youtube/v3/videos") {
                json("""{"error":{"code":403,"message":"Quota exceeded.","errors":[{"reason":"quotaExceeded"}]}}""", HttpStatusCode.Forbidden)
            }
        }

        val error = assertFailsWith<PlatformException.RateLimited> { adapter.publish(account, tokens, request()) }
        // 10:00 UTC is 02:00 in Los Angeles: 22 hours to midnight there.
        assertEquals(22.hours, error.retryAfter)
    }

    @Test
    fun `Shorts limits are checked before scheduling`() {
        assertTrue(adapter.validate(post(), listOf(video())).isEmpty())
        val problems = adapter.validate(post(title = "<b>x</b>"), listOf(video(duration = 200.0, width = 1920, height = 1080)))
        assertEquals(3, problems.size, problems.toString())
    }

    @Test
    fun `metrics join the public counters, Analytics and traffic sources`() = runTest {
        with(http) {
            on(HttpMethod.Get, "/youtube/v3/videos") { json("""{"items":[{"statistics":{"viewCount":"1200","likeCount":"80","commentCount":"7"}}]}""") }
            on(HttpMethod.Get, "/v2/reports") {
                json(
                    """{"columnHeaders":[{"name":"views"},{"name":"engagedViews"},{"name":"likes"},{"name":"comments"},{"name":"shares"},
                    {"name":"estimatedMinutesWatched"},{"name":"averageViewDuration"},{"name":"averageViewPercentage"},{"name":"subscribersGained"}],
                    "rows":[[1100,900,75,7,12,300,15,80.5,4]]}"""
                )
            }
            on(HttpMethod.Get, "/v2/reports") {
                json("""{"columnHeaders":[{"name":"insightTrafficSourceType"},{"name":"views"}],"rows":[["SHORTS",900],["YT_SEARCH",100]]}""")
            }
        }

        val metrics = adapter.fetchMetrics(account, tokens, publication("vid", Instant.parse("2026-11-28T18:00:00Z")))

        assertEquals(1200L, metrics.views)
        assertEquals(900L, metrics.engagedViews)
        assertEquals(80L, metrics.likes)
        assertEquals(12L, metrics.shares)
        assertEquals(4L, metrics.followsGained)
        assertEquals(18000.0, metrics.totalWatchTimeSeconds)
        assertEquals(15.0, metrics.averageWatchTimeSeconds)
        assertEquals(mapOf("SHORTS" to 0.9, "YT_SEARCH" to 0.1), metrics.trafficSources)
        val report = http.calls[1].query
        assertEquals("channel==MINE", report["ids"])
        assertEquals("video==vid", report["filters"])
        assertEquals("2026-11-27", report["startDate"])
        assertEquals("2026-12-01", report["endDate"])
    }

    @Test
    fun `without Analytics access the public counters still make a reading, never zeros`() = runTest {
        with(http) {
            on(HttpMethod.Get, "/youtube/v3/videos") { json("""{"items":[{"statistics":{"viewCount":"50"}}]}""") }
            repeat(2) {
                on(HttpMethod.Get, "/v2/reports") { json("""{"error":{"code":403,"message":"Forbidden","errors":[{"reason":"forbidden"}]}}""", HttpStatusCode.Forbidden) }
            }
        }

        val metrics = adapter.fetchMetrics(account, tokens, publication("vid", now))

        assertEquals(50L, metrics.views)
        assertNull(metrics.likes)
        assertNull(metrics.shares)
        assertNull(metrics.trafficSources)
    }

    @Test
    fun `retention comes from the elapsed-time report`() = runTest {
        with(http) {
            on(HttpMethod.Get, "/v2/reports") {
                json("""{"columnHeaders":[{"name":"elapsedVideoTimeRatio"},{"name":"audienceWatchRatio"}],"rows":[[0.01,1.1],[0.5,0.6],[1.0,0.3]]}""")
            }
        }

        val points = assertNotNull(adapter.fetchRetention(account, tokens, publication("vid", now), 20.0))

        assertEquals(3, points.size)
        assertEquals(10.0, points[1].seconds)
        assertEquals(60.0, points[1].percent, 1e-9)
        assertEquals("elapsedVideoTimeRatio", http.calls.single().query["dimensions"])
    }

    @Test
    fun `comments include every reply, and a reply goes to the thread`() = runTest {
        with(http) {
            on(HttpMethod.Get, "/youtube/v3/commentThreads") {
                json(
                    """{"items":[{"snippet":{"totalReplyCount":2,"topLevelComment":{"id":"T1","snippet":{"authorDisplayName":"@fan",
                    "authorChannelId":{"value":"UCfan"},"textDisplay":"Love it","publishedAt":"2026-12-01T09:00:00Z","likeCount":3}}},
                    "replies":{"comments":[{"id":"T1.R1","snippet":{"authorDisplayName":"@creator","authorChannelId":{"value":"UC123"},
                    "textDisplay":"Thanks","publishedAt":"2026-12-01T09:30:00Z"}}]}}]}"""
                )
            }
            on(HttpMethod.Get, "/youtube/v3/comments") {
                json(
                    """{"items":[{"id":"T1.R1","snippet":{"authorDisplayName":"@creator","authorChannelId":{"value":"UC123"},"textDisplay":"Thanks","publishedAt":"2026-12-01T09:30:00Z"}},
                    {"id":"T1.R2","snippet":{"authorDisplayName":"@other","authorChannelId":{"value":"UCo"},"textDisplay":"Same","publishedAt":"2026-12-01T09:40:00Z"}}]}"""
                )
            }
            on(HttpMethod.Post, "/youtube/v3/comments") { json("""{"id":"T1.R3"}""") }
        }

        val comments = adapter.fetchComments(account, tokens, publication("vid", now))

        assertEquals(listOf("T1.R2", "T1.R1", "T1"), comments.map { it.remoteId })
        assertEquals("fan", comments.last().authorUsername)
        assertEquals("UCfan", comments.last().authorRemoteId)
        assertEquals("T1", comments.first().parentRemoteId)
        assertEquals("T1", http.calls[1].query["parentId"])

        assertEquals("T1.R3", adapter.replyToComment(account, tokens, "T1.R2", "Glad you like it"))
        val reply = Json.parseToJsonElement(http.calls.last().body).jsonObject["snippet"]!!.jsonObject
        assertEquals("T1", reply["parentId"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a video is recognized from any link, and only on its own channel`() = runTest {
        assertEquals("abcdefghijk", YouTubeAdapter.videoId("https://www.youtube.com/shorts/abcdefghijk?feature=share"))
        assertEquals("abcdefghijk", YouTubeAdapter.videoId("https://youtu.be/abcdefghijk"))
        assertEquals("abcdefghijk", YouTubeAdapter.videoId("https://www.youtube.com/watch?v=abcdefghijk&t=3"))
        assertEquals("abcdefghijk", YouTubeAdapter.videoId("abcdefghijk"))
        assertNull(YouTubeAdapter.videoId("https://example.com"))

        with(http) {
            on(HttpMethod.Get, "/youtube/v3/videos") { json("""{"items":[{"snippet":{"channelId":"UCother","publishedAt":"2026-11-30T10:00:00Z"}}]}""") }
        }
        assertFailsWith<PlatformException.Rejected> { adapter.resolveManualPublication(account, tokens, "abcdefghijk") }
    }


    @Test
    fun `the channel's subscribers are read, and left out when hidden`() = runTest {
        with(http) {
            on(HttpMethod.Get, "/youtube/v3/channels") {
                json("""{"items":[{"id":"UC123","statistics":{"subscriberCount":"1520","hiddenSubscriberCount":false,"videoCount":"84"}}]}""")
            }
            on(HttpMethod.Get, "/youtube/v3/channels") {
                json("""{"items":[{"id":"UC123","statistics":{"hiddenSubscriberCount":true,"videoCount":"84"}}]}""")
            }
        }

        val visible = adapter.fetchAccountStats(account, tokens)
        val hidden = adapter.fetchAccountStats(account, tokens)

        assertEquals(1520, visible.followers)
        assertEquals(84, visible.mediaCount)
        assertNull(hidden.followers)
        assertEquals("statistics", http.calls[0].query["part"])
    }

    @Test
    fun `listPublished keeps the channel's public Shorts`() = runTest {
        with(http) {
            on(HttpMethod.Get, "/youtube/v3/channels") {
                json("""{"items":[{"id":"UC123","contentDetails":{"relatedPlaylists":{"uploads":"UU123"}}}]}""")
            }
            on(HttpMethod.Get, "/youtube/v3/playlistItems") {
                json("""{"nextPageToken":"p2","items":[
                    {"snippet":{"title":"A short","description":"Desc"},"contentDetails":{"videoId":"s1","videoPublishedAt":"2026-11-30T10:00:00Z"},"status":{"privacyStatus":"public"}},
                    {"snippet":{"title":"A long one"},"contentDetails":{"videoId":"l1","videoPublishedAt":"2026-11-29T10:00:00Z"},"status":{"privacyStatus":"public"}},
                    {"snippet":{"title":"Private"},"contentDetails":{"videoId":"p1","videoPublishedAt":"2026-11-28T10:00:00Z"},"status":{"privacyStatus":"private"}}
                ]}""")
            }
            on(HttpMethod.Get, "/youtube/v3/videos") {
                json("""{"items":[{"id":"s1","contentDetails":{"duration":"PT2M59S"}},{"id":"l1","contentDetails":{"duration":"PT12M"}}]}""")
            }
            on(HttpMethod.Get, "/youtube/v3/playlistItems") {
                json("""{"items":[{"snippet":{"title":"Older short"},"contentDetails":{"videoId":"s0","videoPublishedAt":"2026-01-01T10:00:00Z"},"status":{"privacyStatus":"public"}}]}""")
            }
            on(HttpMethod.Get, "/youtube/v3/videos") { json("""{"items":[{"id":"s0","contentDetails":{"duration":"PT45S"}}]}""") }
        }

        val listed = adapter.listPublished(account, tokens, after = null)

        assertEquals(listOf("s1", "s0"), listed.map { it.remoteId }, "Shorts only (3 min or less), public only")
        assertEquals("A short", listed[0].title)
        assertEquals("Desc", listed[0].caption)
        assertEquals(Instant.parse("2026-11-30T10:00:00Z"), listed[0].publishedAt)
        assertEquals("UU123", http.calls[1].query["playlistId"])
        assertEquals("p2", http.calls[3].query["pageToken"])
        assertEquals("s1,l1", http.calls[2].query["id"])
    }

    @Test
    fun `listPublished stops at the page that reaches the last import`() = runTest {
        with(http) {
            on(HttpMethod.Get, "/youtube/v3/channels") {
                json("""{"items":[{"id":"UC123","contentDetails":{"relatedPlaylists":{"uploads":"UU123"}}}]}""")
            }
            on(HttpMethod.Get, "/youtube/v3/playlistItems") {
                json("""{"nextPageToken":"p2","items":[
                    {"snippet":{"title":"New"},"contentDetails":{"videoId":"n1","videoPublishedAt":"2026-11-30T10:00:00Z"},"status":{"privacyStatus":"public"}},
                    {"snippet":{"title":"Known"},"contentDetails":{"videoId":"k1","videoPublishedAt":"2026-10-01T10:00:00Z"},"status":{"privacyStatus":"public"}}
                ]}""")
            }
            on(HttpMethod.Get, "/youtube/v3/videos") { json("""{"items":[{"id":"n1","contentDetails":{"duration":"PT30S"}}]}""") }
        }

        val listed = adapter.listPublished(account, tokens, after = Instant.parse("2026-11-01T00:00:00Z"))

        assertEquals(listOf("n1"), listed.map { it.remoteId })
        assertEquals(3, http.calls.size, "no second page")
    }

}
