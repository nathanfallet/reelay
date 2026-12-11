package me.nathanfallet.reelay.domain.usecases.alerts

import me.nathanfallet.reelay.domain.models.alerts.AlertKind
import me.nathanfallet.reelay.domain.models.alerts.AlertPayload
import me.nathanfallet.reelay.domain.models.metrics.MetricSnapshot
import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.repositories.AccountsRepository
import me.nathanfallet.reelay.domain.repositories.AlertsRepository
import me.nathanfallet.reelay.domain.repositories.MetricSnapshotsRepository
import me.nathanfallet.reelay.domain.repositories.PublicationsRepository
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import kotlin.time.Clock
import kotlin.time.Instant

class DetectThrottlingUseCaseImpl(
    private val publicationsRepository: PublicationsRepository,
    private val metricSnapshotsRepository: MetricSnapshotsRepository,
    private val accountsRepository: AccountsRepository,
    private val alertsRepository: AlertsRepository,
    private val runtimeSettings: RuntimeSettings,
    private val clock: Clock = Clock.System,
) : DetectThrottlingUseCase {

    override suspend fun invoke(publicationId: Long) {
        val publication = publicationsRepository.get(publicationId) ?: return
        val username = accountsRepository.get(publication.accountId)?.username ?: return
        lowViewsEarly(publication, username)
        belowMedianStreak(publication.accountId, username)
    }

    private suspend fun lowViewsEarly(publication: Publication, username: String) {
        val threshold = runtimeSettings.int(Setting.THROTTLE_MIN_VIEWS_AT_H2)
        // The first reading at H+2 or later decides; later ones would only repeat it.
        val reading = metricSnapshotsRepository.listByPublication(publication.id)
            .firstOrNull { (it.ageMinutes ?: 0) >= H2_MINUTES && it.values.views != null } ?: return
        val views = reading.values.views!!
        if (views >= threshold) return
        if (alertsRepository.exists(publication.accountId, publication.id, AlertKind.LOW_VIEWS_EARLY, Instant.DISTANT_PAST)) return
        alertsRepository.create(
            AlertPayload(
                publication.accountId, publication.id, AlertKind.LOW_VIEWS_EARLY,
                "@$username: post #${publication.postId} has $views views ${age(reading)} after going live " +
                    "(alert under $threshold at H+2). The platform may be limiting its reach.",
            ),
            clock.now(),
        )
    }

    private suspend fun belowMedianStreak(accountId: Long, username: String) {
        val streakLength = runtimeSettings.int(Setting.THROTTLE_STREAK_LENGTH)
        val divisor = runtimeSettings.int(Setting.THROTTLE_MEDIAN_DIVISOR)
        if (streakLength <= 0 || divisor <= 0) return
        val published = publicationsRepository.listPublishedByAccount(accountId, streakLength + BASELINE_SIZE)
        if (published.size < streakLength + MIN_BASELINE) return
        val streak = published.take(streakLength)
        val baseline = published.drop(streakLength)

        val history = (streak + baseline).associate { it.id to metricSnapshotsRepository.listByPublication(it.id) }
        // Compare everything at the age the youngest of the streak has reached.
        val age = history.getValue(streak.first().id).lastOrNull()?.ageMinutes ?: return
        fun viewsAt(publication: Publication): Long? =
            history.getValue(publication.id).lastOrNull { (it.ageMinutes ?: Long.MAX_VALUE) <= age && it.values.views != null }?.values?.views

        val streakViews = streak.map { viewsAt(it) ?: return }
        val baselineViews = baseline.mapNotNull { viewsAt(it) }.sorted()
        if (baselineViews.size < MIN_BASELINE) return
        val median = median(baselineViews)
        if (median <= 0.0) return
        if (streakViews.any { it >= median / divisor }) return

        // One alert per streak: none raised since the youngest of it went live.
        val since = streak.first().publishedAt ?: return
        if (alertsRepository.exists(accountId, null, AlertKind.BELOW_MEDIAN_STREAK, since)) return
        alertsRepository.create(
            AlertPayload(
                accountId, null, AlertKind.BELOW_MEDIAN_STREAK,
                "@$username: the last $streakLength publications have ${streakViews.reversed().joinToString(", ")} views " +
                    "at ${ageLabel(age)}, under 1/$divisor of the account's median (${median.toLong()}). " +
                    "The account may be throttled.",
            ),
            clock.now(),
        )
    }

    private fun median(sorted: List<Long>): Double =
        if (sorted.size % 2 == 1) sorted[sorted.size / 2].toDouble()
        else (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0

    private fun age(snapshot: MetricSnapshot) = ageLabel(snapshot.ageMinutes ?: 0)

    private fun ageLabel(minutes: Long): String = when {
        minutes < 120 -> "$minutes min"
        minutes < 48 * 60 -> "${minutes / 60} h"
        else -> "${minutes / (24 * 60)} days"
    }

    companion object {
        private const val H2_MINUTES = 120L
        private const val BASELINE_SIZE = 20
        private const val MIN_BASELINE = 3
    }

}
