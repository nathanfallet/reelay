package me.nathanfallet.reelay.presentation.routes.web

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import kotlin.math.roundToLong
import kotlin.time.Instant

/** Dashboard formatting: times in the configured time zone, numbers readable, missing metrics as "—". */
class WebFormat(val zone: TimeZone) {

    fun time(instant: Instant?): String {
        if (instant == null) return "—"
        val local = instant.toLocalDateTime(zone)
        return "${local.date} ${local.hour.pad()}:${local.minute.pad()}"
    }

    /** The value of a `datetime-local` input. */
    fun inputTime(instant: Instant?): String {
        if (instant == null) return ""
        val local = instant.toLocalDateTime(zone)
        return "${local.date}T${local.hour.pad()}:${local.minute.pad()}"
    }

    /** A `datetime-local` value read in the dashboard's time zone; null when blank. */
    fun parseInputTime(value: String?): Instant? {
        if (value.isNullOrBlank()) return null
        val local = try {
            LocalDateTime.parse(if (value.length == 16) "$value:00" else value)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("\"$value\" is not a date and time.")
        }
        return local.toInstant(zone)
    }

    fun number(value: Long?): String = when {
        value == null -> "—"
        value >= 1_000_000 -> "${(value / 100_000) / 10.0}M"
        value >= 10_000 -> "${(value / 100) / 10.0}k"
        else -> value.toString()
    }

    fun seconds(value: Double?): String = value?.let { "${(it * 10).roundToLong() / 10.0} s" } ?: "—"

    fun percent(value: Double?): String = value?.let { "${(it * 1000).roundToLong() / 10.0} %" } ?: "—"

    fun bytes(value: Long): String = when {
        value >= 1_000_000 -> "${(value / 100_000) / 10.0} MB"
        value >= 1_000 -> "${value / 1_000} kB"
        else -> "$value B"
    }

    private fun Int.pad() = toString().padStart(2, '0')

}

/** The dashboard's formatting, from the time-zone setting (the server's zone when empty or invalid). */
suspend fun RuntimeSettings.webFormat(): WebFormat {
    val zone = string(Setting.TIME_ZONE)?.let { runCatching { TimeZone.of(it.trim()) }.getOrNull() }
    return WebFormat(zone ?: TimeZone.currentSystemDefault())
}

/** A short one-line label for a caption. */
fun excerpt(text: String, max: Int = 80): String {
    val line = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return "(no caption)"
    return if (line.length <= max) line else line.take(max - 1).trimEnd() + "…"
}

/** CSS pill class of a state name. */
fun stateClass(state: String): String = when (state) {
    "PUBLISHED", "CONNECTED", "SENT", "REPLIED" -> "pill-ok"
    "FAILED", "NEEDS_REAUTH", "CANCELLED", "DISABLED" -> "pill-bad"
    "SCHEDULED", "QUEUED", "PUBLISHING", "AWAITING_CREATOR", "PARTIALLY_PUBLISHED", "PENDING", "UNANSWERED" -> "pill-warn"
    else -> ""
}

/** An enum name as words: AWAITING_CREATOR → "awaiting creator". */
fun words(name: String): String = name.lowercase().replace('_', ' ')
