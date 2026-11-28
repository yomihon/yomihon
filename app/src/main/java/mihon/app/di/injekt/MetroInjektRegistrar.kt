package mihon.app.di.injekt

import android.app.Application
import android.content.Context
import eu.kanade.domain.dictionary.DictionaryPreferences
import eu.kanade.tachiyomi.data.ocr.OcrChapterScanner
import eu.kanade.tachiyomi.data.ocr.OcrPageSourceGateway
import eu.kanade.tachiyomi.data.ocr.OcrPageSourceResolver
import eu.kanade.tachiyomi.data.ocr.OcrQueueActions
import eu.kanade.tachiyomi.data.ocr.OcrScanManager
import eu.kanade.tachiyomi.data.ocr.OcrScanNotifier
import eu.kanade.tachiyomi.data.ocr.OcrScanStore
import eu.kanade.tachiyomi.network.JavaScriptEngine
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.ui.reader.ReaderSelectionCropper
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import mihon.app.di.AppGraph
import mihon.core.metro.GraphProvider
import mihon.data.dictionary.HoshiDictionaryStore
import mihon.data.dictionary.LegacyDictionaryArchiveBuilder
import mihon.domain.ankidroid.interactor.AddDictionaryCard
import mihon.domain.ankidroid.interactor.FindExistingAnkiNotes
import mihon.domain.ankidroid.repository.AnkiDroidRepository
import mihon.domain.dictionary.audio.DictionaryAudioPlayer
import mihon.domain.dictionary.audio.DictionaryAudioRepository
import mihon.domain.dictionary.interactor.DictionaryInteractor
import mihon.domain.dictionary.interactor.SearchDictionaryTerms
import mihon.domain.dictionary.repository.DictionaryLegacyRepository
import mihon.domain.dictionary.repository.DictionaryMigrationStatusRepository
import mihon.domain.dictionary.repository.DictionaryRepository
import mihon.domain.dictionary.service.DictionaryArchiveBuilder
import mihon.domain.dictionary.service.DictionaryParser
import mihon.domain.dictionary.service.DictionarySearchBackend
import mihon.domain.dictionary.service.DictionarySearchGateway
import mihon.domain.dictionary.service.DictionaryStorageGateway
import mihon.domain.ocr.interactor.ClearCachedChapterOcr
import mihon.domain.ocr.interactor.ClearOcrCache
import mihon.domain.ocr.interactor.GetCachedChapterIdsOcr
import mihon.domain.ocr.interactor.GetCachedPageOcr
import mihon.domain.ocr.interactor.GetOcrCacheSize
import mihon.domain.ocr.interactor.OcrProcessor
import mihon.domain.ocr.interactor.ScanPageOcr
import mihon.domain.ocr.interactor.WithOcrScanSession
import mihon.domain.ocr.repository.OcrRepository
import mihon.domain.ocr.service.OcrPreferences
import mihon.domain.panel.interactor.DetectPanels
import mihon.domain.panel.repository.PanelDetectionRepository
import nl.adaptivity.xmlutil.serialization.XML
import tachiyomi.domain.ankidroid.service.AnkiDroidPreferences
import tachiyomi.domain.source.interactor.DeleteSavedSearchById
import tachiyomi.domain.source.interactor.GetSavedSearchById
import tachiyomi.domain.source.interactor.GetSavedSearchBySourceId
import tachiyomi.domain.source.interactor.InsertSavedSearch
import tachiyomi.domain.source.repository.SavedSearchRepository
import uy.kohesive.injekt.api.InjektionException
import uy.kohesive.injekt.api.InjektModule
import uy.kohesive.injekt.api.InjektRegistrar
import uy.kohesive.injekt.api.TypeReference
import java.lang.reflect.Type

internal class MetroInjektRegistrar(
    private val application: Application,
    private val graphProvider: GraphProvider<AppGraph>,
) : InjektRegistrar {

    private val graph: AppGraph inline get() = graphProvider.graph

    private val bindings = mapOf<Type, () -> Any>(
        Application::class.java to { application },
        Context::class.java to { application },

        Json::class.java to { graph.json },
        ProtoBuf::class.java to { graph.protoBuf },
        XML::class.java to { graph.xml },

        NetworkHelper::class.java to { graph.networkHelper },
        JavaScriptEngine::class.java to { graph.javaScriptEngine },

        // Custom consumers use the same Metro-owned instances while they migrate from Injekt.
        AddDictionaryCard::class.java to { graph.addDictionaryCard },
        AnkiDroidPreferences::class.java to { graph.ankiDroidPreferences },
        AnkiDroidRepository::class.java to { graph.ankiDroidRepository },
        ClearCachedChapterOcr::class.java to { graph.clearCachedChapterOcr },
        ClearOcrCache::class.java to { graph.clearOcrCache },
        DeleteSavedSearchById::class.java to { graph.deleteSavedSearchById },
        DetectPanels::class.java to { graph.detectPanels },
        DictionaryArchiveBuilder::class.java to { graph.dictionaryArchiveBuilder },
        DictionaryAudioPlayer::class.java to { graph.dictionaryAudioPlayer },
        DictionaryAudioRepository::class.java to { graph.dictionaryAudioRepository },
        DictionaryInteractor::class.java to { graph.dictionaryInteractor },
        DictionaryLegacyRepository::class.java to { graph.dictionaryLegacyRepository },
        DictionaryMigrationStatusRepository::class.java to { graph.dictionaryMigrationStatusRepository },
        DictionaryParser::class.java to { graph.dictionaryParser },
        DictionaryPreferences::class.java to { graph.dictionaryPreferences },
        DictionaryRepository::class.java to { graph.dictionaryRepository },
        DictionarySearchBackend::class.java to { graph.dictionarySearchBackend },
        DictionarySearchGateway::class.java to { graph.dictionarySearchGateway },
        DictionaryStorageGateway::class.java to { graph.dictionaryStorageGateway },
        FindExistingAnkiNotes::class.java to { graph.findExistingAnkiNotes },
        GetCachedChapterIdsOcr::class.java to { graph.getCachedChapterIdsOcr },
        GetCachedPageOcr::class.java to { graph.getCachedPageOcr },
        GetOcrCacheSize::class.java to { graph.getOcrCacheSize },
        GetSavedSearchById::class.java to { graph.getSavedSearchById },
        GetSavedSearchBySourceId::class.java to { graph.getSavedSearchBySourceId },
        HoshiDictionaryStore::class.java to { graph.hoshiDictionaryStore },
        InsertSavedSearch::class.java to { graph.insertSavedSearch },
        LegacyDictionaryArchiveBuilder::class.java to { graph.legacyDictionaryArchiveBuilder },
        OcrChapterScanner::class.java to { graph.ocrChapterScanner },
        OcrPageSourceGateway::class.java to { graph.ocrPageSourceGateway },
        OcrPageSourceResolver::class.java to { graph.ocrPageSourceResolver },
        OcrPreferences::class.java to { graph.ocrPreferences },
        OcrProcessor::class.java to { graph.ocrProcessor },
        OcrQueueActions::class.java to { graph.ocrQueueActions },
        OcrRepository::class.java to { graph.ocrRepository },
        OcrScanManager::class.java to { graph.ocrScanManager },
        OcrScanNotifier::class.java to { graph.ocrScanNotifier },
        OcrScanStore::class.java to { graph.ocrScanStore },
        PanelDetectionRepository::class.java to { graph.panelDetectionRepository },
        ReaderSelectionCropper::class.java to { graph.readerSelectionCropper },
        SavedSearchRepository::class.java to { graph.savedSearchRepository },
        ScanPageOcr::class.java to { graph.scanPageOcr },
        SearchDictionaryTerms::class.java to { graph.searchDictionaryTerms },
        WithOcrScanSession::class.java to { graph.withOcrScanSession },

    )

    override fun <R : Any> getInstance(forType: Type): R = getInstanceOrNull(forType)
        ?: throw InjektionException("$forType is not exposed to Injekt, add it to ${this::class.simpleName}")

    override fun <R : Any> getInstanceOrElse(forType: Type, default: R): R = getInstanceOrNull(forType) ?: default

    override fun <R : Any> getInstanceOrElse(forType: Type, default: () -> R): R =
        getInstanceOrNull(forType) ?: default()

    @Suppress("UNCHECKED_CAST")
    override fun <R : Any> getInstanceOrNull(forType: Type): R? = bindings[forType]?.invoke() as R?

    override fun <R : Any, K : Any> getKeyedInstance(forType: Type, key: K): R = unsupported("Keyed injection")

    override fun <R : Any, K : Any> getKeyedInstanceOrElse(forType: Type, key: K, default: R): R =
        unsupported("Keyed injection")

    override fun <R : Any, K : Any> getKeyedInstanceOrElse(forType: Type, key: K, default: () -> R): R =
        unsupported("Keyed injection")

    @Suppress("RedundantNullableReturnType")
    override fun <R : Any, K : Any> getKeyedInstanceOrNull(forType: Type, key: K): R? = unsupported("Keyed injection")

    override fun <R : Any> getLogger(expectedLoggerType: Type, byName: String): R = unsupported("Logger injection")

    override fun <R : Any, T : Any> getLogger(expectedLoggerType: Type, forClass: Class<T>): R =
        unsupported("Logger injection")

    override fun <T : Any> addSingleton(forType: TypeReference<T>, singleInstance: T) = readOnly()

    override fun <R : Any> addSingletonFactory(forType: TypeReference<R>, factoryCalledOnce: () -> R) = readOnly()

    override fun <R : Any> addFactory(forType: TypeReference<R>, factoryCalledEveryTime: () -> R) = readOnly()

    override fun <R : Any> addPerThreadFactory(forType: TypeReference<R>, factoryCalledOncePerThread: () -> R) =
        readOnly()

    override fun <R : Any, K : Any> addPerKeyFactory(forType: TypeReference<R>, factoryCalledPerKey: (K) -> R) =
        readOnly()

    override fun <R : Any, K : Any> addPerThreadPerKeyFactory(
        forType: TypeReference<R>,
        factoryCalledPerKeyPerThread: (K) -> R,
    ) = readOnly()

    override fun <R : Any> addLoggerFactory(
        forLoggerType: TypeReference<R>,
        factoryByName: (String) -> R,
        factoryByClass: (Class<Any>) -> R,
    ) = readOnly()

    override fun <O : Any, T : O> addAlias(
        existingRegisteredType: TypeReference<T>,
        otherAncestorOrInterface: TypeReference<O>,
    ) = readOnly()

    override fun <T : Any> hasFactory(forType: TypeReference<T>): Boolean = forType.type in bindings

    override fun importModule(submodule: InjektModule) = readOnly()

    private fun readOnly(): Nothing = throw UnsupportedOperationException("Mihon's Injekt instance is read-only")

    private fun unsupported(feature: String): Nothing =
        throw UnsupportedOperationException("$feature is not supported by Mihon's Injekt instance")
}
