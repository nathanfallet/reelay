package me.nathanfallet.reelay.infrastructure.platforms

import kotlinx.serialization.json.*
import kotlin.time.Instant

/** Small readers for the loosely typed JSON the platforms answer with. */
internal fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

internal fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.let { it.longOrNull ?: it.doubleOrNull?.toLong() ?: it.contentOrNull?.toLongOrNull() }

internal fun JsonObject.double(key: String): Double? = (this[key] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() }

internal fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

internal fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

/** Parses ISO-8601 timestamps, including the `+0000` offsets Meta uses. */
internal fun parseTimestamp(value: String?): Instant? {
    if (value == null) return null
    val normalized = value.replace(Regex("([+-]\\d{2})(\\d{2})$"), "$1:$2")
    return runCatching { Instant.parse(normalized) }.getOrNull()
}
