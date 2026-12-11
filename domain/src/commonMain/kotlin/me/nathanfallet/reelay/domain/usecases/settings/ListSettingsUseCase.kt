package me.nathanfallet.reelay.domain.usecases.settings

import me.nathanfallet.reelay.domain.models.settings.SettingState

/** Every runtime setting with its current state. Secret values are never returned, only whether one is set. */
interface ListSettingsUseCase {

    suspend operator fun invoke(): List<SettingState>

}
