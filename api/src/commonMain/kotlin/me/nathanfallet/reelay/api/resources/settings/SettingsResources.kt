package me.nathanfallet.reelay.api.resources.settings

import io.ktor.resources.*
import kotlinx.serialization.Serializable

/** The runtime settings: platform app credentials, public URL, guard-rail defaults. */
@Serializable
@Resource("/api/settings")
class SettingsApi
