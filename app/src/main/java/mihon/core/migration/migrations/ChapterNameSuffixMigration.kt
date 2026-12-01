package mihon.core.migration.migrations

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import mihon.core.migration.Migration
import mihon.core.migration.MigrationContext
import tachiyomi.domain.library.service.LibraryPreferences

@Inject
@ContributesIntoSet(AppScope::class)
class ChapterNameSuffixMigration(
    private val preference: LibraryPreferences,
) : Migration {
    override val version: Float = 29f

    override suspend fun invoke(migrationContext: MigrationContext): Boolean {
        // Yomihon v0.4.0 through v0.4.3 always appended the chapter URL hash.
        if (migrationContext.previousVersion in 25..28 && !preference.enableChapterNameHash.isSet()) {
            preference.enableChapterNameHash.set(true)
        }
        return true
    }
}
