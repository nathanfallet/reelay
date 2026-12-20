package me.nathanfallet.reelay.api.requests.watch

import kotlinx.serialization.Serializable

/** Follow an account: its username (or profile link), and a free label to group it. */
@Serializable
data class FollowAccountRequest(val username: String, val niche: String? = null)
