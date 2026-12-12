package me.nathanfallet.reelay.api.requests.comments

import kotlinx.serialization.Serializable

/** An answer to a comment: public, or [private] (one DM to its author, within 7 days of it). */
@Serializable
data class ReplyToCommentRequest(
    val text: String,
    val private: Boolean = false,
)

/** Marks a comment as needing no answer, or as unanswered again. */
@Serializable
data class IgnoreCommentRequest(val ignored: Boolean = true)
