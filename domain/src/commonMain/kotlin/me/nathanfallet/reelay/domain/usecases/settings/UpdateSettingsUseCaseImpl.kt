package me.nathanfallet.reelay.domain.usecases.settings

import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.models.settings.SettingType
import me.nathanfallet.reelay.domain.repositories.SettingsRepository

class UpdateSettingsUseCaseImpl(
    private val settingsRepository: SettingsRepository,
) : UpdateSettingsUseCase {

    override suspend fun invoke(changes: Map<Setting, String?>, cleared: Set<Setting>) {
        val writes = mutableMapOf<Setting, String?>()
        for ((setting, raw) in changes) {
            val value = raw?.trim()
            if (value.isNullOrEmpty()) {
                // An empty secret field means "unchanged"; an empty plain field means "back to default".
                if (!setting.secret) writes[setting] = null
                continue
            }
            writes[setting] = validate(setting, value)
        }
        cleared.forEach { writes[it] = null }
        writes.forEach { (setting, value) -> settingsRepository.set(setting, value) }
    }

    private fun validate(setting: Setting, value: String): String = when (setting.type) {
        SettingType.TEXT -> value
        SettingType.INTEGER -> {
            val number = value.toIntOrNull()
                ?: throw InvalidSettingException(setting, "\"$value\" is not a whole number")
            if (number < 0) throw InvalidSettingException(setting, "must not be negative")
            number.toString()
        }

        SettingType.URL -> {
            val trimmed = value.trimEnd('/')
            if (!trimmed.startsWith("https://") && !trimmed.startsWith("http://")) {
                throw InvalidSettingException(setting, "must start with https:// (or http:// for local tests)")
            }
            trimmed
        }
    }

}
