package me.nathanfallet.reelay.infrastructure.platforms.instagram

import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.http.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import me.nathanfallet.reelay.domain.models.accounts.Account
import me.nathanfallet.reelay.domain.models.accounts.AccountTokens
import me.nathanfallet.reelay.domain.models.accounts.AuthorizationRequest
import me.nathanfallet.reelay.domain.models.accounts.ConnectedAccount
import me.nathanfallet.reelay.domain.models.accounts.AccountStats
import me.nathanfallet.reelay.domain.models.watch.DiscoveredAccount
import me.nathanfallet.reelay.domain.models.watch.DiscoveredMedia
import me.nathanfallet.reelay.domain.models.comments.RemoteComment
import me.nathanfallet.reelay.domain.models.comments.SentMessage
import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.models.media.MediaKind
import me.nathanfallet.reelay.domain.models.metrics.MetricValues
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.posts.Post
import me.nathanfallet.reelay.domain.models.posts.TrialReelStrategy
import me.nathanfallet.reelay.domain.models.publications.*
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import me.nathanfallet.reelay.domain.services.platforms.PlatformAdapter
import me.nathanfallet.reelay.domain.services.platforms.RemotePublication
import me.nathanfallet.reelay.domain.services.platforms.ResolvedPublication
import me.nathanfallet.reelay.infrastructure.platforms.*
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Instagram professional accounts, no Facebook Page needed, through either login setup Meta offers:
 * - **Unified login** (Meta apps created since late 2026, chosen when the configuration ID is set):
 *   Facebook Login for Business with a `config_id`, a business system-user token, graph.facebook.com,
 *   and the Instagram account ID in every path.
 * - **Instagram login** (older apps): Instagram's own OAuth, a 60-day Instagram user token refreshed
 *   weekly, graph.instagram.com and `/me`.
 * Each account keeps the setup that connected it ([AccountTokens.kind]). Request bodies are the same.
 *
 * Publishing goes through containers: Instagram downloads each media from a signed reelay URL,
 * processes it, then the container is published. Each step is a resumable [PublishOutcome.InProgress]
 * whose progress records the containers created so far, so a restart never creates them twice.
 */
class InstagramAdapter(
    private val httpClient: HttpClient,
    private val runtimeSettings: RuntimeSettings,
    private val graph: InstagramGraph = InstagramGraph(httpClient, runtimeSettings),
    private val clock: Clock = Clock.System,
) : PlatformAdapter {

    private val logger = org.slf4j.LoggerFactory.getLogger(InstagramAdapter::class.java)

    private val facebookGraph = graph.onFacebook()

    override val platform = Platform.INSTAGRAM

    override val capabilities = setOf(
        Capability.PUBLISH_VIDEO,
        Capability.PUBLISH_CAROUSEL,
        Capability.TRIAL_REEL,
        Capability.AI_LABEL,
        Capability.METRICS,
        Capability.READ_COMMENTS,
        Capability.REPLY_TO_COMMENT,
        Capability.PRIVATE_REPLY,
        Capability.IMPORT,
        Capability.ACCOUNT_STATS,
        Capability.ACCOUNT_DISCOVERY,
    )

    override val publicationMethod = PublicationMethod.API_DIRECT

    override val needsPublicMediaUrls = true

    override suspend fun isConfigured(): Boolean =
        runtimeSettings.string(Setting.INSTAGRAM_APP_ID) != null && runtimeSettings.string(Setting.INSTAGRAM_APP_SECRET) != null

    override fun validate(post: Post, media: List<MediaAsset>): List<String> {
        val problems = mutableListOf<String>()
        val caption = post.fullCaption
        if (caption.length > MAX_CAPTION) {
            problems += "The caption is ${caption.length} characters long; Instagram allows $MAX_CAPTION, hashtags included."
        }
        val hashtags = HASHTAG.findAll(caption).count()
        if (hashtags > MAX_HASHTAGS) problems += "The caption has $hashtags hashtags; Instagram allows $MAX_HASHTAGS."
        val mentions = MENTION.findAll(caption).count()
        if (mentions > MAX_MENTIONS) problems += "The caption mentions $mentions accounts; Instagram allows $MAX_MENTIONS."
        if (media.size > MAX_CAROUSEL) problems += "A carousel holds at most $MAX_CAROUSEL media; this one has ${media.size}."
        if (media.size == 1) {
            media.single().durationSeconds?.let { duration ->
                if (duration < MIN_REEL_SECONDS) problems += "A reel lasts at least $MIN_REEL_SECONDS s; this video lasts ${"%.1f".format(duration)} s."
                if (duration > MAX_REEL_SECONDS) problems += "A reel lasts at most 15 min; this video lasts ${(duration / 60).toInt()} min."
            }
        }
        media.filter { it.sizeBytes > MAX_VIDEO_BYTES }.forEach {
            problems += "${it.fileName} weighs ${it.sizeBytes / 1_000_000} MB; Instagram takes at most 300 MB."
        }
        media.filter { it.kind == MediaKind.IMAGE && it.contentType != "image/jpeg" }.forEach {
            problems += "${it.fileName} is ${it.contentType}; Instagram only publishes JPEG images."
        }
        return problems
    }

    // ---- Authorization ----

    override suspend fun authorizationRequest(redirectUri: String, state: String): AuthorizationRequest {
        runtimeSettings.string(Setting.INSTAGRAM_CONFIG_ID)?.let { configId ->
            val url = URLBuilder(graph.endpoints.facebookDialog).apply {
                parameters.append("client_id", runtimeSettings.require(Setting.INSTAGRAM_APP_ID))
                parameters.append("config_id", configId)
                parameters.append("redirect_uri", redirectUri)
                parameters.append("response_type", "code")
                parameters.append("state", state)
                // Always offer "Log in with Instagram" next to Facebook, even when the browser already
                // has a Facebook session (which Meta would otherwise continue with silently).
                parameters.append("prompt", "login")
            }.buildString()
            return AuthorizationRequest(url)
        }
        val url = URLBuilder(graph.endpoints.authorize).apply {
            parameters.append("client_id", runtimeSettings.require(Setting.INSTAGRAM_APP_ID))
            parameters.append("redirect_uri", redirectUri)
            parameters.append("response_type", "code")
            parameters.append("scope", SCOPES.joinToString(","))
            parameters.append("state", state)
        }.buildString()
        return AuthorizationRequest(url)
    }

    override suspend fun completeAuthorization(code: String, redirectUri: String, codeVerifier: String?): List<ConnectedAccount> =
        if (runtimeSettings.string(Setting.INSTAGRAM_CONFIG_ID) != null) completeUnified(code, redirectUri)
        else listOf(completeInstagramLogin(code, redirectUri))

    /**
     * Unified login: the code becomes a business system-user token (its expiry is set by the
     * configuration), which covers every Instagram account shared during the login.
     */
    private suspend fun completeUnified(code: String, redirectUri: String): List<ConnectedAccount> {
        val appId = runtimeSettings.require(Setting.INSTAGRAM_APP_ID)
        val appSecret = runtimeSettings.require(Setting.INSTAGRAM_APP_SECRET)
        val exchangeUrl = facebookGraph.url("oauth/access_token")
        val exchanged = facebookGraph.call {
            httpClient.get(exchangeUrl) {
                parameter("client_id", appId)
                parameter("client_secret", appSecret)
                parameter("redirect_uri", redirectUri)
                parameter("code", code)
            }
        }
        val tokens = tokensFrom(exchanged, emptyList()).copy(kind = UNIFIED)
        val shared = try {
            facebookGraph.get(
                "me/assigned_instagram_accounts", tokens.accessToken, mapOf("fields" to "id,username", "limit" to "100"),
            ).array("data").orEmpty().mapNotNull { it as? JsonObject }
        } catch (e: PlatformException.Rejected) {
            // Typically "(#100) Requires instagram_basic permission": the configuration asks for no Instagram access.
            throw PlatformException.Rejected("$NO_INSTAGRAM_ACCESS (${e.message})")
        }
        if (shared.isEmpty()) throw PlatformException.Rejected(NO_INSTAGRAM_ACCESS)
        return shared.mapNotNull { item ->
            val id = item.string("id") ?: return@mapNotNull null
            val profile = runCatching {
                facebookGraph.get(id, tokens.accessToken, mapOf("fields" to "username,name,profile_picture_url"))
            }.getOrNull()
            ConnectedAccount(
                remoteId = id,
                username = profile?.string("username") ?: item.string("username") ?: "unknown",
                displayName = profile?.string("name"),
                profilePictureUrl = profile?.string("profile_picture_url"),
                tokens = tokens,
            )
        }
    }

    /** Instagram login: a short-lived token, exchanged for a 60-day one, for the account that logged in. */
    private suspend fun completeInstagramLogin(code: String, redirectUri: String): ConnectedAccount {
        val appId = runtimeSettings.require(Setting.INSTAGRAM_APP_ID)
        val appSecret = runtimeSettings.require(Setting.INSTAGRAM_APP_SECRET)
        val short = graph.call {
            httpClient.submitForm(
                "${graph.endpoints.api}/oauth/access_token",
                parameters {
                    append("client_id", appId)
                    append("client_secret", appSecret)
                    append("grant_type", "authorization_code")
                    append("redirect_uri", redirectUri)
                    append("code", code.removeSuffix("#_"))
                },
            )
        }
        // Answered either flat or wrapped in a one-element `data` array.
        val shortToken = (short.array("data")?.firstOrNull() as? JsonObject ?: short)
        val shortAccessToken = shortToken.string("access_token")
            ?: throw PlatformException.Rejected("Instagram did not return an access token.")
        val permissions = shortToken.string("permissions")?.split(",")?.map { it.trim() }
            ?: (shortToken.array("permissions")?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull })
            ?: emptyList()

        val long = graph.call {
            httpClient.get("${graph.endpoints.graph}/access_token") {
                parameter("grant_type", "ig_exchange_token")
                parameter("client_secret", appSecret)
                parameter("access_token", shortAccessToken)
            }
        }
        val tokens = tokensFrom(long, permissions)
        val profile = graph.get("me", tokens.accessToken, mapOf("fields" to "user_id,username,name,profile_picture_url"))
        return ConnectedAccount(
            remoteId = profile.string("user_id") ?: profile.string("id")
            ?: throw PlatformException.Rejected("Instagram did not say which account this is."),
            username = profile.string("username") ?: "unknown",
            displayName = profile.string("name"),
            profilePictureUrl = profile.string("profile_picture_url"),
            tokens = tokens,
        )
    }

    override suspend fun refreshTokens(account: Account, tokens: AccountTokens): AccountTokens {
        // A system-user token has no refresh grant: its configuration decides whether it ever expires.
        if (tokens.kind == UNIFIED) return tokens
        val refreshed = graph.call {
            httpClient.get("${graph.endpoints.graph}/refresh_access_token") {
                parameter("grant_type", "ig_refresh_token")
                parameter("access_token", tokens.accessToken)
            }
        }
        return tokensFrom(refreshed, tokens.scopes)
    }

    /**
     * Instagram login tokens last 60 days and can be refreshed once a day old: refresh weekly, earlier
     * when the expiry comes first. Unified login tokens are never refreshed.
     */
    override fun nextTokenRefresh(tokens: AccountTokens, now: Instant): Instant? {
        if (tokens.kind == UNIFIED) return null
        val weekly = now + 7.days
        val expiresAt = tokens.accessTokenExpiresAt ?: return weekly
        return minOf(weekly, maxOf(expiresAt - 3.days, now + 1.hours))
    }

    private fun tokensFrom(json: JsonObject, scopes: List<String>): AccountTokens {
        val token = json.string("access_token") ?: throw PlatformException.Rejected("Instagram did not return an access token.")
        val expiresIn = json.long("expires_in")
        return AccountTokens(
            accessToken = token,
            accessTokenExpiresAt = expiresIn?.let { clock.now() + it.seconds },
            scopes = scopes,
        )
    }

    /** Where an account's calls go: the API its tokens belong to, and the node standing for the account. */
    private class Session(private val api: InstagramGraph, private val token: String, val owner: String) {
        suspend fun get(path: String, params: Map<String, String> = emptyMap()) = api.get(path, token, params)
        suspend fun getUrl(url: String) = api.getUrl(url, token)
        suspend fun post(path: String, form: Map<String, String>) = api.post(path, token, form)
        suspend fun postJson(path: String, body: JsonObject) = api.postJson(path, token, body)
    }

    private fun session(account: Account, tokens: AccountTokens): Session =
        if (tokens.kind == UNIFIED) Session(facebookGraph, tokens.accessToken, account.remoteId)
        else Session(graph, tokens.accessToken, "me")

    // ---- Publishing ----

    /** The containers created so far: the carousel children, then the container to publish. */
    @Serializable
    data class Progress(val children: List<String> = emptyList(), val container: String? = null)

    override suspend fun publish(account: Account, tokens: AccountTokens, request: PublishRequest): PublishOutcome {
        val s = session(account, tokens)
        val progress = request.progress?.let { Json.decodeFromString<Progress>(it) } ?: Progress()
        val carousel = request.media.size > 1

        if (progress.container == null) {
            if (!carousel) {
                val container = createReel(s, request)
                return inProgress(Progress(container = container), PROCESSING_POLL)
            }
            if (progress.children.isEmpty()) {
                val children = request.media.map { createCarouselItem(s, it) }
                return inProgress(Progress(children = children), PROCESSING_POLL)
            }
            val statuses = progress.children.map { status(s, it) }
            statuses.firstOrNull { it.first !in setOf(FINISHED, IN_PROGRESS) }?.let { (code, detail) ->
                throw failure(code, detail)
            }
            if (statuses.any { it.first != FINISHED }) return inProgress(progress, PROCESSING_POLL)
            val parent = createCarousel(s, request, progress.children)
            return inProgress(progress.copy(container = parent), 10.seconds)
        }

        val (code, detail) = status(s, progress.container)
        return when (code) {
            FINISHED -> publishContainer(s, progress.container)
            IN_PROGRESS -> inProgress(progress, PROCESSING_POLL)
            PUBLISHED -> findPublished(s, request)
            else -> throw failure(code, detail)
        }
    }

    private fun inProgress(progress: Progress, retryAfter: kotlin.time.Duration) =
        PublishOutcome.InProgress(Json.encodeToString(progress), retryAfter)

    private fun publicUrl(media: PublishMedia): String = media.publicUrl
        ?: throw PlatformException.NotConfigured("Instagram downloads the media from a public URL: set the public base URL in the settings.")

    private suspend fun createReel(s: Session, request: PublishRequest): String {
        val options = request.post.options
        val form = buildMap {
            put("media_type", "REELS")
            put("video_url", publicUrl(request.media.single()))
            put("caption", request.post.fullCaption)
            put("share_to_feed", options.shareToFeed.toString())
            request.cover?.let { put("cover_url", publicUrl(it)) }
                ?: request.post.thumbOffsetMs?.let { put("thumb_offset", it.toString()) }
            options.trialReel?.let { put("trial_params", trialParams(it)) }
            if (options.aiGenerated) put("is_ai_generated", "true")
        }
        return s.post("${s.owner}/media", form).string("id")
            ?: throw PlatformException.Transient("Instagram did not return a container id.")
    }

    private suspend fun createCarouselItem(s: Session, media: PublishMedia): String {
        val form = buildMap {
            put("is_carousel_item", "true")
            if (media.asset.kind == MediaKind.VIDEO) {
                put("media_type", "VIDEO")
                put("video_url", publicUrl(media))
            } else {
                put("image_url", publicUrl(media))
            }
        }
        return s.post("${s.owner}/media", form).string("id")
            ?: throw PlatformException.Transient("Instagram did not return a container id.")
    }

    private suspend fun createCarousel(s: Session, request: PublishRequest, children: List<String>): String {
        val form = buildMap {
            put("media_type", "CAROUSEL")
            put("children", children.joinToString(","))
            put("caption", request.post.fullCaption)
            if (request.post.options.aiGenerated) put("is_ai_generated", "true")
        }
        return s.post("${s.owner}/media", form).string("id")
            ?: throw PlatformException.Transient("Instagram did not return a container id.")
    }

    /** A container's `status_code`, with its detailed `status` (which carries the error, if any). */
    private suspend fun status(s: Session, container: String): Pair<String, String?> {
        val json = s.get(container, mapOf("fields" to "status_code,status"))
        return (json.string("status_code") ?: IN_PROGRESS) to json.string("status")
    }

    private fun failure(code: String, detail: String?): PlatformException = when (code) {
        EXPIRED -> PlatformException.Rejected("Instagram: the media container expired before being published (24 h). Retry the publication.")
        else -> PlatformException.Rejected("Instagram could not process the media ($code${detail?.let { ": $it" } ?: ""}).")
    }

    private suspend fun publishContainer(s: Session, container: String): PublishOutcome.Published {
        val id = s.post("${s.owner}/media_publish", mapOf("creation_id" to container)).string("id")
            ?: throw PlatformException.Transient("Instagram did not return the published media id.")
        val media = runCatching { s.get(id, mapOf("fields" to "permalink,timestamp")) }.getOrNull()
        return PublishOutcome.Published(
            remoteId = id,
            remoteUrl = media?.string("permalink"),
            publishedAt = parseTimestamp(media?.string("timestamp")) ?: clock.now(),
        )
    }

    /** The container says PUBLISHED but the answer was lost: find the media among the latest ones. */
    private suspend fun findPublished(s: Session, request: PublishRequest): PublishOutcome.Published {
        val recent = s.get("${s.owner}/media", mapOf("fields" to "id,permalink,timestamp,caption", "limit" to "10"))
        val since = request.publication.createdAt
        val match = recent.array("data").orEmpty().mapNotNull { it as? JsonObject }.firstOrNull {
            it.string("caption")?.trim() == request.post.fullCaption.trim() &&
                (parseTimestamp(it.string("timestamp")) ?: Instant.DISTANT_PAST) >= since
        } ?: throw PlatformException.Rejected(
            "Instagram published the media but it could not be found: register it by hand with its URL."
        )
        return PublishOutcome.Published(
            remoteId = match.string("id")!!,
            remoteUrl = match.string("permalink"),
            publishedAt = parseTimestamp(match.string("timestamp")) ?: clock.now(),
        )
    }

    override suspend fun resolveManualPublication(account: Account, tokens: AccountTokens, reference: String): ResolvedPublication {
        val s = session(account, tokens)
        val trimmed = reference.trim()
        val media = if (trimmed.all { it.isDigit() }) {
            s.get(trimmed, mapOf("fields" to "id,permalink,timestamp"))
        } else {
            val shortcode = SHORTCODE.find(trimmed)?.groupValues?.get(1)
                ?: throw PlatformException.Rejected("Not an Instagram post URL: $trimmed")
            findByShortcode(s, shortcode)
                ?: throw PlatformException.Rejected("This post is not among the latest media of @${account.username}.")
        }
        return ResolvedPublication(
            remoteId = media.string("id") ?: throw PlatformException.Rejected("Instagram did not return the media id."),
            remoteUrl = media.string("permalink"),
            publishedAt = parseTimestamp(media.string("timestamp")),
        )
    }

    private suspend fun findByShortcode(s: Session, shortcode: String): JsonObject? {
        var page = s.get("${s.owner}/media", mapOf("fields" to "id,permalink,timestamp,shortcode", "limit" to "50"))
        repeat(MAX_MEDIA_PAGES) {
            page.array("data").orEmpty().mapNotNull { it as? JsonObject }.firstOrNull {
                it.string("shortcode") == shortcode || it.string("permalink")?.contains("/$shortcode") == true
            }?.let { return it }
            val next = page.obj("paging")?.string("next") ?: return null
            page = s.getUrl(next)
        }
        return null
    }

    /** Every media of the account (reels, videos, photos, carousels), newest first, 50 per page. */
    override suspend fun listPublished(account: Account, tokens: AccountTokens, after: Instant?): List<RemotePublication> {
        val s = session(account, tokens)
        val found = mutableListOf<RemotePublication>()
        var page = s.get("${s.owner}/media", mapOf("fields" to "id,caption,media_type,permalink,timestamp", "limit" to "50"))
        repeat(MAX_IMPORT_PAGES) {
            for (media in page.array("data").orEmpty().mapNotNull { it as? JsonObject }) {
                val id = media.string("id") ?: continue
                val publishedAt = parseTimestamp(media.string("timestamp")) ?: continue
                if (after != null && publishedAt <= after) return found
                found += RemotePublication(id, media.string("permalink"), publishedAt, media.string("caption").orEmpty())
            }
            val next = page.obj("paging")?.string("next") ?: return found
            page = s.getUrl(next)
        }
        return found
    }

    // ---- Comment webhooks ----

    /**
     * Turns on the `comments` webhook for the account (`POST /{ig-id}/subscribed_apps`): Meta then
     * pushes each new comment to `/webhooks/instagram`. Needs the webhook configured on the Meta app
     * (callback URL, verify token, `comments` field); refused otherwise, which is logged, and the
     * polling keeps working.
     */
    override suspend fun subscribeToCommentNotifications(account: Account, tokens: AccountTokens): Boolean {
        val s = session(account, tokens)
        suspend fun subscribe(fields: String) =
            s.post("${s.owner}/subscribed_apps", mapOf("subscribed_fields" to fields)).bool("success") == true
        val subscribed = try {
            subscribe(WEBHOOK_FIELDS)
        } catch (e: PlatformException) {
            // Read receipts need messaging permissions the app may not have: comments alone still help.
            logger.warn("[instagram] webhooks ({}) refused for @{}: {}", WEBHOOK_FIELDS, account.username, e.message)
            try {
                subscribe("comments")
            } catch (e: PlatformException) {
                logger.warn("[instagram] comment webhooks refused for @{}: {}", account.username, e.message)
                return false
            }
        }
        if (subscribed) logger.info("[instagram] comment webhooks on for @{}", account.username)
        else logger.warn("[instagram] Meta did not confirm the comment webhooks for @{}", account.username)
        return subscribed
    }

    // ---- Measuring ----

    override suspend fun fetchAccountStats(account: Account, tokens: AccountTokens): AccountStats {
        val s = session(account, tokens)
        val json = s.get(s.owner, mapOf("fields" to "followers_count,follows_count,media_count"))
        return AccountStats(json.long("followers_count"), json.long("follows_count"), json.long("media_count"))
    }

    /**
     * Business Discovery: another professional account's followers and its latest posts with their views
     * (`view_count`, given for other accounts only), likes and comments, read on behalf of [account].
     * Meta documents it for the Facebook Login setup (graph.facebook.com); a refusal through an
     * Instagram login says so.
     */
    override suspend fun discoverAccount(account: Account, tokens: AccountTokens, username: String): DiscoveredAccount {
        val s = session(account, tokens)
        val fields = "business_discovery.username($username){username,name,followers_count,media_count," +
                "media.limit($DISCOVERY_MEDIA){$DISCOVERY_MEDIA_FIELDS}}"
        val json = try {
            s.get(s.owner, mapOf("fields" to fields))
        } catch (e: PlatformException.Rejected) {
            if (tokens.kind == UNIFIED) throw PlatformException.Rejected("@$username cannot be read (a personal account, or no such account). ${e.message}")
            throw PlatformException.Rejected(
                "@$username cannot be read through @${account.username}, connected with the Instagram login: Business " +
                    "Discovery needs the Facebook (Unified) login, or the account is personal. ${e.message}"
            )
        }
        val found = json.obj("business_discovery")
            ?: throw PlatformException.Rejected("Instagram returned nothing for @$username.")
        val media = found.obj("media")?.array("data").orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { item ->
            val id = item.string("id") ?: return@mapNotNull null
            val publishedAt = parseTimestamp(item.string("timestamp")) ?: return@mapNotNull null
            DiscoveredMedia(
                remoteId = id,
                permalink = item.string("permalink"),
                mediaType = item.string("media_type"),
                caption = item.string("caption").orEmpty(),
                publishedAt = publishedAt,
                views = item.long("view_count"),
                likes = item.long("like_count"),
                comments = item.long("comments_count"),
            )
        }
        return DiscoveredAccount(
            username = found.string("username") ?: username,
            name = found.string("name"),
            followers = found.long("followers_count"),
            mediaCount = found.long("media_count"),
            media = media,
        )
    }

    override suspend fun fetchMetrics(account: Account, tokens: AccountTokens, publication: Publication): MetricValues {
        val s = session(account, tokens)
        val id = publication.remoteId ?: throw PlatformException.Rejected("This publication has no Instagram id yet.")
        val media = s.get(id, mapOf("fields" to "media_type,like_count,comments_count"))
        // Reels (VIDEO) have the watch-time metrics; photos and carousels the feed ones.
        val names = if (media.string("media_type") == "VIDEO") REEL_METRICS else CAROUSEL_METRICS
        val (values, refusal) = insights(s, id, names)
        // Every insight refused is a permission problem (instagram_manage_insights), not "no data": say it.
        if (refusal != null) logger.warn("[instagram] insights refused for @{} media {}: {}", account.username, id, refusal)
        fun count(name: String) = values[name]?.toLong()
        return MetricValues(
            views = count("views"),
            reach = count("reach"),
            likes = count("likes") ?: media.long("like_count"),
            comments = count("comments") ?: media.long("comments_count"),
            shares = count("shares"),
            saves = count("saved"),
            reposts = count("reposts"),
            followsGained = count("follows"),
            profileVisits = count("profile_visits"),
            // Watch times come in milliseconds, the skip rate in percent.
            totalWatchTimeSeconds = values["ig_reels_video_view_total_time"]?.let { it / 1000 },
            averageWatchTimeSeconds = values["ig_reels_avg_watch_time"]?.let { it / 1000 },
            skipRate = values["reels_skip_rate"]?.let { it / 100 },
            raw = JsonObject(
                values.mapValues { JsonPrimitive(it.value) } + listOfNotNull(refusal?.let { "insightsRefused" to JsonPrimitive(it) })
            ).toString(),
        )
    }

    /**
     * The insights of a media, by metric name. Metrics Instagram has no data for are simply absent
     * (never 0). When the batch is refused (a metric not available for this media), each metric is
     * asked alone and the refused ones are skipped.
     */
    private suspend fun insights(s: Session, id: String, names: List<String>): Pair<Map<String, Double>, String?> = try {
        parseInsights(s.get("$id/insights", mapOf("metric" to names.joinToString(",")))) to null
    } catch (e: PlatformException.Rejected) {
        val refusals = mutableListOf<String>()
        val values = names.mapNotNull { name ->
            try {
                parseInsights(s.get("$id/insights", mapOf("metric" to name)))[name]?.let { name to it }
            } catch (e: PlatformException.Rejected) {
                refusals += e.message.orEmpty()
                null
            }
        }.toMap()
        // The reason only matters when nothing at all came back.
        values to refusals.takeIf { it.size == names.size }?.firstOrNull()
    }

    private fun parseInsights(json: JsonObject): Map<String, Double> =
        json.array("data").orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { metric ->
            val name = metric.string("name") ?: return@mapNotNull null
            val value = metric.obj("total_value")?.double("value")
                ?: (metric.array("values")?.firstOrNull() as? JsonObject)?.double("value")
                ?: return@mapNotNull null
            name to value
        }.toMap()

    // ---- Comments ----

    override suspend fun fetchComments(account: Account, tokens: AccountTokens, publication: Publication): List<RemoteComment> {
        val s = session(account, tokens)
        val id = publication.remoteId ?: return emptyList()
        var page = try {
            s.get("$id/comments", mapOf("fields" to COMMENT_FIELDS_WITH_REPLIES, "limit" to "50"))
        } catch (e: PlatformException.Rejected) {
            // `from` is not always available: fall back to the username alone.
            s.get("$id/comments", mapOf("fields" to COMMENT_FIELDS_WITH_REPLIES.replace(",from", ""), "limit" to "50"))
        }
        val comments = mutableListOf<RemoteComment>()
        repeat(MAX_COMMENT_PAGES) {
            page.array("data").orEmpty().mapNotNull { it as? JsonObject }.forEach { comment ->
                val parent = comment(comment, null) ?: return@forEach
                comments += parent
                comment.obj("replies")?.array("data").orEmpty().mapNotNull { it as? JsonObject }.forEach { reply ->
                    comment(reply, parent.remoteId)?.let { comments += it }
                }
            }
            val next = page.obj("paging")?.string("next") ?: return comments
            page = s.getUrl(next)
        }
        return comments
    }

    private fun comment(json: JsonObject, parentId: String?): RemoteComment? {
        val id = json.string("id") ?: return null
        val from = json.obj("from")
        return RemoteComment(
            remoteId = id,
            parentRemoteId = parentId ?: json.obj("parent_id")?.string("id"),
            authorRemoteId = from?.string("id"),
            authorUsername = json.string("username") ?: from?.string("username"),
            text = json.string("text").orEmpty(),
            postedAt = parseTimestamp(json.string("timestamp")) ?: clock.now(),
            likeCount = json.long("like_count"),
        )
    }

    override suspend fun replyToComment(account: Account, tokens: AccountTokens, commentRemoteId: String, text: String): String =
        session(account, tokens).post("$commentRemoteId/replies", mapOf("message" to text)).string("id")
            ?: throw PlatformException.Transient("Instagram did not return the reply id.")

    /** A private reply: one DM to the commenter, within 7 days of the comment. */
    override suspend fun sendPrivateReply(account: Account, tokens: AccountTokens, commentRemoteId: String, text: String): SentMessage {
        val body = buildJsonObject {
            putJsonObject("recipient") { put("comment_id", commentRemoteId) }
            putJsonObject("message") { put("text", text) }
        }
        val s = session(account, tokens)
        val answer = s.postJson("${s.owner}/messages", body)
        val messageId = answer.string("message_id")
            ?: throw PlatformException.Transient("Instagram did not return the message id.")
        // The recipient is the person's Instagram-scoped id: read receipts name the person by it.
        return SentMessage(messageId, answer.string("recipient_id"))
    }

    companion object {

        /** The webhook fields an account is subscribed to: new comments, and DM read receipts. */
        const val WEBHOOK_FIELDS = "comments,messaging_seen"

        /** [AccountTokens.kind] of a Unified login token. */
        const val UNIFIED = "unified"

        private const val NO_INSTAGRAM_ACCESS =
            "The login shared no Instagram account. Check that the configuration ID in Settings is the one " +
                    "created under API setup with Unified login (not under Facebook Login for Business), that " +
                    "this configuration asks for an Instagram account with instagram_basic, and that your Instagram " +
                    "account belongs to the business portfolio you picked. Then remove the app from Facebook's " +
                    "Business integrations settings and connect again."

        /** The Instagram login scopes; with Unified login, the configuration holds the permissions. */
        val SCOPES = listOf(
            "instagram_business_basic",
            "instagram_business_content_publish",
            "instagram_business_manage_comments",
            "instagram_business_manage_messages",
            "instagram_business_manage_insights",
        )

        /** The latest posts read per watched account and day. */
        const val DISCOVERY_MEDIA = 50
        private const val DISCOVERY_MEDIA_FIELDS = "id,caption,media_type,permalink,timestamp,like_count,comments_count,view_count"

        const val MAX_CAPTION = 2200
        const val MAX_HASHTAGS = 30
        const val MAX_MENTIONS = 20
        const val MAX_CAROUSEL = 20
        const val MIN_REEL_SECONDS = 3
        const val MAX_REEL_SECONDS = 15 * 60
        const val MAX_VIDEO_BYTES = 300L * 1024 * 1024

        private const val IN_PROGRESS = "IN_PROGRESS"
        private const val FINISHED = "FINISHED"
        private const val PUBLISHED = "PUBLISHED"
        private const val EXPIRED = "EXPIRED"

        /** Meta suggests checking a container about once a minute. */
        private val PROCESSING_POLL = 30.seconds

        private const val MAX_COMMENT_PAGES = 20
        private const val MAX_MEDIA_PAGES = 4

        /** A safety stop: 200 pages of 50, the last 10,000 media. */
        private const val MAX_IMPORT_PAGES = 200

        private val HASHTAG = Regex("#[\\p{L}\\p{N}_]+")
        private val MENTION = Regex("(?<![\\w.])@[A-Za-z0-9._]+")
        private val SHORTCODE = Regex("instagram\\.com/(?:[^/]+/)?(?:reels?|p|tv)/([A-Za-z0-9_-]+)")

        private const val COMMENT_FIELDS = "id,text,timestamp,username,from,like_count"
        private const val COMMENT_FIELDS_WITH_REPLIES = "$COMMENT_FIELDS,replies{$COMMENT_FIELDS}"

        val REEL_METRICS = listOf(
            "views", "reach", "likes", "comments", "shares", "saved", "reposts", "total_interactions",
            "ig_reels_avg_watch_time", "ig_reels_video_view_total_time", "reels_skip_rate",
        )
        val CAROUSEL_METRICS = listOf(
            "views", "reach", "likes", "comments", "shares", "saved", "reposts", "total_interactions",
            "follows", "profile_visits",
        )

        private fun trialParams(strategy: TrialReelStrategy): String =
            buildJsonObject { put("graduation_strategy", strategy.name) }.toString()

    }

}
