package me.nathanfallet.reelay.domain.models.comments

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * A comment-to-DM rule on a post: when a comment contains [keyword] anywhere (see [matches]: case- and
 * accent-insensitive, whole words, singular or plural), send [dmMessage] as a private reply, and
 * optionally answer publicly with [publicReply] (e.g. "Sent you a DM!"). Each person gets it **once per
 * post**, whatever they comment afterwards.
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
    /** The DM's id on the platform (Instagram's `message_id`, the `mid` of its read receipts). */
    val dmMessageId: String? = null,
    /** Who the platform says received the DM (Instagram's `recipient_id`, the person's scoped id). */
    val dmRecipientId: String? = null,
    /** When the person opened the DM, from the platform's read receipt; null while unknown. */
    val dmSeenAt: Instant? = null,
)

/** The DMs of a post (or of every post), by outcome. */
@Serializable
data class DeliverySummary(
    val sent: Int,
    val failed: Int,
    val pending: Int,
    /** Sent and opened (read receipt received). */
    val seen: Int,
)

/**
 * Whether [text] contains the trigger's keyword, anywhere in the comment:
 * - case- and accent-insensitive: "SAUCE", "Sauce" and "sâuce" match "sauce", "creme brulee" matches
 *   "Crème Brûlée";
 * - a final "s" or "x" is optional on both sides: "SAUCE" matches "sauces", "HARICOTS" matches "haricot";
 * - whole words only: "link" matches "Link please!" but not "unlinked";
 * - spaces, line breaks, punctuation, emojis and "#" around or between the words do not matter:
 *   "#sauce🔥", "sauce !!!" and "free\nguide" (for "free guide") all match.
 *
 * A keyword with no letter or digit at all (an emoji such as "🔥") is looked up as is, anywhere in the
 * comment. Otherwise its own punctuation is ignored ("#sauce" is the word "sauce").
 */
fun CommentTrigger.matches(text: String): Boolean {
    val needle = KeywordText.words(keyword)
    if (needle.isEmpty()) {
        val symbol = keyword.filterNot { it.isWhitespace() }
        return symbol.isNotEmpty() && text.filterNot { it.isWhitespace() }.contains(symbol)
    }
    val haystack = KeywordText.words(text)
    return (0..haystack.size - needle.size).any { start ->
        needle.indices.all { KeywordText.sameWord(haystack[start + it], needle[it]) }
    }
}
