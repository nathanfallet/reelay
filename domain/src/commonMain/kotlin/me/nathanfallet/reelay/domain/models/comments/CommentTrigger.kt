package me.nathanfallet.reelay.domain.models.comments

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * A comment-to-DM rule on a post: when a comment contains [keyword] (case- and accent-insensitive,
 * whole word), send [dmMessage] as a private reply, and optionally answer publicly with [publicReply]
 * (e.g. "Sent you a DM!"). Each person gets it **once per post**, whatever they comment afterwards.
 */
@Serializable
data class CommentTrigger(
    val id: Long,
    val postId: Long,
    val keyword: String,
    val dmMessage: String,
    val publicReply: String?,
    val active: Boolean,
    val createdAt: Instant,
)

/** What it takes to create a trigger. */
data class CommentTriggerPayload(
    val postId: Long,
    val keyword: String,
    val dmMessage: String,
    val publicReply: String? = null,
)

/**
 * The record that a trigger fired for a person on a post — the uniqueness guard (one per person per
 * post) and the DM journal in one. Reserved before anything is sent, so a crash between two steps can
 * never send twice.
 */
@Serializable
data class TriggerDelivery(
    val id: Long,
    val triggerId: Long,
    val postId: Long,
    val publicationId: Long,
    val commentId: Long,
    val recipientKey: String,
    val recipientUsername: String?,
    val dmStatus: DeliveryStatus,
    val dmError: String?,
    val publicReplyStatus: DeliveryStatus?,
    val publicReplyError: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
)

/**
 * Whether [text] contains the trigger's keyword: case-insensitive, as a whole word or phrase
 * ("link" matches "Link please!" but not "unlinked").
 */
fun CommentTrigger.matches(text: String): Boolean {
    val needle = keyword.trim().lowercase()
    if (needle.isEmpty()) return false
    val haystack = text.lowercase()
    var start = haystack.indexOf(needle)
    while (start >= 0) {
        val end = start + needle.length
        val before = haystack.getOrNull(start - 1)
        val after = haystack.getOrNull(end)
        val boundedBefore = before == null || !before.isLetterOrDigit() || !needle.first().isLetterOrDigit()
        val boundedAfter = after == null || !after.isLetterOrDigit() || !needle.last().isLetterOrDigit()
        if (boundedBefore && boundedAfter) return true
        start = haystack.indexOf(needle, start + 1)
    }
    return false
}
