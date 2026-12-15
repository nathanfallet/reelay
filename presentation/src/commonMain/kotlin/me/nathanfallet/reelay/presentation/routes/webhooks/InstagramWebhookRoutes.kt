package me.nathanfallet.reelay.presentation.routes.webhooks

import io.ktor.http.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.json.*
import me.nathanfallet.reelay.domain.models.comments.CommentNotification
import me.nathanfallet.reelay.domain.models.comments.DmSeen
import me.nathanfallet.reelay.domain.models.comments.RemoteComment
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import me.nathanfallet.reelay.domain.usecases.comments.QueueCommentNotificationsUseCase
import me.nathanfallet.reelay.domain.usecases.comments.RecordDmSeenUseCase
import org.slf4j.LoggerFactory
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.time.Clock
import kotlin.time.Instant

/** What the Instagram webhook needs. */
data class InstagramWebhookRoutesDependencies(
    val queueCommentNotificationsUseCase: QueueCommentNotificationsUseCase,
    val runtimeSettings: RuntimeSettings,
    val recordDmSeenUseCase: RecordDmSeenUseCase,
)

private val logger = LoggerFactory.getLogger("me.nathanfallet.reelay.presentation.routes.webhooks.InstagramWebhook")

/**
 * The Instagram webhook (`/webhooks/instagram`, open: Meta calls it without reelay's token).
 * - `GET`: Meta's verification, answered with `hub.challenge` when `hub.verify_token` is the
 *   [Setting.INSTAGRAM_WEBHOOK_VERIFY_TOKEN] setting.
 * - `POST`: notifications, signed by Meta (`X-Hub-Signature-256`, HMAC-SHA256 of the body with the app
 *   secret). Each new comment is queued and the request answered at once; each read receipt
 *   (`messaging_seen`) marks the DMs that person opened. A notification whose signature does not match
 *   is refused.
 */
fun Route.instagramWebhookRoutes(dependencies: InstagramWebhookRoutesDependencies) = with(dependencies) {
    get("/webhooks/instagram") {
        val query = call.request.queryParameters
        val expected = runtimeSettings.string(Setting.INSTAGRAM_WEBHOOK_VERIFY_TOKEN)
        val presented = query["hub.verify_token"]
        val challenge = query["hub.challenge"]
        if (query["hub.mode"] != "subscribe" || expected == null || presented == null || challenge == null ||
            !MessageDigest.isEqual(presented.toByteArray(), expected.toByteArray())
        ) {
            logger.warn("[webhooks] instagram verification refused (verify token missing or different)")
            return@get call.respond(HttpStatusCode.Forbidden, "Verification refused.")
        }
        call.respondText(challenge)
    }

    post("/webhooks/instagram") {
        // The signature covers the exact bytes Meta sent.
        val bytes = call.receive<ByteArray>()
        val secret = runtimeSettings.string(Setting.INSTAGRAM_APP_SECRET)
            ?: return@post call.respond(HttpStatusCode.ServiceUnavailable, "The Instagram app secret is not set.")
        if (!validSignature(bytes, call.request.headers["X-Hub-Signature-256"], secret)) {
            logger.warn("[webhooks] instagram notification refused: bad or missing signature")
            return@post call.respond(HttpStatusCode.Forbidden, "Bad signature.")
        }
        val payload = runCatching { Json.parseToJsonElement(bytes.decodeToString()).jsonObject }.getOrNull()
            ?: return@post call.respond(HttpStatusCode.OK) // Nothing reelay can read: no point in Meta retrying.
        val now = Clock.System.now()
        val notifications = runCatching { parseInstagramComments(payload, now) }.getOrElse { emptyList() }
        if (notifications.isNotEmpty()) {
            queueCommentNotificationsUseCase(notifications)
            logger.info("[webhooks] instagram: {} comment(s) queued", notifications.size)
        }
        val receipts = runCatching { parseInstagramReadReceipts(payload, now) }.getOrElse { emptyList() }
        if (receipts.isNotEmpty()) {
            val marked = recordDmSeenUseCase(receipts)
            logger.info("[webhooks] instagram: {} read receipt(s), {} DM(s) marked seen", receipts.size, marked)
        }
        call.respond(HttpStatusCode.OK)
    }
}

/** Whether [header] (`sha256=<hex>`) is the HMAC-SHA256 of [body] with [secret]. */
internal fun validSignature(body: ByteArray, header: String?, secret: String): Boolean {
    val presented = header?.removePrefix("sha256=")?.lowercase() ?: return false
    val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(secret.toByteArray(), "HmacSHA256")) }
    val expected = mac.doFinal(body).joinToString("") { "%02x".format(it) }
    return MessageDigest.isEqual(presented.toByteArray(), expected.toByteArray())
}

/**
 * The comments of an Instagram notification. Two shapes exist: `entry[].changes[]{field, value}`
 * (Unified login, Facebook login) and `entry[]{field, value}` (Instagram login). The comment id is
 * `value.id` or `value.comment_id`; the payload has no comment time, so the entry's `time` stands in.
 */
internal fun parseInstagramComments(payload: JsonObject, now: Instant): List<CommentNotification> {
    if (payload["object"]?.jsonPrimitive?.contentOrNull != "instagram") return emptyList()
    return payload["entry"]?.jsonArray.orEmpty().mapNotNull { it as? JsonObject }.flatMap { entry ->
        val accountId = entry["id"]?.jsonPrimitive?.contentOrNull
        val time = entry["time"]?.jsonPrimitive?.longOrNull?.let(::epoch) ?: now
        val changes = entry["changes"]?.jsonArray?.mapNotNull { it as? JsonObject } ?: listOf(entry)
        changes.mapNotNull { change ->
            val field = change["field"]?.jsonPrimitive?.contentOrNull
            if (field != "comments" && field != "live_comments") return@mapNotNull null
            val value = change["value"] as? JsonObject ?: return@mapNotNull null
            val commentId = value.string("id") ?: value.string("comment_id") ?: return@mapNotNull null
            val mediaId = (value["media"] as? JsonObject)?.string("id") ?: return@mapNotNull null
            val from = value["from"] as? JsonObject
            CommentNotification(
                platform = Platform.INSTAGRAM,
                accountRemoteId = accountId,
                mediaRemoteId = mediaId,
                comment = RemoteComment(
                    remoteId = commentId,
                    parentRemoteId = value.string("parent_id"),
                    authorRemoteId = from?.string("id"),
                    authorUsername = from?.string("username"),
                    text = value.string("text").orEmpty(),
                    postedAt = minOf(time, now),
                    likeCount = null,
                ),
            )
        }
    }
}

/**
 * The read receipts (`messaging_seen`) of an Instagram notification: the person (`sender`) opened the
 * conversation with the account at `timestamp`; `read.mid` is the last message read, or Messenger's
 * `read.watermark` the time up to which everything was read. Found under `entry[].messaging[]`, or
 * `entry[].changes[]` with the field `messaging_seen` (Meta's test notifications).
 */
internal fun parseInstagramReadReceipts(payload: JsonObject, now: Instant): List<DmSeen> {
    if (payload["object"]?.jsonPrimitive?.contentOrNull != "instagram") return emptyList()
    return payload["entry"]?.jsonArray.orEmpty().mapNotNull { it as? JsonObject }.flatMap { entry ->
        val accountId = entry["id"]?.jsonPrimitive?.contentOrNull
        val events = entry["messaging"]?.jsonArray.orEmpty().mapNotNull { it as? JsonObject } +
            entry["changes"]?.jsonArray.orEmpty().mapNotNull { it as? JsonObject }
                .filter { it.string("field") == "messaging_seen" }
                .mapNotNull { it["value"] as? JsonObject }
        events.mapNotNull { event ->
            val read = event["read"] as? JsonObject ?: return@mapNotNull null
            val person = (event["sender"] as? JsonObject)?.string("id") ?: return@mapNotNull null
            if (person == accountId) return@mapNotNull null // The account reading its own inbox.
            val seenAt = minOf((event["timestamp"] as? JsonPrimitive)?.longOrNull?.let(::epoch) ?: now, now)
            val upTo = (read["watermark"] as? JsonPrimitive)?.longOrNull?.let(::epoch)?.let { minOf(it, seenAt) } ?: seenAt
            DmSeen(Platform.INSTAGRAM, accountId, person, read.string("mid"), upTo, seenAt)
        }
    }
}

private fun JsonObject.string(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull

/** A Meta time: seconds, or milliseconds on some deliveries. */
private fun epoch(value: Long) =
    if (value > 100_000_000_000) Instant.fromEpochMilliseconds(value) else Instant.fromEpochSeconds(value)
