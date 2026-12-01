package tachiyomi.domain.ankidroid.service

import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

class AnkiDroidPreferences(
    private val preferenceStore: PreferenceStore,
) {
    fun deckId() = preferenceStore.getLong("ankidroid_deck_id", -1L)
    fun modelId() = preferenceStore.getLong("ankidroid_model_id", -1L)
    fun deckName() = preferenceStore.getString("ankidroid_deck_name", "Yomihon")
    fun modelName() = preferenceStore.getString("ankidroid_model_name", "Yomihon Card")
    fun additionalTag() = preferenceStore.getString("ankidroid_additional_tag", "")
    fun mangaSourceTags() = preferenceStore.getBoolean("ankidroid_manga_source_tags", false)
    fun dictionaryAudioPrefill() = preferenceStore.getBoolean("pref_anki_dictionary_audio_prefill", true)
    fun croppedImageExport() = preferenceStore.getBoolean("pref_cropped_image_export", false)
    fun boldSentenceWord() = preferenceStore.getBoolean("pref_anki_bold_sentence_word", false)

    fun fieldMappings(): Preference<Map<String, String>> = preferenceStore.getObjectFromString(
        key = "ankidroid_field_mappings",
        defaultValue = DEFAULT_FIELD_MAPPINGS,
        serializer = { map ->
            map.entries.joinToString(ENTRY_SEPARATOR) { (key, value) ->
                "$key$KEY_VALUE_SEPARATOR$value"
            }
        },
        deserializer = { serialized ->
            if (serialized.isEmpty()) {
                DEFAULT_FIELD_MAPPINGS
            } else {
                serialized.split(ENTRY_SEPARATOR)
                    .mapNotNull { entry ->
                        val parts = entry.split(KEY_VALUE_SEPARATOR, limit = 2)
                        if (parts.size == 2) {
                            parts[0] to parts[1]
                        } else {
                            null
                        }
                    }
                    .toMap()
            }
        },
    )

    companion object {
        private const val ENTRY_SEPARATOR = "||"
        private const val KEY_VALUE_SEPARATOR = "::"

        val DEFAULT_FIELD_MAPPINGS = mapOf(
            "Word" to "expression",
            "Word Reading" to "furigana",
            "Word Meaning" to "glossary",
            "Sentence" to "sentence",
            "Word Audio" to "audio",
            "Pitch Accent" to "pitchAccent",
            "Frequency" to "frequency",
            "Picture" to "picture",
        )
    }
}
