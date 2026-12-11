package me.nathanfallet.reelay.domain.models.publications

import kotlinx.serialization.Serializable
import me.nathanfallet.reelay.domain.models.accounts.CadenceRule
import kotlin.time.Instant

/**
 * Whether one more publication at [at] fits an account's cadence [rule]. When it does not, [reasons]
 * say why in plain words and [nextAllowedAt] is the earliest time that would fit.
 */
@Serializable
data class CadenceVerdict(
    val accountId: Long,
    val username: String,
    val at: Instant,
    val rule: CadenceRule,
    val allowed: Boolean,
    val reasons: List<String>,
    val nextAllowedAt: Instant?,
)

/** A schedule refused by the cadence guard: the message explains each refusal. */
class CadenceViolationException(val verdicts: List<CadenceVerdict>) : IllegalArgumentException(
    verdicts.joinToString(" ") { verdict ->
        "@${verdict.username}: " + verdict.reasons.joinToString(" ") +
            (verdict.nextAllowedAt?.let { " The next slot that fits is $it." } ?: "")
    }
)
