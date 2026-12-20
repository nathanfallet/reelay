package me.nathanfallet.reelay.infrastructure.platforms.youtube

import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.*
import me.nathanfallet.reelay.domain.models.accounts.Account
import me.nathanfallet.reelay.domain.models.accounts.AccountStats
import me.nathanfallet.reelay.domain.models.accounts.AccountTokens
import me.nathanfallet.reelay.domain.models.accounts.AuthorizationRequest
import me.nathanfallet.reelay.domain.models.accounts.ConnectedAccount
import me.nathanfallet.reelay.domain.models.comments.RemoteComment
import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.models.media.MediaKind
import me.nathanfallet.reelay.domain.models.metrics.MetricValues
import me.nathanfallet.reelay.domain.models.metrics.RetentionPoint
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.posts.Post
import me.nathanfallet.reelay.domain.models.publications.*
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.services.MediaStorage
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import me.nathanfallet.reelay.domain.services.platforms.PlatformAdapter
import me.nathanfallet.reelay.domain.services.platforms.RemotePublication
import me.nathanfallet.reelay.domain.services.platforms.ResolvedPublication
import me.nathanfallet.reelay.infrastructure.platforms.*
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * YouTube Shorts, through the Data API v3 (upload, comments) and the Analytics API v2 (views, watch
 * time, retention, traffic sources). A Short is a regular upload, vertical or square, up to three
 * minutes. See docs/platforms/youtube.md for every endpoint and limit used here.
 *
 * Uploads use the resumable protocol: each publish attempt sends up to [CHUNK_BYTES] and records the
 * upload session URL in the progress, so a restart picks up where the last byte landed.
 */
class YouTubeAdapter(
    private val httpClient: HttpClient,
    private val runtimeSettings: RuntimeSettings,
    private val mediaStorage: MediaStorage,
    private val endpoints: GoogleEndpoints = GoogleEndpoints(),
    private val clock: Clock = Clock.System,
) : PlatformAdapter {

    private val api = GoogleApi(clock)

    override val platform = Platform.YOUTUBE

    override val capabilities = setOf(
        Capability.PUBLISH_VIDEO,
        Capability.AI_LABEL,
        Capability.METRICS,
        Capability.RETENTION_CURVE,
        Capability.TRAFFIC_SOURCES,
        Capability.READ_COMMENTS,
        Capability.REPLY_TO_COMMENT,
        Capability.DELETE_POST,
        Capability.ACCOUNT_STATS,
        Capability.IMPORT,
    )

    override val publicationMethod = PublicationMethod.API_DIRECT

    override suspend fun isConfigured(): Boolean =
        runtimeSettings.string(Setting.YOUTUBE_CLIENT_ID) != null && runtimeSettings.string(Setting.YOUTUBE_CLIENT_SECRET) != null

    override fun validate(post: Post, media: List<MediaAsset>): List<String> {
        val problems = mutableListOf<String>()
        if (media.size != 1 || media.single().kind != MediaKind.VIDEO) {
            problems += "YouTube publishes a single video; carousels and images are not supported."
        }
        media.singleOrNull()?.let { video ->
            video.durationSeconds?.takeIf { it > MAX_SHORT_SECONDS }?.let {
                problems += "A Short lasts at most 3 minutes; this video lasts ${(it / 60).toInt()} min ${(it % 60).toInt()} s."
            }
            if (video.width != null && video.height != null && video.width!! > video.height!!) {
                problems += "A Short is vertical or square; this video is ${video.width}×${video.height}."
            }
        }
        val title = title(post)
        if (title.length > MAX_TITLE) problems += "The title is ${title.length} characters long; YouTube allows $MAX_TITLE."
        if ('<' in title || '>' in title) problems += "YouTube titles cannot contain < or >."
        val description = post.fullCaption
        if (description.encodeToByteArray().size > MAX_DESCRIPTION_BYTES) {
            problems += "The description is over $MAX_DESCRIPTION_BYTES bytes, YouTube's limit."
        }
        if ('<' in description || '>' in description) problems += "YouTube descriptions cannot contain < or >."
        val tagsLength = post.hashtags.sumOf { it.trimStart('#').length + 1 }
        if (tagsLength > MAX_TAGS_LENGTH) problems += "The hashtags total $tagsLength characters as tags; YouTube allows $MAX_TAGS_LENGTH."
        return problems
    }

    // ---- Authorization ----

    override suspend fun authorizationRequest(redirectUri: String, state: String): AuthorizationRequest {
        val url = URLBuilder(endpoints.authorize).apply {
            parameters.append("client_id", runtimeSettings.require(Setting.YOUTUBE_CLIENT_ID))
            parameters.append("redirect_uri", redirectUri)
            parameters.append("response_type", "code")
            parameters.append("scope", SCOPES.joinToString(" "))
            // A refresh token is only given with offline access, and again only when consent is asked.
            parameters.append("access_type", "offline")
            parameters.append("prompt", "consent")
            parameters.append("include_granted_scopes", "true")
            parameters.append("state", state)
        }.buildString()
        return AuthorizationRequest(url)
    }

    override suspend fun completeAuthorization(code: String, redirectUri: String, codeVerifier: String?): List<ConnectedAccount> {
        val clientId = runtimeSettings.require(Setting.YOUTUBE_CLIENT_ID)
        val clientSecret = runtimeSettings.require(Setting.YOUTUBE_CLIENT_SECRET)
        val json = api.call {
            httpClient.submitForm(endpoints.token, parameters {
                append("client_id", clientId)
                append("client_secret", clientSecret)
                append("code", code)
                append("grant_type", "authorization_code")
                append("redirect_uri", redirectUri)
            })
        }
        val tokens = tokensFrom(json, previous = null)
        if (tokens.refreshToken == null) {
            throw PlatformException.Rejected("Google gave no refresh token: remove reelay from your Google account's third-party access, then connect again.")
        }
        val missing = REQUIRED_SCOPES - tokens.scopes.toSet()
        if (tokens.scopes.isNotEmpty() && missing.isNotEmpty()) {
            throw PlatformException.Rejected("Some permissions were not granted (${missing.joinToString { it.substringAfterLast('/') }}): connect again and tick them all.")
        }
        val channel = api.call {
            httpClient.get("${endpoints.youtube}/channels") {
                bearerAuth(tokens.accessToken)
                parameter("part", "snippet")
                parameter("mine", "true")
            }
        }.array("items")?.firstOrNull() as? JsonObject
            ?: throw PlatformException.Rejected("This Google account has no YouTube channel.")
        val snippet = channel.obj("snippet")
        val handle = snippet?.string("customUrl")?.removePrefix("@")
        return listOf(ConnectedAccount(
            remoteId = channel.string("id") ?: throw PlatformException.Rejected("YouTube did not return the channel id."),
            username = handle ?: snippet?.string("title") ?: "channel",
            displayName = snippet?.string("title"),
            profilePictureUrl = snippet?.obj("thumbnails")?.obj("default")?.string("url"),
            tokens = tokens,
        ))
    }

    override suspend fun refreshTokens(account: Account, tokens: AccountTokens): AccountTokens {
        val refreshToken = tokens.refreshToken ?: throw PlatformException.AuthExpired("No refresh token: reconnect @${account.username}.")
        val clientId = runtimeSettings.require(Setting.YOUTUBE_CLIENT_ID)
        val clientSecret = runtimeSettings.require(Setting.YOUTUBE_CLIENT_SECRET)
        val json = api.call {
            httpClient.submitForm(endpoints.token, parameters {
                append("client_id", clientId)
                append("client_secret", clientSecret)
                append("refresh_token", refreshToken)
                append("grant_type", "refresh_token")
            })
        }
        return tokensFrom(json, previous = tokens)
    }

    /** Access tokens last an hour: renewed ten minutes before. */
    override fun nextTokenRefresh(tokens: AccountTokens, now: Instant): Instant? =
        tokens.accessTokenExpiresAt?.let { maxOf(now + 1.minutes, it - 10.minutes) }

    private fun tokensFrom(json: JsonObject, previous: AccountTokens?): AccountTokens {
        val accessToken = json.string("access_token") ?: throw PlatformException.Rejected("Google did not return an access token.")
        return AccountTokens(
            accessToken = accessToken,
            // Google keeps the refresh token across refreshes and only sends it on the first exchange.
            refreshToken = json.string("refresh_token") ?: previous?.refreshToken,
            accessTokenExpiresAt = json.long("expires_in")?.let { clock.now() + it.seconds },
            scopes = json.string("scope")?.split(" ")?.filter { it.isNotBlank() } ?: previous?.scopes.orEmpty(),
        )
    }

    // ---- Publishing ----

    override suspend fun publish(account: Account, tokens: AccountTokens, request: PublishRequest): PublishOutcome {
        val video = request.media.singleOrNull()?.asset?.takeIf { it.kind == MediaKind.VIDEO }
            ?: throw PlatformException.Rejected("YouTube publishes a single video.")
        val progress = request.progress?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
        var uploadUrl = progress?.string("uploadUrl")
        var offset = uploadUrl?.let { uploadedBytes(tokens, it, video.sizeBytes) }
        if (uploadUrl == null || offset == null) {
            uploadUrl = startUpload(tokens, request, video)
            offset = 0L
        }
        if (offset >= video.sizeBytes) {
            // Everything landed but the final answer was lost: ask once more for the video resource.
            return finish(sendChunk(tokens, uploadUrl, video, video.sizeBytes, 0))
                ?: throw PlatformException.Transient("YouTube did not confirm the upload yet.")
        }
        val length = minOf(CHUNK_BYTES.toLong(), video.sizeBytes - offset).toInt()
        val response = sendChunk(tokens, uploadUrl, video, offset, length)
        finish(response)?.let { return it }
        return PublishOutcome.InProgress(
            progress = buildJsonObject {
                put("uploadUrl", uploadUrl)
                put("uploaded", offset + length)
            }.toString(),
            retryAfter = 1.seconds,
        )
    }

    private suspend fun startUpload(tokens: AccountTokens, request: PublishRequest, video: MediaAsset): String {
        val post = request.post
        val metadata = buildJsonObject {
            putJsonObject("snippet") {
                put("title", title(post))
                put("description", post.fullCaption)
                putJsonArray("tags") { post.hashtags.forEach { add(it.trimStart('#')) } }
                put("categoryId", CATEGORY_PEOPLE_AND_BLOGS)
            }
            putJsonObject("status") {
                put("privacyStatus", "public")
                put("selfDeclaredMadeForKids", false)
                put("containsSyntheticMedia", post.options.aiGenerated)
            }
        }
        val response = api.send {
            httpClient.post(endpoints.upload) {
                bearerAuth(tokens.accessToken)
                parameter("uploadType", "resumable")
                parameter("part", "snippet,status")
                header("X-Upload-Content-Length", video.sizeBytes.toString())
                header("X-Upload-Content-Type", video.contentType)
                contentType(ContentType.Application.Json.withCharset(Charsets.UTF_8))
                setBody(metadata.toString())
            }
        }
        if (!response.status.isSuccess()) throw api.error(response.status, response.jsonOrNull())
        return response.headers[HttpHeaders.Location] ?: throw PlatformException.Transient("YouTube did not open an upload session.")
    }

    /** How many bytes the upload session holds, or null when the session is gone (start again). */
    private suspend fun uploadedBytes(tokens: AccountTokens, uploadUrl: String, total: Long): Long? {
        val response = api.send {
            httpClient.put(uploadUrl) {
                bearerAuth(tokens.accessToken)
                header(HttpHeaders.ContentRange, "bytes */$total")
                setBody(ByteArray(0))
            }
        }
        return when {
            response.status.value == RESUME_INCOMPLETE -> rangeEnd(response)
            response.status.isSuccess() -> total
            response.status == HttpStatusCode.NotFound || response.status == HttpStatusCode.Gone -> null
            else -> throw api.error(response.status, response.jsonOrNull())
        }
    }

    private suspend fun sendChunk(tokens: AccountTokens, uploadUrl: String, video: MediaAsset, offset: Long, length: Int): HttpResponse {
        val bytes = if (length > 0) mediaStorage.read(video.storageKey, offset, length) else ByteArray(0)
        val range = if (length > 0) "bytes $offset-${offset + length - 1}/${video.sizeBytes}" else "bytes */${video.sizeBytes}"
        return api.send {
            httpClient.put(uploadUrl) {
                bearerAuth(tokens.accessToken)
                header(HttpHeaders.ContentRange, range)
                contentType(ContentType.parse(video.contentType))
                setBody(bytes)
            }
        }
    }

    /** The published video when the upload is complete, null when YouTube expects more bytes. */
    private suspend fun finish(response: HttpResponse): PublishOutcome.Published? {
        if (response.status.value == RESUME_INCOMPLETE) return null
        val json = response.jsonOrNull()
        if (!response.status.isSuccess()) throw api.error(response.status, json)
        val id = json?.string("id") ?: throw PlatformException.Transient("YouTube did not return the video id.")
        return PublishOutcome.Published(id, shortUrl(id), clock.now())
    }

    private fun rangeEnd(response: HttpResponse): Long =
        response.headers["Range"]?.substringAfterLast('-')?.toLongOrNull()?.plus(1) ?: 0L

    override suspend fun resolveManualPublication(account: Account, tokens: AccountTokens, reference: String): ResolvedPublication {
        val id = videoId(reference) ?: throw PlatformException.Rejected("\"$reference\" is not a YouTube video link or id.")
        val video = api.call {
            httpClient.get("${endpoints.youtube}/videos") {
                bearerAuth(tokens.accessToken)
                parameter("part", "snippet")
                parameter("id", id)
            }
        }.array("items")?.firstOrNull() as? JsonObject ?: throw PlatformException.Rejected("YouTube has no video $id.")
        val snippet = video.obj("snippet")
        if (snippet?.string("channelId") != account.remoteId) {
            throw PlatformException.Rejected("Video $id belongs to another channel than @${account.username}.")
        }
        return ResolvedPublication(id, shortUrl(id), parseTimestamp(snippet.string("publishedAt")))
    }

    /** The channel's subscribers (absent when the channel hides them) and videos count. */
    override suspend fun fetchAccountStats(account: Account, tokens: AccountTokens): AccountStats {
        val channel = api.call {
            httpClient.get("${endpoints.youtube}/channels") {
                bearerAuth(tokens.accessToken)
                parameter("part", "statistics")
                parameter("id", account.remoteId)
            }
        }.array("items")?.firstOrNull() as? JsonObject
        val statistics = channel?.obj("statistics")
            ?: throw PlatformException.Rejected("YouTube did not return the statistics of @${account.username}.")
        val hidden = (statistics["hiddenSubscriberCount"] as? JsonPrimitive)?.booleanOrNull == true
        return AccountStats(
            followers = statistics.long("subscriberCount").takeUnless { hidden },
            mediaCount = statistics.long("videoCount"),
        )
    }

    /**
     * The channel's public Shorts, newest first: its uploads playlist (50 per page), with the durations
     * from videos.list. The Data API has no "is a Short" field, so a public video of 3 minutes or less
     * counts as one.
     */
    override suspend fun listPublished(account: Account, tokens: AccountTokens, after: Instant?): List<RemotePublication> {
        val channel = api.call {
            httpClient.get("${endpoints.youtube}/channels") {
                bearerAuth(tokens.accessToken)
                parameter("part", "contentDetails")
                parameter("id", account.remoteId)
            }
        }.array("items")?.firstOrNull() as? JsonObject
        val uploads = channel?.obj("contentDetails")?.obj("relatedPlaylists")?.string("uploads")
            ?: throw PlatformException.Rejected("YouTube did not return the uploads of @${account.username}.")
        val found = mutableListOf<RemotePublication>()
        var pageToken: String? = null
        repeat(MAX_IMPORT_PAGES) {
            val page = api.call {
                httpClient.get("${endpoints.youtube}/playlistItems") {
                    bearerAuth(tokens.accessToken)
                    parameter("part", "snippet,contentDetails,status")
                    parameter("playlistId", uploads)
                    parameter("maxResults", "50")
                    pageToken?.let { parameter("pageToken", it) }
                }
            }
            val items = page.array("items").orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { item ->
                if (item.obj("status")?.string("privacyStatus") != "public") return@mapNotNull null
                val id = item.obj("contentDetails")?.string("videoId") ?: return@mapNotNull null
                val snippet = item.obj("snippet")
                val publishedAt = parseTimestamp(item.obj("contentDetails")?.string("videoPublishedAt"))
                    ?: parseTimestamp(snippet?.string("publishedAt")) ?: return@mapNotNull null
                RemotePublication(id, shortUrl(id), publishedAt, snippet?.string("description").orEmpty(), snippet?.string("title"))
            }
            val recent = items.filter { after == null || it.publishedAt > after }
            if (recent.isNotEmpty()) {
                val durations = durations(tokens, recent.map { it.remoteId })
                found += recent.filter { video -> durations[video.remoteId]?.let { it <= MAX_SHORT_SECONDS } == true }
            }
            // The playlist runs newest first: a page with nothing new means the rest is known.
            if (after != null && recent.size < items.size) return found
            pageToken = page.string("nextPageToken") ?: return found
        }
        return found
    }

    /** The durations in seconds of up to 50 videos. */
    private suspend fun durations(tokens: AccountTokens, ids: List<String>): Map<String, Double> =
        api.call {
            httpClient.get("${endpoints.youtube}/videos") {
                bearerAuth(tokens.accessToken)
                parameter("part", "contentDetails")
                parameter("id", ids.joinToString(","))
            }
        }.array("items").orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { video ->
            val id = video.string("id") ?: return@mapNotNull null
            val duration = video.obj("contentDetails")?.string("duration")?.let { Duration.parseIsoStringOrNull(it) }
                ?: return@mapNotNull null
            id to duration.inWholeMilliseconds / 1000.0
        }.toMap()

    override suspend fun deletePost(account: Account, tokens: AccountTokens, publication: Publication) {
        val id = publication.remoteId ?: return
        api.call {
            httpClient.delete("${endpoints.youtube}/videos") {
                bearerAuth(tokens.accessToken)
                parameter("id", id)
            }
        }
    }

    // ---- Measuring ----

    override suspend fun fetchMetrics(account: Account, tokens: AccountTokens, publication: Publication): MetricValues {
        val id = publication.remoteId ?: throw PlatformException.Rejected("The publication has no YouTube id.")
        // Public counters, near real time.
        val video = api.call {
            httpClient.get("${endpoints.youtube}/videos") {
                bearerAuth(tokens.accessToken)
                parameter("part", "statistics")
                parameter("id", id)
            }
        }.array("items")?.firstOrNull() as? JsonObject ?: throw PlatformException.Rejected("YouTube has no video $id any more.")
        val statistics = video.obj("statistics")

        // Analytics: 48–72 h behind, and empty for a fresh video. Missing data stays null.
        val analytics = reportOrEmpty(tokens, publication, ANALYTICS_METRICS, dimensions = null).firstOrNull()
        val sources = reportOrEmpty(tokens, publication, listOf("views"), dimensions = "insightTrafficSourceType")
        val sourceViews = sources.mapNotNull { row -> row["insightTrafficSourceType"]?.let { key -> row["views"]?.let { key to it } } }
        val sourceTotal = sourceViews.sumOf { (it.second as Number).toDouble() }

        return MetricValues(
            views = statistics?.long("viewCount"),
            engagedViews = analytics?.cellLong("engagedViews"),
            likes = statistics?.long("likeCount") ?: analytics?.cellLong("likes"),
            comments = statistics?.long("commentCount") ?: analytics?.cellLong("comments"),
            shares = analytics?.cellLong("shares"),
            followsGained = analytics?.cellLong("subscribersGained"),
            totalWatchTimeSeconds = analytics?.cellDouble("estimatedMinutesWatched")?.times(60),
            averageWatchTimeSeconds = analytics?.cellDouble("averageViewDuration"),
            trafficSources = if (sourceTotal > 0) {
                sourceViews.associate { (key, views) -> key.toString() to (views as Number).toDouble() / sourceTotal }
            } else null,
            raw = buildJsonObject {
                statistics?.let { put("statistics", it) }
                analytics?.let { row -> putJsonObject("analytics") { row.forEach { (k, v) -> put(k, JsonPrimitive(v.toString())) } } }
            }.toString(),
        )
    }

    override suspend fun fetchRetention(
        account: Account,
        tokens: AccountTokens,
        publication: Publication,
        durationSeconds: Double,
    ): List<RetentionPoint>? {
        val rows = report(tokens, publication, listOf("audienceWatchRatio"), dimensions = "elapsedVideoTimeRatio", sort = "elapsedVideoTimeRatio")
        val points = rows.mapNotNull { row ->
            val ratio = (row["elapsedVideoTimeRatio"] as? Number)?.toDouble() ?: return@mapNotNull null
            val watch = (row["audienceWatchRatio"] as? Number)?.toDouble() ?: return@mapNotNull null
            RetentionPoint(seconds = ratio * durationSeconds, fraction = ratio, percent = watch * 100)
        }
        return points.takeIf { it.size >= 2 }
    }

    /**
     * [report], empty when Analytics refuses it (scope not granted, channel not eligible): the public
     * counters of the Data API still make a reading. Quota and auth errors still go up.
     */
    private suspend fun reportOrEmpty(
        tokens: AccountTokens,
        publication: Publication,
        metrics: List<String>,
        dimensions: String?,
    ): List<Map<String, Any>> = try {
        report(tokens, publication, metrics, dimensions)
    } catch (_: PlatformException.Rejected) {
        emptyList()
    }

    /** One Analytics report for the video since it went live, as rows of column → value. */
    private suspend fun report(
        tokens: AccountTokens,
        publication: Publication,
        metrics: List<String>,
        dimensions: String?,
        sort: String? = null,
    ): List<Map<String, Any>> {
        // Analytics days are Pacific days; a day of margin before the publication covers every zone.
        val pacific = TimeZone.of("America/Los_Angeles")
        val today = clock.now().toLocalDateTime(pacific).date
        val start = (publication.publishedAt ?: clock.now()).toLocalDateTime(pacific).date.minus(1, DateTimeUnit.DAY)
        val json = api.call {
            httpClient.get(endpoints.analytics) {
                bearerAuth(tokens.accessToken)
                parameter("ids", "channel==MINE")
                parameter("startDate", minOf(start, today).toString())
                parameter("endDate", today.toString())
                parameter("metrics", metrics.joinToString(","))
                dimensions?.let { parameter("dimensions", it) }
                sort?.let { parameter("sort", it) }
                parameter("filters", "video==${publication.remoteId}")
            }
        }
        val headers = json.array("columnHeaders").orEmpty().mapNotNull { (it as? JsonObject)?.string("name") }
        return json.array("rows").orEmpty().mapNotNull { row ->
            val cells = row as? JsonArray ?: return@mapNotNull null
            headers.zip(cells).mapNotNull { (name, cell) ->
                val primitive = cell as? JsonPrimitive ?: return@mapNotNull null
                val value: Any = if (primitive.isString) primitive.content else (primitive.longOrNull ?: primitive.doubleOrNull ?: primitive.content)
                name to value
            }.toMap()
        }
    }

    // Named apart from the JsonObject readers: a JsonObject is a Map too, and would pick these up.
    private fun Map<String, Any>.cellLong(key: String): Long? = (this[key] as? Number)?.toLong()
    private fun Map<String, Any>.cellDouble(key: String): Double? = (this[key] as? Number)?.toDouble()

    // ---- Comments ----

    override suspend fun fetchComments(account: Account, tokens: AccountTokens, publication: Publication): List<RemoteComment> {
        val id = publication.remoteId ?: return emptyList()
        val comments = mutableListOf<RemoteComment>()
        var pageToken: String? = null
        var pages = 0
        do {
            val json = api.call {
                httpClient.get("${endpoints.youtube}/commentThreads") {
                    bearerAuth(tokens.accessToken)
                    parameter("part", "snippet,replies")
                    parameter("videoId", id)
                    parameter("maxResults", "100")
                    parameter("order", "time")
                    parameter("textFormat", "plainText")
                    pageToken?.let { parameter("pageToken", it) }
                }
            }
            json.array("items").orEmpty().forEach { item ->
                val thread = item as? JsonObject ?: return@forEach
                val top = thread.obj("snippet")?.obj("topLevelComment") ?: return@forEach
                val topId = top.string("id") ?: return@forEach
                comments += comment(top, parentId = null)
                val included = thread.obj("replies")?.array("comments").orEmpty().mapNotNull { it as? JsonObject }
                val total = thread.obj("snippet")?.long("totalReplyCount") ?: 0
                val replies = if (total > included.size) replies(tokens, topId) else included
                replies.forEach { comments += comment(it, parentId = topId) }
            }
            pageToken = json.string("nextPageToken")
            pages++
        } while (pageToken != null && pages < MAX_COMMENT_PAGES)
        return comments.sortedByDescending { it.postedAt }
    }

    /** Every reply of a thread (commentThreads only embeds a few). */
    private suspend fun replies(tokens: AccountTokens, parentId: String): List<JsonObject> {
        val replies = mutableListOf<JsonObject>()
        var pageToken: String? = null
        var pages = 0
        do {
            val json = api.call {
                httpClient.get("${endpoints.youtube}/comments") {
                    bearerAuth(tokens.accessToken)
                    parameter("part", "snippet")
                    parameter("parentId", parentId)
                    parameter("maxResults", "100")
                    parameter("textFormat", "plainText")
                    pageToken?.let { parameter("pageToken", it) }
                }
            }
            replies += json.array("items").orEmpty().mapNotNull { it as? JsonObject }
            pageToken = json.string("nextPageToken")
            pages++
        } while (pageToken != null && pages < MAX_COMMENT_PAGES)
        return replies
    }

    private fun comment(json: JsonObject, parentId: String?): RemoteComment {
        val snippet = json.obj("snippet")
        return RemoteComment(
            remoteId = json.string("id").orEmpty(),
            parentRemoteId = parentId,
            authorRemoteId = snippet?.obj("authorChannelId")?.string("value"),
            authorUsername = snippet?.string("authorDisplayName")?.removePrefix("@"),
            text = snippet?.string("textDisplay") ?: snippet?.string("textOriginal").orEmpty(),
            postedAt = parseTimestamp(snippet?.string("publishedAt")) ?: clock.now(),
            likeCount = snippet?.long("likeCount"),
        )
    }

    override suspend fun replyToComment(account: Account, tokens: AccountTokens, commentRemoteId: String, text: String): String {
        // Threads are flat: a reply to a reply goes to its thread. Reply ids are "<thread id>.<reply id>".
        val parentId = commentRemoteId.substringBefore('.')
        val json = api.call {
            httpClient.post("${endpoints.youtube}/comments") {
                bearerAuth(tokens.accessToken)
                parameter("part", "snippet")
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    putJsonObject("snippet") {
                        put("parentId", parentId)
                        put("textOriginal", text)
                    }
                }.toString())
            }
        }
        return json.string("id") ?: throw PlatformException.Transient("YouTube did not return the reply id.")
    }

    private suspend fun HttpResponse.jsonOrNull(): JsonObject? =
        runCatching { Json.parseToJsonElement(bodyAsText()) as? JsonObject }.getOrNull()

    companion object {

        val SCOPES = listOf(
            "https://www.googleapis.com/auth/youtube.upload",
            "https://www.googleapis.com/auth/youtube.readonly",
            "https://www.googleapis.com/auth/yt-analytics.readonly",
            "https://www.googleapis.com/auth/youtube.force-ssl",
        )
        private val REQUIRED_SCOPES = setOf(
            "https://www.googleapis.com/auth/youtube.upload",
            "https://www.googleapis.com/auth/youtube.readonly",
        )

        private val ANALYTICS_METRICS = listOf(
            "views", "engagedViews", "likes", "comments", "shares",
            "estimatedMinutesWatched", "averageViewDuration", "averageViewPercentage", "subscribersGained",
        )

        /** A multiple of 256 KiB, as the resumable protocol requires for every chunk but the last. */
        const val CHUNK_BYTES = 32 * 256 * 1024
        private const val RESUME_INCOMPLETE = 308
        private const val MAX_SHORT_SECONDS = 180.0

        /** A safety stop: 200 pages of 50, the last 10,000 uploads. */
        private const val MAX_IMPORT_PAGES = 200
        private const val MAX_TITLE = 100
        private const val MAX_DESCRIPTION_BYTES = 5000
        private const val MAX_TAGS_LENGTH = 500
        private const val MAX_COMMENT_PAGES = 10
        private const val CATEGORY_PEOPLE_AND_BLOGS = "22"

        /** The post's title, else the first line of its caption, cut to YouTube's limit. */
        fun title(post: Post): String {
            // A title of its own is kept whole (validation reports it when too long); a caption line is cut.
            post.title?.takeIf { it.isNotBlank() }?.let { return it.trim() }
            return (post.caption.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: "Short").take(MAX_TITLE)
        }

        fun shortUrl(id: String) = "https://www.youtube.com/shorts/$id"

        private val ID = Regex("^[A-Za-z0-9_-]{11}$")
        private val IN_URL = Regex("(?:youtu\\.be/|/shorts/|/live/|/embed/|[?&]v=)([A-Za-z0-9_-]{11})")

        /** The video id of a link (watch, shorts, youtu.be, embed) or of a bare id. */
        fun videoId(reference: String): String? {
            val trimmed = reference.trim()
            if (ID.matches(trimmed)) return trimmed
            return IN_URL.find(trimmed)?.groupValues?.get(1)
        }

    }

}
