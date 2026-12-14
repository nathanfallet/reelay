package me.nathanfallet.reelay.infrastructure.platforms.tiktok

import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import me.nathanfallet.reelay.domain.models.accounts.Account
import me.nathanfallet.reelay.domain.models.accounts.AccountTokens
import me.nathanfallet.reelay.domain.models.accounts.AuthorizationRequest
import me.nathanfallet.reelay.domain.models.accounts.ConnectedAccount
import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.models.media.MediaKind
import me.nathanfallet.reelay.domain.models.metrics.MetricValues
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
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Where the TikTok APIs live; overridable for tests. */
data class TikTokEndpoints(
    val authorize: String = "https://www.tiktok.com/v2/auth/authorize/",
    val api: String = "https://open.tiktokapis.com",
)

/**
 * TikTok, through the developer APIs: Login Kit, the Content Posting API in its upload (inbox) flow,
 * and the Display API for counts. See docs/platforms/tiktok.md.
 *
 * Publishing sends the video to the creator's TikTok inbox as a draft; the creator opens the
 * notification in the app and posts it. reelay then watches the upload's status until TikTok gives the
 * public video id, and measures it from there: no link to paste. The Display API only sees public
 * videos and has no watch time, retention or comments.
 */
class TikTokAdapter(
    private val httpClient: HttpClient,
    private val runtimeSettings: RuntimeSettings,
    private val mediaStorage: MediaStorage,
    private val endpoints: TikTokEndpoints = TikTokEndpoints(),
    private val clock: Clock = Clock.System,
) : PlatformAdapter {

    override val platform = Platform.TIKTOK

    override val capabilities = setOf(Capability.INBOX_DRAFT, Capability.METRICS, Capability.IMPORT)

    override val publicationMethod = PublicationMethod.INBOX_DRAFT

    override suspend fun isConfigured(): Boolean =
        runtimeSettings.string(Setting.TIKTOK_CLIENT_KEY) != null && runtimeSettings.string(Setting.TIKTOK_CLIENT_SECRET) != null

    override fun validate(post: Post, media: List<MediaAsset>): List<String> {
        val video = media.singleOrNull()?.takeIf { it.kind == MediaKind.VIDEO }
            ?: return listOf("TikTok drafts are a single video; photo posts need a verified domain and are not supported.")
        val problems = mutableListOf<String>()
        if (video.contentType !in VIDEO_TYPES) problems += "TikTok takes MP4, QuickTime or WebM videos, not ${video.contentType}."
        if (video.sizeBytes > MAX_VIDEO_BYTES) problems += "TikTok takes videos up to 4 GB."
        return problems
    }

    // ---- Authorization ----

    override suspend fun authorizationRequest(redirectUri: String, state: String): AuthorizationRequest {
        val url = URLBuilder(endpoints.authorize).apply {
            parameters.append("client_key", runtimeSettings.require(Setting.TIKTOK_CLIENT_KEY))
            parameters.append("scope", SCOPES.joinToString(","))
            parameters.append("response_type", "code")
            parameters.append("redirect_uri", redirectUri)
            parameters.append("state", state)
        }.buildString()
        return AuthorizationRequest(url)
    }

    override suspend fun completeAuthorization(code: String, redirectUri: String, codeVerifier: String?): List<ConnectedAccount> {
        val clientKey = runtimeSettings.require(Setting.TIKTOK_CLIENT_KEY)
        val clientSecret = runtimeSettings.require(Setting.TIKTOK_CLIENT_SECRET)
        val tokens = tokensFrom(
            token {
                httpClient.submitForm("${endpoints.api}/v2/oauth/token/", parameters {
                    append("client_key", clientKey)
                    append("client_secret", clientSecret)
                    append("code", code)
                    append("grant_type", "authorization_code")
                    append("redirect_uri", redirectUri)
                })
            },
            previous = null,
        )
        val missing = REQUIRED_SCOPES - tokens.scopes.toSet()
        if (tokens.scopes.isNotEmpty() && missing.isNotEmpty()) {
            throw PlatformException.Rejected("Some permissions were not granted (${missing.joinToString()}): connect again and allow them all.")
        }
        val user = data {
            httpClient.get("${endpoints.api}/v2/user/info/") {
                bearerAuth(tokens.accessToken)
                parameter("fields", "open_id,display_name,avatar_url,username")
            }
        }.obj("user") ?: throw PlatformException.Rejected("TikTok did not return the account.")
        val openId = user.string("open_id") ?: throw PlatformException.Rejected("TikTok did not return the account id.")
        return listOf(ConnectedAccount(
            remoteId = openId,
            username = user.string("username") ?: user.string("display_name") ?: openId,
            displayName = user.string("display_name"),
            profilePictureUrl = user.string("avatar_url"),
            tokens = tokens,
        ))
    }

    override suspend fun refreshTokens(account: Account, tokens: AccountTokens): AccountTokens {
        val refreshToken = tokens.refreshToken ?: throw PlatformException.AuthExpired("No refresh token: reconnect @${account.username}.")
        val clientKey = runtimeSettings.require(Setting.TIKTOK_CLIENT_KEY)
        val clientSecret = runtimeSettings.require(Setting.TIKTOK_CLIENT_SECRET)
        // The refresh token rotates: the new one replaces the old, which stops working.
        return tokensFrom(
            token {
                httpClient.submitForm("${endpoints.api}/v2/oauth/token/", parameters {
                    append("client_key", clientKey)
                    append("client_secret", clientSecret)
                    append("grant_type", "refresh_token")
                    append("refresh_token", refreshToken)
                })
            },
            previous = tokens,
        )
    }

    /** Access tokens last 2 hours: renewed ten minutes before. */
    override fun nextTokenRefresh(tokens: AccountTokens, now: Instant): Instant? =
        tokens.accessTokenExpiresAt?.let { maxOf(now + 1.minutes, it - 10.minutes) }

    private fun tokensFrom(json: JsonObject, previous: AccountTokens?): AccountTokens {
        val now = clock.now()
        return AccountTokens(
            accessToken = json.string("access_token") ?: throw PlatformException.Rejected("TikTok did not return an access token."),
            refreshToken = json.string("refresh_token") ?: previous?.refreshToken,
            accessTokenExpiresAt = json.long("expires_in")?.let { now + it.seconds },
            refreshTokenExpiresAt = json.long("refresh_expires_in")?.let { now + it.seconds } ?: previous?.refreshTokenExpiresAt,
            scopes = json.string("scope")?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: previous?.scopes.orEmpty(),
        )
    }

    // ---- Publishing ----

    override suspend fun publish(account: Account, tokens: AccountTokens, request: PublishRequest): PublishOutcome {
        val progress = request.progress?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
        val publishId = progress?.string("publishId")
        if (publishId != null) return checkStatus(account, tokens, publishId, progress)

        val video = request.media.singleOrNull()?.asset?.takeIf { it.kind == MediaKind.VIDEO }
            ?: throw PlatformException.Rejected("TikTok drafts are a single video.")
        val newId = upload(tokens, video)
        return PublishOutcome.InProgress(progress(newId, inboxAt = null), PROCESSING_POLL)
    }

    /** Opens an upload and sends every chunk, in order. Returns the publish id to follow. */
    private suspend fun upload(tokens: AccountTokens, video: MediaAsset): String {
        val size = video.sizeBytes
        // Under 5 MB: one chunk. Otherwise 10 MB chunks, the last one taking the remainder (up to 20 MB).
        val chunkSize = if (size < MIN_CHUNK_BYTES) size else CHUNK_BYTES
        val chunkCount = maxOf(1L, size / chunkSize)
        val init = data {
            httpClient.post("${endpoints.api}/v2/post/publish/inbox/video/init/") {
                bearerAuth(tokens.accessToken)
                contentType(ContentType.Application.Json.withCharset(Charsets.UTF_8))
                setBody(buildJsonObject {
                    putJsonObject("source_info") {
                        put("source", "FILE_UPLOAD")
                        put("video_size", size)
                        put("chunk_size", chunkSize)
                        put("total_chunk_count", chunkCount)
                    }
                }.toString())
            }
        }
        val publishId = init.string("publish_id") ?: throw PlatformException.Transient("TikTok did not open an upload.")
        val uploadUrl = init.string("upload_url") ?: throw PlatformException.Transient("TikTok did not give an upload URL.")

        for (index in 0 until chunkCount) {
            val first = index * chunkSize
            val last = if (index == chunkCount - 1) size - 1 else first + chunkSize - 1
            val bytes = mediaStorage.read(video.storageKey, first, (last - first + 1).toInt())
            val response = send {
                httpClient.put(uploadUrl) {
                    header(HttpHeaders.ContentRange, "bytes $first-$last/$size")
                    contentType(ContentType.parse(video.contentType))
                    setBody(bytes)
                }
            }
            when {
                response.status.isSuccess() -> Unit // 206 for a chunk, 201 once the last one is in
                response.status == HttpStatusCode.Forbidden || response.status == HttpStatusCode.NotFound ->
                    throw PlatformException.Transient("TikTok's upload link expired; the upload starts again.")

                response.status.value >= 500 -> throw PlatformException.Transient("TikTok failed to take a chunk (HTTP ${response.status.value}).")
                else -> throw PlatformException.Rejected("TikTok refused the video (HTTP ${response.status.value}).")
            }
        }
        return publishId
    }

    /** Follows an upload: processing, in the inbox, posted (then its public id), or failed. */
    private suspend fun checkStatus(account: Account, tokens: AccountTokens, publishId: String, progress: JsonObject): PublishOutcome {
        val status = data {
            httpClient.post("${endpoints.api}/v2/post/publish/status/fetch/") {
                bearerAuth(tokens.accessToken)
                contentType(ContentType.Application.Json.withCharset(Charsets.UTF_8))
                setBody(buildJsonObject { put("publish_id", publishId) }.toString())
            }
        }
        val now = clock.now()
        val inboxAt = progress.long("inboxAt")?.let { Instant.fromEpochSeconds(it) }
        return when (status.string("status")) {
            "PROCESSING_UPLOAD", "PROCESSING_DOWNLOAD" -> PublishOutcome.InProgress(progress(publishId, inboxAt), PROCESSING_POLL)
            "FAILED" -> {
                val reason = status.string("fail_reason") ?: "unknown"
                if (reason == "internal") throw PlatformException.Transient("TikTok failed to process the video (internal); trying again.")
                throw PlatformException.Rejected("TikTok refused the draft: $reason.")
            }

            "PUBLISH_COMPLETE" -> {
                val id = status.array("publicaly_available_post_id")?.firstNotNullOfOrNull { (it as? JsonPrimitive)?.contentOrNull }
                    ?: status.array("publicly_available_post_id")?.firstNotNullOfOrNull { (it as? JsonPrimitive)?.contentOrNull }
                if (id != null) {
                    val video = queryVideo(tokens, id)
                    PublishOutcome.Published(
                        id,
                        video?.string("share_url") ?: videoUrl(account, id),
                        video?.long("create_time")?.let { Instant.fromEpochSeconds(it) } ?: now,
                    )
                } else {
                    // Posted, but not public (private account, under moderation): TikTok gives the id once it is.
                    awaiting(publishId, inboxAt ?: now, now, "Posted on TikTok; waiting for it to be public to measure it.")
                }
            }

            else -> awaiting( // SEND_TO_USER_INBOX
                publishId, inboxAt ?: now, now,
                "The video is in @${account.username}'s TikTok inbox: open the notification in the TikTok app, " +
                        "add the caption and post it. reelay picks the video up by itself once it is public.",
            )
        }
    }

    private fun awaiting(publishId: String, inboxAt: Instant, now: Instant, message: String): PublishOutcome.AwaitingCreator {
        val watching = now - inboxAt < WATCH_DRAFTS_FOR
        return PublishOutcome.AwaitingCreator(
            progress(publishId, inboxAt),
            if (watching) message else "$message reelay stopped looking ${WATCH_DRAFTS_FOR.inWholeDays} days after the draft was sent.",
            checkAfter = if (watching) DRAFT_POLL else null,
        )
    }

    private fun progress(publishId: String, inboxAt: Instant?) = buildJsonObject {
        put("publishId", publishId)
        inboxAt?.let { put("inboxAt", it.epochSeconds) }
    }.toString()

    override suspend fun resolveManualPublication(account: Account, tokens: AccountTokens, reference: String): ResolvedPublication {
        val id = videoId(reference) ?: throw PlatformException.Rejected("\"$reference\" is not a TikTok video link or id.")
        val video = queryVideo(tokens, id)
            ?: throw PlatformException.Rejected("Video $id is not among @${account.username}'s public videos.")
        return ResolvedPublication(
            id,
            video.string("share_url") ?: videoUrl(account, id),
            video.long("create_time")?.let { Instant.fromEpochSeconds(it) },
        )
    }

    /**
     * The account's public videos, newest first, from the Display API's video list (20 per page, paged
     * by a `create_time` cursor). TikTok only lists public videos: private ones can't be imported.
     */
    override suspend fun listPublished(account: Account, tokens: AccountTokens, after: Instant?): List<RemotePublication> {
        val found = mutableListOf<RemotePublication>()
        var cursor: Long? = null
        repeat(MAX_LIST_PAGES) {
            val page = data {
                httpClient.post("${endpoints.api}/v2/video/list/") {
                    bearerAuth(tokens.accessToken)
                    parameter("fields", LIST_FIELDS)
                    contentType(ContentType.Application.Json.withCharset(Charsets.UTF_8))
                    setBody(buildJsonObject {
                        put("max_count", 20)
                        cursor?.let { put("cursor", it) }
                    }.toString())
                }
            }
            for (video in page.array("videos").orEmpty().mapNotNull { it as? JsonObject }) {
                val id = video.string("id") ?: continue
                val publishedAt = video.long("create_time")?.let { Instant.fromEpochSeconds(it) } ?: continue
                if (after != null && publishedAt <= after) return found
                found += RemotePublication(
                    remoteId = id,
                    remoteUrl = video.string("share_url") ?: videoUrl(account, id),
                    publishedAt = publishedAt,
                    caption = video.string("video_description") ?: video.string("title").orEmpty(),
                    title = video.string("title")?.takeIf { it.isNotBlank() },
                )
            }
            if (page.bool("has_more") != true) return found
            cursor = page.long("cursor") ?: return found
        }
        return found
    }

    // ---- Measuring ----

    override suspend fun fetchMetrics(account: Account, tokens: AccountTokens, publication: Publication): MetricValues {
        val id = publication.remoteId ?: throw PlatformException.Rejected("The publication has no TikTok id.")
        val video = queryVideo(tokens, id)
            ?: throw PlatformException.Rejected("TikTok gives no data for video $id: it is private or deleted (only public videos are measured).")
        return MetricValues(
            views = video.long("view_count"),
            likes = video.long("like_count"),
            comments = video.long("comment_count"),
            shares = video.long("share_count"),
            raw = video.toString(),
        )
    }

    /** One of the account's public videos, null when TikTok does not return it. */
    private suspend fun queryVideo(tokens: AccountTokens, id: String): JsonObject? = data {
        httpClient.post("${endpoints.api}/v2/video/query/") {
            bearerAuth(tokens.accessToken)
            parameter("fields", VIDEO_FIELDS)
            contentType(ContentType.Application.Json.withCharset(Charsets.UTF_8))
            setBody(buildJsonObject {
                putJsonObject("filters") { putJsonArray("video_ids") { add(id) } }
            }.toString())
        }
    }.array("videos")?.firstOrNull { (it as? JsonObject)?.string("id") == id } as? JsonObject

    // ---- HTTP ----

    /** Runs an API request and returns its `data`, or throws the [PlatformException] its `error` maps to. */
    private suspend fun data(request: suspend () -> HttpResponse): JsonObject {
        val response = send(request)
        val json = runCatching { Json.parseToJsonElement(response.bodyAsText()) as? JsonObject }.getOrNull()
        val error = json?.obj("error")
        val code = error?.string("code")
        if (response.status.isSuccess() && (code == null || code == "ok")) return json?.obj("data") ?: JsonObject(emptyMap())
        throw error(response.status, code, error?.string("message"))
    }

    /** Runs an OAuth token request (its errors are top-level `error` / `error_description`). */
    private suspend fun token(request: suspend () -> HttpResponse): JsonObject {
        val response = send(request)
        val json = runCatching { Json.parseToJsonElement(response.bodyAsText()) as? JsonObject }.getOrNull()
        val code = (json?.get("error") as? JsonPrimitive)?.contentOrNull
        if (response.status.isSuccess() && json?.string("access_token") != null) return json
        val message = "TikTok: ${json?.string("error_description") ?: code ?: "HTTP ${response.status.value}"}"
        throw when (code) {
            "invalid_grant", "invalid_token" -> PlatformException.AuthExpired(message)
            else -> if (response.status.value >= 500) PlatformException.Transient(message) else PlatformException.Rejected(message)
        }
    }

    private suspend fun send(request: suspend () -> HttpResponse): HttpResponse = try {
        request()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // The exception's message may hold a URL with a token: only its type goes out.
        throw PlatformException.Transient("TikTok could not be reached (${e::class.simpleName}).")
    }

    companion object {

        val SCOPES = listOf("user.info.basic", "user.info.profile", "video.upload", "video.list")
        private const val LIST_FIELDS = "id,title,video_description,create_time,share_url"

        /** A safety stop: 250 pages of 20, the last 5,000 videos. */
        private const val MAX_LIST_PAGES = 250
        private val REQUIRED_SCOPES = setOf("user.info.basic", "video.upload", "video.list")
        private const val VIDEO_FIELDS = "id,create_time,share_url,duration,view_count,like_count,comment_count,share_count"

        private val VIDEO_TYPES = setOf("video/mp4", "video/quicktime", "video/webm")
        private const val MAX_VIDEO_BYTES = 4L * 1024 * 1024 * 1024
        private const val MIN_CHUNK_BYTES = 5L * 1024 * 1024
        const val CHUNK_BYTES = 10L * 1024 * 1024

        private val PROCESSING_POLL = 10.seconds
        private val DRAFT_POLL = 10.minutes
        private val WATCH_DRAFTS_FOR = 7.days

        fun error(status: HttpStatusCode, code: String?, message: String?): PlatformException {
            val text = "TikTok: ${message?.takeIf { it.isNotBlank() } ?: code ?: "HTTP ${status.value}"}" +
                    (code?.takeIf { message != null && it != "ok" }?.let { " ($it)" } ?: "")
            return when {
                code == "access_token_invalid" || code == "scope_not_authorized" || status == HttpStatusCode.Unauthorized ->
                    PlatformException.AuthExpired(text)

                code == "rate_limit_exceeded" || status == HttpStatusCode.TooManyRequests -> PlatformException.RateLimited(text, 1.minutes)
                code == "spam_risk_user_banned_from_posting" -> PlatformException.Rejected(text)
                code != null && code.startsWith("spam_risk") -> PlatformException.RateLimited(text, SPAM_BACKOFF)
                code == "internal_error" || status.value >= 500 -> PlatformException.Transient(text)
                else -> PlatformException.Rejected(text)
            }
        }

        /** TikTok caps pending inbox drafts at 5 per 24 hours: wait a good part of that window. */
        private val SPAM_BACKOFF: Duration = 6.hours

        private val ID_IN_URL = Regex("/(?:video|photo)/(\\d+)")
        private val DIGITS = Regex("^\\d{6,}$")

        /** The video id of a TikTok link or a bare id. */
        fun videoId(reference: String): String? {
            val trimmed = reference.trim()
            if (DIGITS.matches(trimmed)) return trimmed
            return ID_IN_URL.find(trimmed)?.groupValues?.get(1)
        }

        fun videoUrl(account: Account, id: String) = "https://www.tiktok.com/@${account.username}/video/$id"

    }

}
