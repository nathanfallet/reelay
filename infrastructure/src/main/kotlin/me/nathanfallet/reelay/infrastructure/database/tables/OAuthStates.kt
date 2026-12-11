package me.nathanfallet.reelay.infrastructure.database.tables

import me.nathanfallet.reelay.domain.models.platforms.Platform
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.timestamp

/** Pending OAuth flows, single use. */
object OAuthStates : Table() {

    val state = varchar("oauth_state", 64)
    val platform = enumerationByName("platform", 20, Platform::class)
    val redirectUri = text("redirect_uri")
    val codeVerifier = varchar("code_verifier", 255).nullable()
    val createdAt = timestamp("created_at")

    override val primaryKey = PrimaryKey(state)

}
