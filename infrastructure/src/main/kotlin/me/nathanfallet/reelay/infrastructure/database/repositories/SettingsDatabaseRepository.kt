package me.nathanfallet.reelay.infrastructure.database.repositories

import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.repositories.SettingsRepository
import me.nathanfallet.reelay.infrastructure.database.TransactionManager
import me.nathanfallet.reelay.infrastructure.database.tables.Settings
import me.nathanfallet.reelay.infrastructure.secrets.SecretCipher
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.upsert
import kotlin.time.Clock

/** [SettingsRepository] over the `Settings` table, sealing every secret setting with the [SecretCipher]. */
class SettingsDatabaseRepository(
    private val transactionManager: TransactionManager,
    private val cipher: SecretCipher,
) : SettingsRepository {

    override suspend fun get(setting: Setting): String? {
        val row = transactionManager.suspendTransaction {
            Settings.selectAll().where { Settings.key eq setting.key }.firstOrNull()
                ?.let { it[Settings.value] to it[Settings.sealed] }
        } ?: return null
        val (value, sealed) = row
        return if (sealed) cipher.open(value, context(setting)) else value
    }

    override suspend fun storedKeys(): Set<Setting> =
        transactionManager.suspendTransaction {
            Settings.selectAll().mapNotNull { Setting.fromKey(it[Settings.key]) }.toSet()
        }

    override suspend fun set(setting: Setting, value: String?) {
        val stored = value?.let { if (setting.secret) cipher.seal(it, context(setting)) else it }
        transactionManager.suspendTransaction {
            if (stored == null) {
                Settings.deleteWhere { Settings.key eq setting.key }
            } else {
                Settings.upsert {
                    it[key] = setting.key
                    it[Settings.value] = stored
                    it[sealed] = setting.secret
                    it[updatedAt] = Clock.System.now()
                }
            }
        }
    }

    private fun context(setting: Setting) = "setting:${setting.key}"

}
