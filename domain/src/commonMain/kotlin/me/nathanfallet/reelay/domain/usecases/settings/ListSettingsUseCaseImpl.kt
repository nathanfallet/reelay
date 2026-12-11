package me.nathanfallet.reelay.domain.usecases.settings

import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.models.settings.SettingState
import me.nathanfallet.reelay.domain.repositories.SettingsRepository

class ListSettingsUseCaseImpl(
    private val settingsRepository: SettingsRepository,
) : ListSettingsUseCase {

    override suspend fun invoke(): List<SettingState> {
        val stored = settingsRepository.storedKeys()
        return Setting.entries.map { setting ->
            val isSet = setting in stored
            val value = when {
                setting.secret -> null
                isSet -> settingsRepository.get(setting)
                else -> setting.defaultValue
            }
            SettingState(setting, value, isSet)
        }
    }

}
