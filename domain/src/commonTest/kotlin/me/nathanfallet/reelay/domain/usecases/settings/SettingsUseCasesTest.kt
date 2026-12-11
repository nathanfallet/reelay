package me.nathanfallet.reelay.domain.usecases.settings

import kotlinx.coroutines.test.runTest
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.repositories.SettingsRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** An in-memory [SettingsRepository]. */
class FakeSettingsRepository(initial: Map<Setting, String> = emptyMap()) : SettingsRepository {
    val values = initial.toMutableMap()
    override suspend fun get(setting: Setting): String? = values[setting]
    override suspend fun storedKeys(): Set<Setting> = values.keys.toSet()
    override suspend fun set(setting: Setting, value: String?) {
        if (value == null) values.remove(setting) else values[setting] = value
    }
}

class SettingsUseCasesTest {

    @Test
    fun `an empty secret field keeps the stored secret`() = runTest {
        val repository = FakeSettingsRepository(mapOf(Setting.INSTAGRAM_APP_SECRET to "old"))

        UpdateSettingsUseCaseImpl(repository)(mapOf(Setting.INSTAGRAM_APP_SECRET to ""))

        assertEquals("old", repository.values[Setting.INSTAGRAM_APP_SECRET])
    }

    @Test
    fun `a secret is removed only when cleared explicitly`() = runTest {
        val repository = FakeSettingsRepository(mapOf(Setting.INSTAGRAM_APP_SECRET to "old"))

        UpdateSettingsUseCaseImpl(repository)(emptyMap(), cleared = setOf(Setting.INSTAGRAM_APP_SECRET))

        assertNull(repository.values[Setting.INSTAGRAM_APP_SECRET])
    }

    @Test
    fun `an empty plain field goes back to the default`() = runTest {
        val repository = FakeSettingsRepository(mapOf(Setting.CADENCE_MIN_GAP_MINUTES to "30"))

        UpdateSettingsUseCaseImpl(repository)(mapOf(Setting.CADENCE_MIN_GAP_MINUTES to " "))

        assertNull(repository.values[Setting.CADENCE_MIN_GAP_MINUTES])
    }

    @Test
    fun `values are validated before anything is stored`() = runTest {
        val repository = FakeSettingsRepository()

        assertFailsWith<InvalidSettingException> {
            UpdateSettingsUseCaseImpl(repository)(
                mapOf(Setting.INSTAGRAM_APP_ID to "123", Setting.CADENCE_MAX_POSTS_PER_DAY to "four")
            )
        }
        assertTrue(repository.values.isEmpty())
    }

    @Test
    fun `a public URL loses its trailing slash and must be http(s)`() = runTest {
        val repository = FakeSettingsRepository()
        val update = UpdateSettingsUseCaseImpl(repository)

        update(mapOf(Setting.PUBLIC_BASE_URL to "https://reelay.example.com/"))
        assertEquals("https://reelay.example.com", repository.values[Setting.PUBLIC_BASE_URL])

        assertFailsWith<InvalidSettingException> { update(mapOf(Setting.PUBLIC_BASE_URL to "reelay.example.com")) }
    }

    @Test
    fun `listing never returns a secret value, and shows defaults for unset settings`() = runTest {
        val repository = FakeSettingsRepository(mapOf(Setting.INSTAGRAM_APP_SECRET to "s"))

        val states = ListSettingsUseCaseImpl(repository)().associateBy { it.setting }

        assertTrue(states.getValue(Setting.INSTAGRAM_APP_SECRET).isSet)
        assertNull(states.getValue(Setting.INSTAGRAM_APP_SECRET).value)
        assertEquals("90", states.getValue(Setting.CADENCE_MIN_GAP_MINUTES).value)
    }

}
