package me.nathanfallet.reelay.presentation.extensions

import me.nathanfallet.reelay.api.requests.posts.PostRequest
import me.nathanfallet.reelay.domain.models.comments.CommentReplyState
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.posts.InvalidPostException
import me.nathanfallet.reelay.domain.models.posts.PostOptions
import me.nathanfallet.reelay.domain.models.posts.PostPayload
import me.nathanfallet.reelay.domain.models.posts.TrialReelStrategy
import me.nathanfallet.reelay.domain.models.publications.PublicationState

/** A platform from its slug or name (instagram, INSTAGRAM…); null when blank, an error when unknown. */
fun parsePlatform(value: String?): Platform? {
    if (value.isNullOrBlank()) return null
    return Platform.fromSlug(value.trim().lowercase())
        ?: Platform.entries.firstOrNull { it.name.equals(value.trim(), ignoreCase = true) }
        ?: throw IllegalArgumentException("Unknown platform: $value (use ${Platform.entries.joinToString { it.slug }}).")
}

/** Enum values from a comma-separated list; null when blank, an error naming the valid ones otherwise. */
inline fun <reified E : Enum<E>> parseEnumSet(value: String?, what: String): Set<E>? {
    if (value.isNullOrBlank()) return null
    val all = enumValues<E>()
    return value.split(",").map { it.trim() }.filter { it.isNotEmpty() }.map { name ->
        all.firstOrNull { it.name.equals(name, ignoreCase = true) }
            ?: throw IllegalArgumentException("Unknown $what: $name (use ${all.joinToString { it.name }}).")
    }.toSet()
}

fun parsePublicationStates(value: String?): Set<PublicationState>? = parseEnumSet<PublicationState>(value, "publication state")

fun parseReplyStates(value: String?): Set<CommentReplyState>? = parseEnumSet<CommentReplyState>(value, "reply state")

fun parseTrialReel(value: String?): TrialReelStrategy? = parseEnumSet<TrialReelStrategy>(value, "trial reel strategy")?.single()

/** Comma-separated ids. */
fun parseIds(value: String?): List<Long>? = value?.takeIf { it.isNotBlank() }?.split(",")?.map {
    it.trim().toLongOrNull() ?: throw IllegalArgumentException("Not an id: $it")
}

/** The domain payload of a post request. */
fun PostRequest.toPayload(): PostPayload {
    if (caption.length > 10_000) throw InvalidPostException(listOf("The caption is too long."))
    return PostPayload(
        title = title?.takeIf { it.isNotBlank() },
        caption = caption,
        hashtags = hashtags.map { it.trim() }.filter { it.isNotEmpty() },
        mediaIds = mediaIds,
        coverMediaId = coverMediaId,
        thumbOffsetMs = thumbOffsetMs,
        options = PostOptions(aiGenerated = aiGenerated, trialReel = parseTrialReel(trialReel), shareToFeed = shareToFeed),
        scheduledAt = scheduledAt,
    )
}
