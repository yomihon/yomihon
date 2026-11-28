package eu.kanade.tachiyomi.ui.setting.dictionary

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.tachiyomi.data.dictionary.DictionaryImportJob
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.domain.dictionary.interactor.DictionaryInteractor
import mihon.domain.dictionary.model.Dictionary
import mihon.domain.dictionary.model.DictionaryMigrationState
import mihon.domain.dictionary.model.DictionaryMigrationStatus
import mihon.domain.dictionary.repository.DictionaryMigrationStatusRepository
import mihon.domain.dictionary.repository.DictionaryRepository
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
internal class DictionarySettingsScreenModel(
    private val dictionaryInteractor: DictionaryInteractor,
    private val dictionaryRepository: DictionaryRepository,
    private val dictionaryMigrationStatusRepository: DictionaryMigrationStatusRepository,
    private val context: Context,
) : ViewModel() {
    private val mutableState = MutableStateFlow(State())
    val state = mutableState.asStateFlow()

    private var shouldShowImportCompletionToast = false
    private var hasObservedPendingImportRunning = false

    init {
        observeDictionaries()
        observeMigrationStatuses()

        viewModelScope.launch {
            DictionaryImportJob.isRunningFlow(context)
                .collectLatest { isRunning ->
                    if (shouldShowImportCompletionToast) {
                        if (isRunning) {
                            hasObservedPendingImportRunning = true
                        } else if (hasObservedPendingImportRunning) {
                            context.toast(MR.strings.dictionary_import_success.getString(context))
                            shouldShowImportCompletionToast = false
                            hasObservedPendingImportRunning = false
                        }
                    }

                    mutableState.update {
                        it.copy(
                            isImporting = isRunning,
                        )
                    }
                }
        }
    }

    private fun observeDictionaries() {
        viewModelScope.launch {
            dictionaryRepository.subscribeToDictionaries().collectLatest { dictionaries ->
                mutableState.update {
                    it.copy(
                        dictionaries = dictionaries,
                        isLoading = false,
                    )
                }
            }
        }
    }

    private fun observeMigrationStatuses() {
        viewModelScope.launch {
            dictionaryMigrationStatusRepository.subscribeToMigrationStatuses().collectLatest { statuses ->
                val activeStatuses = statuses.filter { it.state != DictionaryMigrationState.COMPLETE }
                val currentStatus = activeStatuses.firstOrNull()
                mutableState.update {
                    it.copy(
                        migrationStatuses = activeStatuses,
                        isMigrating = activeStatuses.isNotEmpty(),
                        currentMigrationStatus = currentStatus,
                    )
                }
            }
        }
    }

    fun importDictionaryFromUri(uri: Uri) {
        shouldShowImportCompletionToast = true
        hasObservedPendingImportRunning = state.value.isImporting
        DictionaryImportJob.start(context, uri)
    }

    fun importDictionaryFromUrl(url: String) {
        shouldShowImportCompletionToast = true
        hasObservedPendingImportRunning = state.value.isImporting
        DictionaryImportJob.start(context, url)
    }

    fun updateDictionary(context: Context, dictionary: Dictionary) {
        viewModelScope.launch {
            try {
                dictionaryInteractor.updateDictionary(dictionary)
                context.toast(MR.strings.dictionary_update_success.getString(context))
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to update dictionary" }
                context.toast(MR.strings.dictionary_update_fail.getString(context))
            }
        }
    }

    fun moveDictionaryUp(dictionary: Dictionary) {
        viewModelScope.launch {
            try {
                val dictionaries = state.value.dictionaries
                val currentIndex = dictionaries.indexOfFirst { it.id == dictionary.id }

                // Can't move up if already at the top (index 0 = highest priority)
                if (currentIndex <= 0) return@launch

                val aboveDictionary = dictionaries[currentIndex - 1]
                dictionaryInteractor.swapDictionaryPriorities(dictionary, aboveDictionary)
                mutableState.update { it.copy(highlightedDictionaryId = dictionary.id) }
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to move dictionary up" }
            }
        }
    }

    fun moveDictionaryDown(dictionary: Dictionary) {
        viewModelScope.launch {
            try {
                val dictionaries = state.value.dictionaries
                val currentIndex = dictionaries.indexOfFirst { it.id == dictionary.id }

                // Can't move down if already at the bottom
                if (currentIndex < 0 || currentIndex >= dictionaries.size - 1) return@launch

                val belowDictionary = dictionaries[currentIndex + 1]
                dictionaryInteractor.swapDictionaryPriorities(dictionary, belowDictionary)
                mutableState.update { it.copy(highlightedDictionaryId = dictionary.id) }
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to move dictionary down" }
            }
        }
    }

    fun deleteDictionary(context: Context, dictionaryId: Long) {
        viewModelScope.launch {
            mutableState.update { it.copy(isDeleting = true, error = null) }
            try {
                dictionaryInteractor.deleteDictionary(dictionaryId)
                context.toast(MR.strings.dictionary_delete_success.getString(context))
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to delete dictionary" }
                context.toast(MR.strings.dictionary_delete_fail.getString(context))
            } finally {
                mutableState.update { it.copy(isDeleting = false) }
            }
        }
    }

    fun clearError() {
        mutableState.update { it.copy(error = null) }
    }

    fun clearHighlight() {
        mutableState.update { it.copy(highlightedDictionaryId = null) }
    }

    @Immutable
    data class State(
        val dictionaries: List<Dictionary> = emptyList(),
        val isLoading: Boolean = true,
        val isImporting: Boolean = false,
        val isMigrating: Boolean = false,
        val migrationStatuses: List<DictionaryMigrationStatus> = emptyList(),
        val currentMigrationStatus: DictionaryMigrationStatus? = null,
        val isDeleting: Boolean = false,
        val error: String? = null,
        val highlightedDictionaryId: Long? = null,
    )
}
