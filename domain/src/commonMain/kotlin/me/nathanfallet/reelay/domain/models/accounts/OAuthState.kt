package me.nathanfallet.reelay.domain.models.accounts

import me.nathanfallet.reelay.domain.models.platforms.Platform
import kotlin.time.Instant

/**
 * A pending OAuth flow: the random [state] sent to the platform, and what the callback needs to finish
 * it ([codeVerifier] for PKCE, the exact [redirectUri]). Single use, expires after a few minutes.
 */
data class OAuthState(
    val state: String,
    val platform: Platform,
    val redirectUri: String,
    val codeVerifier: String?,
    val createdAt: Instant,
)

/** Where the browser goes to authorize, and the PKCE verifier to keep for the callback. */
data class AuthorizationRequest(
    val url: String,
    val codeVerifier: String? = null,
)
