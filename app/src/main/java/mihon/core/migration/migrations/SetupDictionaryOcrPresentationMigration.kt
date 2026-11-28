package mihon.core.migration.migrations

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import eu.kanade.domain.dictionary.OcrResultPresentation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.core.migration.Migration
import mihon.core.migration.MigrationContext
import tachiyomi.core.common.preference.getEnum
import tachiyomi.core.common.preference.PreferenceStore

@Inject
@ContributesIntoSet(AppScope::class)
class SetupDictionaryOcrPresentationMigration(
    private val preferenceStore: PreferenceStore,
) : Migration {
    override val version: Float = 20f

    override suspend fun invoke(migrationContext: MigrationContext): Boolean = withContext(Dispatchers.IO) {
        val presentationPreference = preferenceStore.getEnum(
            key = "pref_dictionary_ocr_result_presentation",
            defaultValue = OcrResultPresentation.POPUP,
        )
        if (!presentationPreference.isSet()) {
            presentationPreference.set(OcrResultPresentation.SHEET)
        }

        val dimBackgroundPreference = preferenceStore.getBoolean(
            key = "pref_dictionary_ocr_result_dim_background",
            defaultValue = true,
        )
        if (!dimBackgroundPreference.isSet()) {
            dimBackgroundPreference.set(true)
        }

        return@withContext true
    }
}
