package eu.kanade.tachiyomi.data.backup.restore.restorers

import app.cash.sqldelight.async.coroutines.awaitAsList
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.backup.models.BackupSavedSearch
import eu.kanade.tachiyomi.data.backup.models.backupSavedSearchMapper
import tachiyomi.data.Database

@Inject
class SavedSearchRestorer(
    private val database: Database,
) {
    suspend fun restoreSavedSearches(backupSavedSearches: List<BackupSavedSearch>) {
        if (backupSavedSearches.isEmpty()) return

        database.transaction {
            val currentSavedSearches = database.saved_searchQueries.selectAll(backupSavedSearchMapper).awaitAsList()
                .mapTo(HashSet()) { it.normalized() }
            for (backupSavedSearch in backupSavedSearches) {
                val search = backupSavedSearch.normalized()
                if (!currentSavedSearches.add(search)) continue
                database.saved_searchQueries.insert(
                    source = search.source,
                    name = search.name,
                    query = search.query.ifEmpty { null },
                    filtersJson = search.filterList.ifEmpty { null },
                )
            }
        }
    }

    private fun BackupSavedSearch.normalized(): BackupSavedSearch = copy(
        query = query.takeUnless(String::isBlank).orEmpty(),
        filterList = filterList.takeUnless { it.isBlank() || it == "[]" }.orEmpty(),
    )
}
