package mihon.app.di

import android.app.Application
import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.dictionary.DictionaryPreferences
import eu.kanade.tachiyomi.data.dictionary.audio.DictionaryAudioPlayerImpl
import eu.kanade.tachiyomi.data.dictionary.audio.DictionaryAudioRepositoryImpl
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.data.ocr.OcrChapterScanner
import eu.kanade.tachiyomi.data.ocr.OcrPageSourceGateway
import eu.kanade.tachiyomi.data.ocr.OcrPageSourceGatewayImpl
import eu.kanade.tachiyomi.data.ocr.OcrPageSourceResolver
import eu.kanade.tachiyomi.data.ocr.OcrQueueActions
import eu.kanade.tachiyomi.data.ocr.OcrScanManager
import eu.kanade.tachiyomi.data.ocr.OcrScanNotifier
import eu.kanade.tachiyomi.data.ocr.OcrScanStore
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.ui.reader.ReaderSelectionCropper
import kotlinx.serialization.json.Json
import mihon.data.ankidroid.AnkiDroidRepositoryImpl
import mihon.data.dictionary.DictionaryParserImpl
import mihon.data.dictionary.DictionaryRepositoryImpl
import mihon.data.dictionary.DictionarySearchGatewayImpl
import mihon.data.dictionary.HoshiDictionaryStore
import mihon.data.dictionary.LegacyDictionaryArchiveBuilder
import mihon.data.ocr.OcrRepositoryImpl
import mihon.data.panel.PanelDetectionRepositoryImpl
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
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.data.Database
import tachiyomi.data.source.SavedSearchRepositoryImpl
import tachiyomi.domain.ankidroid.service.AnkiDroidPreferences
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.source.interactor.DeleteSavedSearchById
import tachiyomi.domain.source.interactor.GetSavedSearchById
import tachiyomi.domain.source.interactor.GetSavedSearchBySourceId
import tachiyomi.domain.source.interactor.InsertSavedSearch
import tachiyomi.domain.source.repository.SavedSearchRepository
import tachiyomi.domain.source.service.SourceManager

@BindingContainer
internal object CustomBindings {

    @Provides
    fun providesAddDictionaryCard(repository: AnkiDroidRepository): AddDictionaryCard =
        AddDictionaryCard(repository)

    @Provides
    @SingleIn(AppScope::class)
    fun providesAnkiDroidPreferences(preferenceStore: PreferenceStore): AnkiDroidPreferences =
        AnkiDroidPreferences(preferenceStore)

    @Provides
    @SingleIn(AppScope::class)
    fun providesAnkiDroidRepositoryImpl(
        context: Context,
        ankiDroidPreferences: AnkiDroidPreferences,
    ): AnkiDroidRepositoryImpl =
        AnkiDroidRepositoryImpl(context, ankiDroidPreferences)

    @Provides
    fun providesClearCachedChapterOcr(ocrRepository: OcrRepository): ClearCachedChapterOcr =
        ClearCachedChapterOcr(ocrRepository)

    @Provides
    fun providesClearOcrCache(ocrRepository: OcrRepository): ClearOcrCache =
        ClearOcrCache(ocrRepository)

    @Provides
    fun providesDeleteSavedSearchById(savedSearchRepository: SavedSearchRepository): DeleteSavedSearchById =
        DeleteSavedSearchById(savedSearchRepository)

    @Provides
    fun providesDetectPanels(panelDetectionRepository: PanelDetectionRepository): DetectPanels =
        DetectPanels(panelDetectionRepository)

    @Provides
    @SingleIn(AppScope::class)
    fun providesDictionaryAudioPlayerImpl(): DictionaryAudioPlayerImpl =
        DictionaryAudioPlayerImpl()

    @Provides
    @SingleIn(AppScope::class)
    fun providesDictionaryAudioRepositoryImpl(
        context: Context,
        networkHelper: NetworkHelper,
    ): DictionaryAudioRepositoryImpl =
        DictionaryAudioRepositoryImpl(context, networkHelper)

    @Provides
    fun providesDictionaryInteractor(dictionaryRepository: DictionaryRepository): DictionaryInteractor =
        DictionaryInteractor(dictionaryRepository)

    @Provides
    @SingleIn(AppScope::class)
    fun providesDictionaryPreferences(preferenceStore: PreferenceStore): DictionaryPreferences =
        DictionaryPreferences(preferenceStore)

    @Provides
    @SingleIn(AppScope::class)
    fun providesDictionaryRepositoryImpl(database: Database): DictionaryRepositoryImpl =
        DictionaryRepositoryImpl(database)

    @Provides
    @SingleIn(AppScope::class)
    fun providesDictionarySearchGatewayImpl(
        dictionaryRepository: DictionaryRepository,
        dictionarySearchBackend: DictionarySearchBackend,
    ): DictionarySearchGatewayImpl =
        DictionarySearchGatewayImpl(dictionaryRepository, dictionarySearchBackend)

    @Provides
    fun providesFindExistingAnkiNotes(repository: AnkiDroidRepository): FindExistingAnkiNotes =
        FindExistingAnkiNotes(repository)

    @Provides
    fun providesGetCachedChapterIdsOcr(ocrRepository: OcrRepository): GetCachedChapterIdsOcr =
        GetCachedChapterIdsOcr(ocrRepository)

    @Provides
    fun providesGetCachedPageOcr(ocrRepository: OcrRepository): GetCachedPageOcr =
        GetCachedPageOcr(ocrRepository)

    @Provides
    fun providesGetOcrCacheSize(ocrRepository: OcrRepository): GetOcrCacheSize =
        GetOcrCacheSize(ocrRepository)

    @Provides
    fun providesGetSavedSearchById(savedSearchRepository: SavedSearchRepository): GetSavedSearchById =
        GetSavedSearchById(savedSearchRepository)

    @Provides
    fun providesGetSavedSearchBySourceId(savedSearchRepository: SavedSearchRepository): GetSavedSearchBySourceId =
        GetSavedSearchBySourceId(savedSearchRepository)

    @Provides
    @SingleIn(AppScope::class)
    fun providesHoshiDictionaryStore(
        context: Context,
        dictionaryRepository: DictionaryRepository,
        dictionaryParser: DictionaryParser,
    ): HoshiDictionaryStore =
        HoshiDictionaryStore(context.applicationContext as Application, dictionaryRepository, dictionaryParser)

    @Provides
    fun providesInsertSavedSearch(savedSearchRepository: SavedSearchRepository): InsertSavedSearch =
        InsertSavedSearch(savedSearchRepository)

    @Provides
    @SingleIn(AppScope::class)
    fun providesLegacyDictionaryArchiveBuilder(
        dictionaryRepository: DictionaryRepository,
        dictionaryLegacyRepository: DictionaryLegacyRepository,
    ): LegacyDictionaryArchiveBuilder =
        LegacyDictionaryArchiveBuilder(dictionaryRepository, dictionaryLegacyRepository)

    @Provides
    @SingleIn(AppScope::class)
    fun providesOcrChapterScanner(
        context: Context,
        getChapter: GetChapter,
        getManga: GetManga,
        clearCachedChapterOcr: ClearCachedChapterOcr,
        withOcrScanSession: WithOcrScanSession,
        scanPageOcr: ScanPageOcr,
        pageSourceResolver: OcrPageSourceResolver,
        downloadPreferences: DownloadPreferences,
    ): OcrChapterScanner =
        OcrChapterScanner(
            context,
            getChapter,
            getManga,
            clearCachedChapterOcr,
            withOcrScanSession,
            scanPageOcr,
            pageSourceResolver,
            downloadPreferences,
        )

    @Provides
    @SingleIn(AppScope::class)
    fun providesOcrPageSourceGatewayImpl(
        context: Context,
        downloadManager: DownloadManager,
        downloadProvider: DownloadProvider,
    ): OcrPageSourceGatewayImpl =
        OcrPageSourceGatewayImpl(context, downloadManager, downloadProvider)

    @Provides
    @SingleIn(AppScope::class)
    fun providesOcrPageSourceResolver(
        sourceManager: SourceManager,
        downloadManager: DownloadManager,
        pageSourceGateway: OcrPageSourceGateway,
    ): OcrPageSourceResolver =
        OcrPageSourceResolver(sourceManager, downloadManager, pageSourceGateway)

    @Provides
    @SingleIn(AppScope::class)
    fun providesOcrPreferences(preferenceStore: PreferenceStore): OcrPreferences =
        OcrPreferences(preferenceStore)

    @Provides
    fun providesOcrProcessor(ocrRepository: OcrRepository): OcrProcessor =
        OcrProcessor(ocrRepository)

    @Provides
    fun providesOcrQueueActions(ocrScanManager: OcrScanManager, getChapter: GetChapter): OcrQueueActions =
        OcrQueueActions(ocrScanManager, getChapter)

    @Provides
    @SingleIn(AppScope::class)
    fun providesOcrRepositoryImpl(context: Context, ocrPreferences: OcrPreferences): OcrRepositoryImpl =
        OcrRepositoryImpl(context, ocrPreferences)

    @Provides
    @SingleIn(AppScope::class)
    fun providesOcrScanManager(
        context: Context,
        store: OcrScanStore,
        scanner: OcrChapterScanner,
        notifier: OcrScanNotifier,
    ): OcrScanManager =
        OcrScanManager(context, store, scanner, notifier)

    @Provides
    @SingleIn(AppScope::class)
    fun providesOcrScanNotifier(context: Context): OcrScanNotifier =
        OcrScanNotifier(context)

    @Provides
    @SingleIn(AppScope::class)
    fun providesOcrScanStore(context: Context, json: Json): OcrScanStore =
        OcrScanStore(context, json)

    @Provides
    @SingleIn(AppScope::class)
    fun providesPanelDetectionRepositoryImpl(context: Context): PanelDetectionRepositoryImpl =
        PanelDetectionRepositoryImpl(context)

    @Provides
    @SingleIn(AppScope::class)
    fun providesReaderSelectionCropper(ocrPageSourceResolver: OcrPageSourceResolver): ReaderSelectionCropper =
        ReaderSelectionCropper(ocrPageSourceResolver)

    @Provides
    @SingleIn(AppScope::class)
    fun providesSavedSearchRepositoryImpl(database: Database): SavedSearchRepositoryImpl =
        SavedSearchRepositoryImpl(database)

    @Provides
    fun providesScanPageOcr(ocrRepository: OcrRepository): ScanPageOcr =
        ScanPageOcr(ocrRepository)

    @Provides
    fun providesSearchDictionaryTerms(
        dictionaryRepository: DictionaryRepository,
        dictionarySearchGateway: DictionarySearchGateway,
    ): SearchDictionaryTerms =
        SearchDictionaryTerms(dictionaryRepository, dictionarySearchGateway)

    @Provides
    fun providesWithOcrScanSession(ocrRepository: OcrRepository): WithOcrScanSession =
        WithOcrScanSession(ocrRepository)

    @Provides
    fun providesDictionaryRepository(implementation: DictionaryRepositoryImpl): DictionaryRepository = implementation

    @Provides
    fun providesDictionaryLegacyRepository(
        implementation: DictionaryRepositoryImpl,
    ): DictionaryLegacyRepository = implementation

    @Provides
    fun providesDictionaryMigrationStatusRepository(
        implementation: DictionaryRepositoryImpl,
    ): DictionaryMigrationStatusRepository = implementation

    @Provides
    @SingleIn(AppScope::class)
    fun providesDictionaryParser(): DictionaryParser = DictionaryParserImpl()

    @Provides
    fun providesDictionarySearchBackend(implementation: HoshiDictionaryStore): DictionarySearchBackend = implementation

    @Provides
    fun providesDictionaryStorageGateway(
        implementation: HoshiDictionaryStore,
    ): DictionaryStorageGateway = implementation

    @Provides
    fun providesDictionarySearchGateway(
        implementation: DictionarySearchGatewayImpl,
    ): DictionarySearchGateway = implementation

    @Provides
    fun providesDictionaryArchiveBuilder(
        implementation: LegacyDictionaryArchiveBuilder,
    ): DictionaryArchiveBuilder = implementation

    @Provides
    fun providesDictionaryAudioRepository(
        implementation: DictionaryAudioRepositoryImpl,
    ): DictionaryAudioRepository = implementation

    @Provides
    fun providesDictionaryAudioPlayer(implementation: DictionaryAudioPlayerImpl): DictionaryAudioPlayer = implementation

    @Provides
    fun providesAnkiDroidRepository(implementation: AnkiDroidRepositoryImpl): AnkiDroidRepository = implementation

    @Provides
    fun providesOcrRepository(implementation: OcrRepositoryImpl): OcrRepository = implementation

    @Provides
    fun providesOcrPageSourceGateway(implementation: OcrPageSourceGatewayImpl): OcrPageSourceGateway = implementation

    @Provides
    fun providesPanelDetectionRepository(
        implementation: PanelDetectionRepositoryImpl,
    ): PanelDetectionRepository = implementation

    @Provides
    fun providesSavedSearchRepository(implementation: SavedSearchRepositoryImpl): SavedSearchRepository = implementation
}
