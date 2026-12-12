package me.nathanfallet.reelay.domain.models.metrics

import kotlinx.serialization.Serializable
import me.nathanfallet.reelay.domain.models.accounts.Account
import me.nathanfallet.reelay.domain.models.posts.Post
import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.models.publications.PublicationMethod

/**
 * A publication with its post, its account, and its latest reading ([latest]). For comparisons,
 * [atAge] is the reading at (or just before) the compared age, so posts of different ages are
 * compared fairly.
 */
data class PublicationStats(
    val publication: Publication,
    val post: Post?,
    val account: Account?,
    val latest: MetricSnapshot?,
    val atAge: MetricSnapshot? = null,
)

/** How one publication method performs on the compared publications, at the compared age. */
@Serializable
data class MethodSummary(
    val method: PublicationMethod,
    val publications: Int,
    val medianViews: Double?,
    val medianReach: Double?,
)

/** Publications compared at the same age, with a summary per publication method. */
data class StatsComparison(
    val ageHours: Int,
    val rows: List<PublicationStats>,
    val byMethod: List<MethodSummary>,
)
