package me.nathanfallet.reelay.api.resources.publications

import io.ktor.resources.*
import kotlinx.serialization.Serializable

/**
 * Publications (a post on one account) with their latest metrics. [states] is a comma-separated list
 * of states (PUBLISHED by default).
 */
@Serializable
@Resource("/api/publications")
class PublicationsApi(
    val states: String? = null,
    val accountId: Long? = null,
    val platform: String? = null,
    val limit: Int = 50,
) {

    @Serializable
    @Resource("{id}")
    class Id(val parent: PublicationsApi = PublicationsApi(), val id: Long) {

        /** GET the metric history; POST to take a reading now. */
        @Serializable
        @Resource("metrics")
        class Metrics(val parent: Id)

        /** GET the retention curves read so far; POST to read the curve from the platform now. */
        @Serializable
        @Resource("retention")
        class Retention(val parent: Id)

        /** The views by age against the account's median curve. */
        @Serializable
        @Resource("curve")
        class Curve(val parent: Id)

        /** Publishes a failed publication again. */
        @Serializable
        @Resource("retry")
        class Retry(val parent: Id)
    }
}

/** The best live publications of the last [days] days. */
@Serializable
@Resource("/api/stats/top")
class TopStatsApi(val accountId: Long? = null, val platform: String? = null, val days: Int = 30, val limit: Int = 10)

/** Publications compared at the same age; [publicationIds] is comma-separated. */
@Serializable
@Resource("/api/stats/compare")
class CompareStatsApi(
    val publicationIds: String? = null,
    val accountId: Long? = null,
    val platform: String? = null,
    val ageHours: Int = 24,
    val limit: Int = 30,
)

/** Every connected account at a glance, with its last [days] UTC days. */
@Serializable
@Resource("/api/stats/accounts")
class AccountsStatsApi(val days: Int = 14)

/**
 * Live posts with their views at equal ages against their account's median; [since] and [until] are
 * ISO-8601 instants (publication time).
 */
@Serializable
@Resource("/api/stats/posts")
class PostsStatsApi(
    val accountId: Long? = null,
    val since: String? = null,
    val until: String? = null,
    val trialOnly: Boolean = false,
    val limit: Int = 200,
)
