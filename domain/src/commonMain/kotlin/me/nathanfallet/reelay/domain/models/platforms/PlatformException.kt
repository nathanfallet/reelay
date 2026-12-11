package me.nathanfallet.reelay.domain.models.platforms

import kotlin.time.Duration

/**
 * A platform call that did not succeed, classified so the use cases know what to do next. Adapters
 * translate every HTTP / API error into one of these; messages never contain a token.
 */
sealed class PlatformException(message: String, cause: Throwable? = null) : Exception(message, cause) {

    /** Too many calls: try again after [retryAfter] (the platform's hint, or a conservative default). */
    class RateLimited(message: String, val retryAfter: Duration) : PlatformException(message)

    /** The account's authorization is gone (expired, revoked): the human must reconnect it. */
    class AuthExpired(message: String) : PlatformException(message)

    /** The platform refused the request for good (invalid media, policy, quota of the day): no retry. */
    class Rejected(message: String) : PlatformException(message)

    /** A temporary failure (5xx, timeout, network): retry later. */
    class Transient(message: String, cause: Throwable? = null) : PlatformException(message, cause)

    /** The adapter does not declare this capability. A bug in the caller, never a platform answer. */
    class Unsupported(platform: Platform, capability: Capability) :
        PlatformException("${platform.label} does not support \"${capability.label}\" (see docs/PLATFORMS.md).")

    /** The platform's app credentials are missing from the settings. */
    class NotConfigured(message: String) : PlatformException(message)

}
