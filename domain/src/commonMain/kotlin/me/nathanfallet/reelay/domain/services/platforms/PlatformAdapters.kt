package me.nathanfallet.reelay.domain.services.platforms

import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.publications.PublicationMethod

/** Every registered [PlatformAdapter], by platform. The single place capabilities are enforced. */
class PlatformAdapters(adapters: List<PlatformAdapter>) {

    private val byPlatform = adapters.associateBy { it.platform }

    val all: List<PlatformAdapter> get() = byPlatform.values.sortedBy { it.platform.ordinal }

    fun get(platform: Platform): PlatformAdapter =
        byPlatform[platform] ?: throw PlatformException.NotConfigured("No adapter is registered for ${platform.label}.")

    fun supports(platform: Platform, capability: Capability): Boolean =
        byPlatform[platform]?.capabilities?.contains(capability) == true

    /**
     * The capability publishing [media] needs on [platform]: a carousel for several media, else a video,
     * as an inbox draft on the platforms that only take drafts.
     */
    fun publishCapability(platform: Platform, media: List<MediaAsset>): Capability = when {
        media.size > 1 -> Capability.PUBLISH_CAROUSEL
        get(platform).publicationMethod == PublicationMethod.INBOX_DRAFT -> Capability.INBOX_DRAFT
        else -> Capability.PUBLISH_VIDEO
    }

    /** The adapter, after checking it declares [capability]; [PlatformException.Unsupported] otherwise. */
    fun require(platform: Platform, capability: Capability): PlatformAdapter {
        val adapter = get(platform)
        if (capability !in adapter.capabilities) throw PlatformException.Unsupported(platform, capability)
        return adapter
    }

}
