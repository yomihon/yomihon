package mihon.core.migration

import eu.kanade.domain.source.service.SourcePreferences
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import mihon.core.migration.migrations.ChapterNameSuffixMigration
import mihon.core.migration.migrations.ContentWarningMigration
import mihon.core.migration.migrations.SetupDictionaryOcrPresentationMigration
import mihon.domain.extension.model.ContentWarning
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.domain.library.service.LibraryPreferences

class YomihonUpgradeTest {

    @ParameterizedTest
    @ValueSource(ints = [0, 24, 25, 27, 28, 29])
    fun `enables chapter hashes for upgrades from versions 25 through 28`(old: Int) = runTest {
        val store = mockk<PreferenceStore>()
        val legacy = mockk<Preference<Boolean>>(relaxed = true)
        every { store.getBoolean("show_nsfw_source", true) } returns legacy
        every { legacy.isSet() } returns true
        every { legacy.get() } returns false
        val sources = mockk<SourcePreferences>(relaxed = true)
        val library = mockk<LibraryPreferences>(relaxed = true)
        val dictionary = spyk(SetupDictionaryOcrPresentationMigration(store))
        val jobs = MigrationJobFactory(MigrationContext(false, old), this)
        val strategy = MigrationStrategyFactory(jobs) {}.create(old, 29)
        strategy(
            listOf(
                ContentWarningMigration(store, sources),
                ChapterNameSuffixMigration(library),
                dictionary,
            ),
        ).await()

        verify(exactly = if (old in 25..28) 1 else 0) { library.enableChapterNameHash.set(true) }
        val upgrades = if (old in 1..28) 1 else 0
        verify(exactly = upgrades) { sources.enabledContentWarnings.set(setOf(ContentWarning.SAFE)) }
        verify(exactly = upgrades) { legacy.delete() }
        coVerify(exactly = 0) { dictionary(any()) }
    }
}
