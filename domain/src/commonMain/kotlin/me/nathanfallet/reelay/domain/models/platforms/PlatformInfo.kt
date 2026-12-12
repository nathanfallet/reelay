package me.nathanfallet.reelay.domain.models.platforms

import kotlinx.serialization.Serializable
import me.nathanfallet.reelay.domain.models.publications.PublicationMethod

/** A platform as reelay supports it: whether its credentials are set, and what it can do. */
@Serializable
data class PlatformInfo(
    val platform: Platform,
    val configured: Boolean,
    val publicationMethod: PublicationMethod,
    val capabilities: Set<Capability>,
)
