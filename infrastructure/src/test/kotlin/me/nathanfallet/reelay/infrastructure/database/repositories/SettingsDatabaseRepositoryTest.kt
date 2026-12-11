package me.nathanfallet.reelay.infrastructure.database.repositories

import kotlinx.coroutines.test.runTest
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.infrastructure.database.migratedH2
import me.nathanfallet.reelay.infrastructure.database.tables.Settings
import me.nathanfallet.reelay.infrastructure.secrets.SecretCipher
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsDatabaseRepositoryTest {

    private val transactionManager = migratedH2()
    private val repository = SettingsDatabaseRepository(transactionManager, SecretCipher(ByteArray(32) { 3 }))

    @Test
    fun `a secret is sealed at rest and read back in clear`() = runTest {
        repository.set(Setting.INSTAGRAM_APP_SECRET, "s3cr3t")

        val raw = transactionManager.transaction {
            Settings.selectAll().where { Settings.key eq Setting.INSTAGRAM_APP_SECRET.key }.single()
        }
        assertTrue(raw[Settings.sealed])
        assertFalse(raw[Settings.value].contains("s3cr3t"))
        assertEquals("s3cr3t", repository.get(Setting.INSTAGRAM_APP_SECRET))
    }

    @Test
    fun `a plain setting is stored as is, replaced, then removed`() = runTest {
        repository.set(Setting.INSTAGRAM_APP_ID, "123")
        repository.set(Setting.INSTAGRAM_APP_ID, "456")

        assertEquals("456", repository.get(Setting.INSTAGRAM_APP_ID))
        assertEquals(setOf(Setting.INSTAGRAM_APP_ID), repository.storedKeys())

        repository.set(Setting.INSTAGRAM_APP_ID, null)
        assertNull(repository.get(Setting.INSTAGRAM_APP_ID))
    }

}
