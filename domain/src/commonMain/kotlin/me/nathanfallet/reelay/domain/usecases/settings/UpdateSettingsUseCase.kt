package me.nathanfallet.reelay.domain.usecases.settings

import me.nathanfallet.reelay.domain.models.settings.Setting

/**
 * Applies a batch of setting changes, all or nothing: every value is validated before any is stored.
 *
 * In [changes], a blank value for a **secret** means "keep the stored one" (forms never echo secrets
 * back, so an untouched field arrives empty); [cleared] removes settings explicitly. A blank value for
 * a plain setting removes it (back to its default).
 *
 * @throws InvalidSettingException naming the first invalid value.
 */
interface UpdateSettingsUseCase {

    suspend operator fun invoke(changes: Map<Setting, String?>, cleared: Set<Setting> = emptySet())

}

/** A setting value that does not fit its type. */
class InvalidSettingException(val setting: Setting, reason: String) :
    IllegalArgumentException("${setting.label}: $reason")
