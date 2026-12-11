package me.nathanfallet.reelay.infrastructure.database.tables

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.timestamp

/** The runtime settings, one row per key. A secret's value is a sealed envelope, never plain text. */
object Settings : Table() {

    val key = varchar("setting_key", 100)
    val value = text("setting_value")
    val sealed = bool("is_sealed")
    val updatedAt = timestamp("updated_at")

    override val primaryKey = PrimaryKey(key)

}
