package mihon.app.di

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metrox.viewmodel.MetroViewModelFactory
import dev.zacsweers.metrox.viewmodel.ViewModelGraph
import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.dictionary.DictionaryPreferences
import eu.kanade.domain.extension.interactor.TrustExtension
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.domain.track.interactor.AddTracks
import eu.kanade.domain.track.service.DelayedTrackingUpdateWorker
import eu.kanade.domain.track.service.TrackPreferences
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.tachiyomi.App
import eu.kanade.tachiyomi.core.security.PrivacyPreferences
import eu.kanade.tachiyomi.core.security.SecurityPreferences
import eu.kanade.tachiyomi.data.backup.create.BackupCreateWorker
import eu.kanade.tachiyomi.data.backup.restore.BackupRestoreWorker
import eu.kanade.tachiyomi.data.cache.ChapterCache
import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.data.dictionary.DictionaryImportJob
import eu.kanade.tachiyomi.data.dictionary.DictionaryMigrationJob
import eu.kanade.tachiyomi.data.download.DownloadCache
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadWorker
import eu.kanade.tachiyomi.data.library.LibraryUpdateWorker
import eu.kanade.tachiyomi.data.library.MetadataUpdateWorker
import eu.kanade.tachiyomi.data.notification.NotificationReceiver
import eu.kanade.tachiyomi.data.ocr.OcrChapterScanner
import eu.kanade.tachiyomi.data.ocr.OcrPageSourceGateway
import eu.kanade.tachiyomi.data.ocr.OcrPageSourceResolver
import eu.kanade.tachiyomi.data.ocr.OcrQueueActions
import eu.kanade.tachiyomi.data.ocr.OcrScanJob
import eu.kanade.tachiyomi.data.ocr.OcrScanManager
import eu.kanade.tachiyomi.data.ocr.OcrScanNotifier
import eu.kanade.tachiyomi.data.ocr.OcrScanStore
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.data.updater.AppUpdateChecker
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.util.ExtensionInstallActivity
import eu.kanade.tachiyomi.network.JavaScriptEngine
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.NetworkPreferences
import eu.kanade.tachiyomi.ui.base.delegate.SecureActivityDelegateImpl
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.reader.ReaderSelectionCropper
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import eu.kanade.tachiyomi.ui.setting.track.BaseOAuthLoginActivity
import eu.kanade.tachiyomi.ui.webview.WebViewActivity
import eu.kanade.tachiyomi.util.CrashLogUtil
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import mihon.core.metro.IsDebugBuild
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
import mihon.domain.extension.interactor.GetExtensionStoreCountAsFlow
import mihon.domain.extension.repository.ExtensionStoreRepository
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
import tachiyomi.domain.backup.service.BackupPreferences
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.interactor.ResetCategoryFlags
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.GetFavorites
import tachiyomi.domain.manga.interactor.ResetViewerFlags
import tachiyomi.domain.source.interactor.DeleteSavedSearchById
import tachiyomi.domain.source.interactor.GetSavedSearchById
import tachiyomi.domain.source.interactor.GetSavedSearchBySourceId
import tachiyomi.domain.source.interactor.InsertSavedSearch
import tachiyomi.domain.source.repository.SavedSearchRepository
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.storage.service.StoragePreferences
import tachiyomi.domain.track.interactor.UpsertTrack

@DependencyGraph(
    scope = AppScope::class,
    bindingContainers = [AppBindings::class, CustomBindings::class],
)
internal interface AppGraph : ViewModelGraph {
    fun inject(app: App)
    fun inject(mainActivity: MainActivity)
    fun inject(readerActivity: ReaderActivity)
    fun inject(webViewActivity: WebViewActivity)
    fun inject(baseOAuthLoginActivity: BaseOAuthLoginActivity)
    fun inject(libraryUpdateWorker: LibraryUpdateWorker)
    fun inject(metadataUpdateWorker: MetadataUpdateWorker)
    fun inject(backupRestoreWorker: BackupRestoreWorker)
    fun inject(worker: DictionaryImportJob)

    fun inject(worker: DictionaryMigrationJob)

    fun inject(worker: OcrScanJob)

    fun inject(backupCreateWorker: BackupCreateWorker)
    fun inject(delayedTrackingUpdateWorker: DelayedTrackingUpdateWorker)
    fun inject(downloadWorker: DownloadWorker)
    fun inject(notificationReceiver: NotificationReceiver)
    fun inject(notificationReceiver: SecureActivityDelegateImpl)
    fun inject(extensionInstallActivity: ExtensionInstallActivity)

    val context: Context

    val viewModelFactory: MetroViewModelFactory

    val basePreferences: BasePreferences
    val uiPreferences: UiPreferences
    val readerPreferences: ReaderPreferences
    val networkPreferences: NetworkPreferences
    val libraryPreferences: LibraryPreferences
    val sourcePreferences: SourcePreferences
    val trackPreferences: TrackPreferences
    val backupPreferences: BackupPreferences
    val storagePreferences: StoragePreferences
    val privacyPreferences: PrivacyPreferences
    val securityPreferences: SecurityPreferences
    val downloadPreferences: DownloadPreferences

    val crashLogUtil: CrashLogUtil

    val downloadManager: DownloadManager

    val updateChecker: AppUpdateChecker

    val trustExtension: TrustExtension
    val extensionStoreRepository: ExtensionStoreRepository

    val sourceManager: SourceManager
    val trackerManager: TrackerManager
    val extensionManager: ExtensionManager
    val chapterCache: ChapterCache
    val coverCache: CoverCache
    val downloadCache: DownloadCache

    val json: Json
    val protoBuf: ProtoBuf
    val xml: XML
    val networkHelper: NetworkHelper
    val javaScriptEngine: JavaScriptEngine

    val getFavorites: GetFavorites
    val getCategories: GetCategories
    val resetViewerFlags: ResetViewerFlags
    val resetCategoryFlags: ResetCategoryFlags
    val addTracks: AddTracks
    val upsertTrack: UpsertTrack

    val getExtensionStoreCountAsFlow: GetExtensionStoreCountAsFlow

    val addDictionaryCard: AddDictionaryCard
    val ankiDroidPreferences: AnkiDroidPreferences
    val ankiDroidRepository: AnkiDroidRepository
    val clearCachedChapterOcr: ClearCachedChapterOcr
    val clearOcrCache: ClearOcrCache
    val deleteSavedSearchById: DeleteSavedSearchById
    val detectPanels: DetectPanels
    val dictionaryArchiveBuilder: DictionaryArchiveBuilder
    val dictionaryAudioPlayer: DictionaryAudioPlayer
    val dictionaryAudioRepository: DictionaryAudioRepository
    val dictionaryInteractor: DictionaryInteractor
    val dictionaryLegacyRepository: DictionaryLegacyRepository
    val dictionaryMigrationStatusRepository: DictionaryMigrationStatusRepository
    val dictionaryParser: DictionaryParser
    val dictionaryPreferences: DictionaryPreferences
    val dictionaryRepository: DictionaryRepository
    val dictionarySearchBackend: DictionarySearchBackend
    val dictionarySearchGateway: DictionarySearchGateway
    val dictionaryStorageGateway: DictionaryStorageGateway
    val findExistingAnkiNotes: FindExistingAnkiNotes
    val getCachedChapterIdsOcr: GetCachedChapterIdsOcr
    val getCachedPageOcr: GetCachedPageOcr
    val getOcrCacheSize: GetOcrCacheSize
    val getSavedSearchById: GetSavedSearchById
    val getSavedSearchBySourceId: GetSavedSearchBySourceId
    val hoshiDictionaryStore: HoshiDictionaryStore
    val insertSavedSearch: InsertSavedSearch
    val legacyDictionaryArchiveBuilder: LegacyDictionaryArchiveBuilder
    val ocrChapterScanner: OcrChapterScanner
    val ocrPageSourceGateway: OcrPageSourceGateway
    val ocrPageSourceResolver: OcrPageSourceResolver
    val ocrPreferences: OcrPreferences
    val ocrProcessor: OcrProcessor
    val ocrQueueActions: OcrQueueActions
    val ocrRepository: OcrRepository
    val ocrScanManager: OcrScanManager
    val ocrScanNotifier: OcrScanNotifier
    val ocrScanStore: OcrScanStore
    val panelDetectionRepository: PanelDetectionRepository
    val readerSelectionCropper: ReaderSelectionCropper
    val savedSearchRepository: SavedSearchRepository
    val scanPageOcr: ScanPageOcr
    val searchDictionaryTerms: SearchDictionaryTerms
    val withOcrScanSession: WithOcrScanSession

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(@Provides context: Context, @Provides @IsDebugBuild isDebugBuild: Boolean): AppGraph
    }
}
