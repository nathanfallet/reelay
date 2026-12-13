package me.nathanfallet.reelay.presentation.config

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Slows down token guessing on the login form: after [maxFailures] wrong tokens from one address
 * within [window], that address is refused until the oldest of those failures leaves the window.
 * A right token clears the address. Kept in memory: a restart forgets it, which is fine for one
 * instance.
 */
class LoginThrottle(
    private val clock: Clock = Clock.System,
    private val maxFailures: Int = 10,
    private val window: Duration = 15.minutes,
) {

    private val mutex = Mutex()
    private val failures = mutableMapOf<String, ArrayDeque<Instant>>()

    /** How long [address] must still wait, or null when it may try. */
    suspend fun retryAfter(address: String): Duration? = mutex.withLock {
        val recent = recent(address) ?: return null
        if (recent.size < maxFailures) return null
        recent.first() + window - clock.now()
    }

    suspend fun failed(address: String) = mutex.withLock {
        val recent = recent(address) ?: ArrayDeque<Instant>().also { failures[address] = it }
        recent.addLast(clock.now())
        // Keep the map small even under a spray of addresses.
        if (failures.size > MAX_ADDRESSES) failures.keys.toList().forEach { recent(it) }
    }

    suspend fun succeeded(address: String) = mutex.withLock { failures.remove(address) }

    /** The failures of [address] still in the window, dropping the older ones. */
    private fun recent(address: String): ArrayDeque<Instant>? {
        val list = failures[address] ?: return null
        val since = clock.now() - window
        while (list.isNotEmpty() && list.first() <= since) list.removeFirst()
        if (list.isEmpty()) failures.remove(address)
        return list.takeIf { it.isNotEmpty() }
    }

    private companion object {
        const val MAX_ADDRESSES = 10_000
    }

}
