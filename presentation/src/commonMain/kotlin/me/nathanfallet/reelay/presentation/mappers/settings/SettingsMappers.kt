package me.nathanfallet.reelay.presentation.mappers.settings

import me.nathanfallet.reelay.api.responses.settings.SettingResponse
import me.nathanfallet.reelay.domain.models.settings.SettingState

/** Maps a [SettingState] to its wire form; a secret's value never leaves (it is null already). */
fun SettingState.toSettingResponse() = SettingResponse(
    key = setting.key,
    group = setting.group.name,
    label = setting.label,
    description = setting.description,
    type = setting.type.name,
    secret = setting.secret,
    isSet = isSet,
    value = if (setting.secret) null else value,
    defaultValue = setting.defaultValue,
)
