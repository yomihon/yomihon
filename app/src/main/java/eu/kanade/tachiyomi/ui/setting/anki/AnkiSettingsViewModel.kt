package eu.kanade.tachiyomi.ui.setting.anki

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.domain.ankidroid.repository.AnkiDroidRepository
import mihon.domain.dictionary.interactor.DictionaryInteractor
import mihon.domain.dictionary.model.Dictionary
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.ankidroid.service.AnkiDroidPreferences
import tachiyomi.i18n.MR

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
class AnkiSettingsViewModel(
    private val ankiDroidRepository: AnkiDroidRepository,
    private val ankiDroidPreferences: AnkiDroidPreferences,
    private val context: Context,
    private val dictionaryInteractor: DictionaryInteractor,
) : ViewModel() {
    private val mutableState = MutableStateFlow(State())
    val state = mutableState.asStateFlow()

    init {
        loadInitialState()
    }

    private fun loadInitialState() {
        viewModelScope.launch {
            try {
                // Load saved preferences
                val savedDeckId = ankiDroidPreferences.deckId().get()
                val savedModelId = ankiDroidPreferences.modelId().get()
                val savedModelName = ankiDroidPreferences.modelName().get()
                val savedFieldMappings = ankiDroidPreferences.fieldMappings().get()

                mutableState.update {
                    it.copy(
                        selectedDeckId = savedDeckId,
                        selectedModelId = savedModelId,
                        modelName = savedModelName,
                        fieldMappings = savedFieldMappings,
                    )
                }

                // Load data from AnkiDroid API
                loadAnkiData()

                // Load dictionaries for dictionary-specific labels
                val dictionaries = dictionaryInteractor.getAllDictionaries()
                val freqDictionaryIds = dictionaryInteractor.getFreqDictionaryIds().toSet()
                val termDictionaryIds = dictionaries
                    .map { it.id }
                    .toSet() - freqDictionaryIds
                mutableState.update {
                    it.copy(
                        dictionaries = dictionaries,
                        freqDictionaryIds = freqDictionaryIds,
                        termDictionaryIds = termDictionaryIds,
                    )
                }
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to load initial state" }
                mutableState.update {
                    it.copy(
                        isLoading = false,
                        error = e.message ?: MR.strings.anki_failed_to_load_state.getString(context),
                    )
                }
            }
        }
    }

    fun loadAnkiData() {
        viewModelScope.launch {
            mutableState.update { it.copy(isLoading = true, error = null) }
            try {
                val isApiAvailable = ankiDroidRepository.isApiAvailable()
                val hasPermission = if (isApiAvailable) ankiDroidRepository.hasPermission() else false

                if (!isApiAvailable || !hasPermission) {
                    mutableState.update {
                        it.copy(
                            isApiAvailable = isApiAvailable,
                            hasPermission = hasPermission,
                            isLoading = false,
                        )
                    }
                    return@launch
                }

                val decks = ankiDroidRepository.getDecks()
                val models = ankiDroidRepository.getModels()

                // Get current selections from state
                var selectedDeckId = state.value.selectedDeckId
                var selectedModelId = state.value.selectedModelId
                val preferredDeckName = ankiDroidPreferences.deckName().get()
                val preferredModelName = state.value.modelName

                // If deck ID is invalid or not in available decks, get or create the preferred deck
                if (selectedDeckId <= 0 || !decks.containsKey(selectedDeckId)) {
                    val deckId = ankiDroidRepository.getOrCreateDeck(preferredDeckName, selectedDeckId)
                    if (deckId != null) {
                        selectedDeckId = deckId
                        ankiDroidPreferences.deckId().set(deckId)
                    }
                }

                // If model ID is invalid or not in available models, get or create the preferred model
                if (selectedModelId <= 0 || !models.containsKey(selectedModelId)) {
                    val modelId = ankiDroidRepository.getOrCreateModel(
                        preferredModelName,
                        selectedDeckId,
                        selectedModelId,
                    )
                    if (modelId != null) {
                        selectedModelId = modelId
                        ankiDroidPreferences.modelId().set(modelId)
                    }
                }

                // Reload decks/models in case new ones were created
                val updatedDecks = ankiDroidRepository.getDecks()
                val updatedModels = ankiDroidRepository.getModels()

                // Load model fields if a model is selected
                val modelFields = if (selectedModelId > 0) {
                    ankiDroidRepository.getModelFields(selectedModelId)
                } else {
                    emptyList()
                }

                mutableState.update {
                    it.copy(
                        isApiAvailable = true,
                        hasPermission = true,
                        decks = updatedDecks,
                        models = updatedModels,
                        modelFields = modelFields,
                        selectedDeckId = selectedDeckId,
                        selectedModelId = selectedModelId,
                        isLoading = false,
                    )
                }
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to load AnkiDroid data" }
                mutableState.update {
                    it.copy(
                        isLoading = false,
                        error = e.message ?: MR.strings.anki_failed_to_load_data.getString(context),
                    )
                }
            }
        }
    }

    fun selectDeck(deckId: Long) {
        mutableState.update { it.copy(selectedDeckId = deckId) }
        ankiDroidPreferences.deckId().set(deckId)
    }

    fun selectModel(modelId: Long) {
        viewModelScope.launch {
            mutableState.update { it.copy(selectedModelId = modelId, isLoading = true) }
            ankiDroidPreferences.modelId().set(modelId)
            try {
                val modelFields = if (modelId > 0) {
                    ankiDroidRepository.getModelFields(modelId)
                } else {
                    emptyList()
                }
                mutableState.update {
                    it.copy(
                        modelFields = modelFields,
                        isLoading = false,
                    )
                }
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to load model fields" }
                mutableState.update {
                    it.copy(
                        isLoading = false,
                        error = e.message ?: MR.strings.anki_failed_to_load_model_fields.getString(context),
                    )
                }
            }
        }
    }

    fun updateFieldMapping(ankiField: String, appVariable: String) {
        mutableState.update { currentState ->
            val updatedMappings = currentState.fieldMappings.toMutableMap()
            updatedMappings[ankiField] = appVariable
            ankiDroidPreferences.fieldMappings().set(updatedMappings)
            currentState.copy(fieldMappings = updatedMappings)
        }
    }

    fun deckNamePreference(): Preference<String> {
        return ankiDroidPreferences.deckName()
    }

    fun additionalTagPreference(): Preference<String> {
        return ankiDroidPreferences.additionalTag()
    }

    fun mangaSourceTagsPreference(): Preference<Boolean> {
        return ankiDroidPreferences.mangaSourceTags()
    }

    fun audioPrefillPreference(): Preference<Boolean> {
        return ankiDroidPreferences.dictionaryAudioPrefill()
    }

    fun croppedImageExportPreference(): Preference<Boolean> {
        return ankiDroidPreferences.croppedImageExport()
    }

    fun boldSentenceWordPreference(): Preference<Boolean> {
        return ankiDroidPreferences.boldSentenceWord()
    }

    fun clearError() {
        mutableState.update { it.copy(error = null) }
    }

    @Immutable
    data class State(
        val isApiAvailable: Boolean = false,
        val hasPermission: Boolean = false,
        val decks: Map<Long, String> = emptyMap(),
        val models: Map<Long, String> = emptyMap(),
        val modelFields: List<String> = emptyList(),
        val dictionaries: List<Dictionary> = emptyList(),
        val freqDictionaryIds: Set<Long> = emptySet(),
        val termDictionaryIds: Set<Long> = emptySet(),
        val selectedDeckId: Long = -1L,
        val selectedModelId: Long = -1L,
        val modelName: String = "Yomihon Card",
        val fieldMappings: Map<String, String> = emptyMap(),
        val isLoading: Boolean = true,
        val error: String? = null,
    )

    companion object {
        val APP_FIELDS = listOf(
            "audio",
            "expression",
            "frequency",
            "freqAvgValue",
            "freqLowestValue",
            "furigana",
            "glossary-first",
            "glossary-all",
            "picture",
            "pitchAccent",
            "reading",
            "sentence",
        )
    }
}
