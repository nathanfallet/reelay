package me.nathanfallet.reelay.domain.services.platforms

import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.platforms.PlatformException

/** Every registered [PlatformAdapter], by platform. The single place capabilities are enforced. */
class PlatformAdapters(adapters: List<PlatformAdapter>) {

    private val byPlatform = adapters.associateBy { it.platform }

    val all: List<PlatformAdapter> get() = byPlatform.values.sortedBy { it.platform.ordinal }

    fun get(platform: Platform): PlatformAdapter =
        byPlatform[platform] ?: throw PlatformException.NotConfigured("No adapter is registered for ${platform.label}.")

    fun supports(platform: Platform, capability: Capability): Boolean =
        byPlatform[platform]?.capabilities?.contains(capability) == true

    /** The adapter, after checking it declares [capability]; [PlatformException.Unsupported] otherwise. */
    fun require(platform: Platform, capability: Capability): PlatformAdapter {
        val adapter = get(platform)
        if (capability !in adapter.capabilities) throw PlatformException.Unsupported(platform, capability)
        return adapter
    }

}
