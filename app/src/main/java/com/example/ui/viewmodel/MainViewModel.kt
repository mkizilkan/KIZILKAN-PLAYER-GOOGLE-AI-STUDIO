package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.example.data.backup.BackupCryptoManager
import com.example.data.backup.BackupSelection
import com.example.data.backup.DriveBackupFile
import com.example.data.backup.GoogleDriveBackupClient
import com.example.data.backup.RestoreSummary
import com.example.data.db.AppDatabase
import com.example.data.db.CategorySummary
import com.example.data.db.ChannelOverrideEntity
import com.example.data.db.CustomGroupEntity
import com.example.data.db.CustomGroupItemEntity
import com.example.data.db.DownloadEntity
import com.example.data.db.EpgProgramEntity
import com.example.data.db.FlightEventEntity
import com.example.data.db.LibraryStateEntity
import com.example.data.db.MediaItemEntity
import com.example.data.db.PlaylistEntity
import com.example.data.db.ProfileEntity
import com.example.data.db.ProxyEntity
import com.example.data.db.ScanSessionEntity
import com.example.data.db.SearchNormalizer
import com.example.data.db.WatchStatEntity
import com.example.data.diagnostics.FlightRecorder
import com.example.data.downloads.DownloadManager
import com.example.data.iptv.SimpleJson
import com.example.data.iptv.StalkerClient
import com.example.data.iptv.StalkerSession
import com.example.data.transfer.LanNsdDiscovery
import com.example.data.transfer.PlaylistTransferBundle
import com.example.data.transfer.PlaylistTransferCrypto
import com.example.data.transfer.PlaylistTransferItem
import com.example.service.KeepAlive
import com.example.ui.screens.MultiViewSlotData
import com.example.ui.screens.PlaylistLocalMeta
import com.example.ui.screens.PlaylistSortMode
import com.example.ui.screens.PlaylistSorting
import com.example.ui.tv.TvFocusMemoryStore
import com.example.data.iptv.AccountMergeManager
import com.example.data.iptv.CatalogRepository
import com.example.data.iptv.DirectoryPanel
import com.example.data.iptv.DirectoryScope
import com.example.data.iptv.DirectorySource
import com.example.data.iptv.DirectoryStatsSummary
import com.example.data.iptv.DiscoveryProgress
import com.example.data.iptv.DuplicateAccountGroup
import com.example.data.iptv.FirebaseDnsClient
import com.example.data.iptv.FirebaseDnsDirectory
import com.example.data.iptv.ImportProgress
import com.example.data.iptv.LinkTestResult
import com.example.data.iptv.LinkTester
import com.example.data.iptv.NowNextEpg
import com.example.data.iptv.PanelOrigin
import com.example.data.iptv.ScanSpeedProfile
import com.example.data.iptv.SeriesDetail
import com.example.data.iptv.SeriesEpisode
import com.example.data.iptv.ServerCodeBinding
import com.example.data.iptv.SingleDiscoveryMode
import com.example.data.prefs.BufferTuning
import com.example.data.iptv.StbAddMode
import com.example.data.iptv.StbDiscoveryMatch
import com.example.data.iptv.StreamHealthStatus
import com.example.data.iptv.StreamHealthTester
import com.example.data.iptv.VodDetail
import com.example.data.iptv.XtreamClient
import com.example.data.iptv.XtreamDiscoveryMatch
import com.example.data.net.HttpClients
import com.example.data.prefs.AppPreferences
import com.example.data.prefs.AspectRatioMode
import com.example.data.prefs.AutoRefreshIntervals
import com.example.data.prefs.BufferProfile
import com.example.data.prefs.ColoredKey
import com.example.data.prefs.ColoredRemoteAction
import com.example.data.media.LocalMediaFolder
import com.example.data.media.LocalMediaScanner
import com.example.data.prefs.ParentalPolicy
import com.example.data.prefs.PosterGridDensity
import com.example.data.prefs.PreferredEngine
import com.example.data.prefs.TimeshiftMode
import com.example.data.prefs.TvLayoutMode
import com.example.data.prefs.TvModeOverride
import com.example.data.prefs.UserSettings
import com.example.data.iptv.MagBudgetProfile
import com.example.data.iptv.MagDiscoveryScope
import com.example.data.scan.BulkScanEngine
import com.example.data.scan.MagBulkResultItem
import com.example.data.scan.ProxyPoolManager
import com.example.data.scan.XtreamBulkCandidate
import com.example.data.scan.XtreamBulkResultItem
import com.example.data.security.ProfileSecurityManager
import com.example.player.ExternalPlayerLauncher
import com.example.player.PlaybackCoordinator
import com.example.player.PlaybackRequest
import com.example.player.RecordingEntry
import com.example.util.ShortcutHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class AppSection(val key: String, val label: String) {
    LIVE("live", "Canlı TV"),
    VOD("vod", "Filmler"),
    SERIES("series", "Diziler"),
    FAVORITES("favorites", "Favoriler"),
    RECENT("recent", "Son İzlenen"),
    EPG("epg", "TV Rehberi"),
    LOCAL("local", "Yerel Medya"),
    SETTINGS("settings", "Ayarlar")
}

data class LocalMediaEntry(
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long = -1L,
    val folderUri: String = ""
)

data class PendingDuplicateAdd(
    val existingPlaylist: PlaylistEntity,
    val newHost: String,
    val source: String,
    val onAppendBackupDns: () -> Unit,
    val onAddSeparately: () -> Unit
)

data class CatalogUiState(
    val selectedSection: AppSection = AppSection.LIVE,
    val activePlaylistId: String = "",
    val categories: List<CategorySummary> = emptyList(),
    val selectedCategory: String = "",
    val items: List<MediaItemEntity> = emptyList(),
    val isLoadingItems: Boolean = false,
    val nowNextMap: Map<String, NowNextEpg> = emptyMap(),
    val searchQuery: String = "",
    val searchResults: List<MediaItemEntity> = emptyList(),
    val isSearchOpen: Boolean = false,
    val importProgress: ImportProgress? = null,
    val isImporting: Boolean = false,
    val toastMessage: String = "",
    val detailItem: MediaItemEntity? = null,
    val seriesDetail: SeriesDetail? = null,
    val vodDetail: VodDetail? = null,
    val isLoadingDetail: Boolean = false,
    val duplicateGroups: List<DuplicateAccountGroup> = emptyList(),
    val linkTestResults: List<LinkTestResult> = emptyList(),
    val isTestingLinks: Boolean = false,
    val linkTestTotal: Int = 0,
    val epgTimeline: List<EpgProgramEntity> = emptyList(),
    val epgSelectedChannel: MediaItemEntity? = null,
    val localFiles: List<LocalMediaEntry> = emptyList(),
    val localFolders: List<LocalMediaFolder> = emptyList(),
    val pendingPinAction: (() -> Unit)? = null,
    val digitBuffer: String = "",
    val streamHealthMap: Map<String, StreamHealthStatus> = emptyMap(),
    val isTestingHealth: Boolean = false,
    val isTestingProxies: Boolean = false,
    val archiveChannels: List<MediaItemEntity> = emptyList(),
    val isLoadingCatchup: Boolean = false,
    val driveConnected: Boolean = false,
    val driveBackups: List<DriveBackupFile> = emptyList(),
    val driveTransferFiles: List<DriveBackupFile> = emptyList(),
    val isDriveBusy: Boolean = false,
    val firebaseDirectory: List<DirectoryPanel> = emptyList(),
    val firebaseDirectoryStats: DirectoryStatsSummary? = null,
    val isLoadingFirebaseDirectory: Boolean = false,
    val isFirebaseDiscovering: Boolean = false,
    val firebaseDiscoveryProgress: DiscoveryProgress? = null,
    val firebaseXtreamMatches: List<XtreamDiscoveryMatch> = emptyList(),
    val firebaseStbMatches: List<StbDiscoveryMatch> = emptyList(),
    val pendingDuplicateAdd: PendingDuplicateAdd? = null,
    val dbMigrationError: String? = null,
    val isRefreshingAll: Boolean = false,
    val refreshAllStatus: String = "",
    val recordings: List<RecordingEntry> = emptyList(),
    val availableParentalCategories: List<String> = emptyList(),
    val sessionUnlockedCategories: Set<String> = emptySet(),
    val orphanedItemsCount: Int = 0
)

data class DnsProbeInfo(
    val host: String,
    val ok: Boolean,
    val latencyMs: Long,
    val detail: String
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    val db = AppDatabase.getInstance(application)
    val prefs = AppPreferences(application)
    val flightRecorder = FlightRecorder(db.flightEventDao())
    val catalogRepo = CatalogRepository(application, db, flightRecorder)
    val mergeManager = AccountMergeManager(db, flightRecorder)
    val backupManager = BackupCryptoManager(db, prefs)
    val playbackCoordinator = PlaybackCoordinator(application, db, flightRecorder)
    val downloadManager = DownloadManager(application, db.downloadDao(), flightRecorder)
    val proxyPoolManager = ProxyPoolManager(db.proxyDao())
    val bulkScanEngine = BulkScanEngine(application, db.scanSessionDao(), proxyPoolManager)
    val streamHealthTester = StreamHealthTester()
    val tvFocusMemory = TvFocusMemoryStore(
        onPersistLastKey = { key ->
            viewModelScope.launch { prefs.update { it.copy(tvLastFocusKey = key) } }
        }
    )

    val settings: StateFlow<UserSettings> = prefs.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserSettings())

    val profiles: StateFlow<List<ProfileEntity>> = db.profileDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val playlists: StateFlow<List<PlaylistEntity>> = db.playlistDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /**
     * Single source of truth for saved-playlist ordering across every screen (L4/L6).
     */
    val sortedPlaylists: StateFlow<List<PlaylistEntity>> = combine(playlists, settings) { list, st ->
        PlaylistSorting.sortPlaylists(
            playlists = list,
            mode = PlaylistSortMode.fromKey(st.playlistSortMode),
            pinnedFirst = st.playlistPinnedFirst,
            pinnedIds = st.playlistPinnedIds,
            localMeta = PlaylistSorting.decodeLocalMeta(st.playlistLocalMetaJson)
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val downloads: StateFlow<List<DownloadEntity>> = downloadManager.downloadsFlow
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val proxies: StateFlow<List<ProxyEntity>> = proxyPoolManager.proxiesFlow
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val scanSessions: StateFlow<List<ScanSessionEntity>> = db.scanSessionDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val bulkMagState = bulkScanEngine.magState
    val bulkXtreamState = bulkScanEngine.xtreamState

    private val _oneTimeRecoveryCodeNotice = MutableStateFlow<Pair<String, String>?>(null)
    val oneTimeRecoveryCodeNotice: StateFlow<Pair<String, String>?> = _oneTimeRecoveryCodeNotice.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val customGroups: StateFlow<List<CustomGroupEntity>> = settings
        .flatMapLatest { db.customGroupDao().observeGroups(it.activeProfileId) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val customGroupMemberships: StateFlow<List<CustomGroupItemEntity>> = settings
        .flatMapLatest { db.customGroupDao().observeMemberships(it.activeProfileId) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val watchStats: StateFlow<List<WatchStatEntity>> = settings
        .flatMapLatest { db.watchStatDao().observeTopForProfile(it.activeProfileId) }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val lastRefreshDiff = catalogRepo.lastRefreshDiff

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val favorites: StateFlow<List<LibraryStateEntity>> = settings
        .flatMapLatest { db.libraryStateDao().observeFavorites(it.activeProfileId) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val recent: StateFlow<List<LibraryStateEntity>> = settings
        .flatMapLatest { db.libraryStateDao().observeRecent(it.activeProfileId, 60) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val flightEvents: StateFlow<List<FlightEventEntity>> = flightRecorder.observeRecent(250)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val playbackState = playbackCoordinator.uiState
    val castState = playbackCoordinator.castController.state

    private val _catalogState = MutableStateFlow(CatalogUiState())
    val catalogState: StateFlow<CatalogUiState> = _catalogState.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val activeOverrides: StateFlow<List<ChannelOverrideEntity>> = combine(settings, _catalogState) { st, cat ->
        st.activeProfileId to cat.activePlaylistId
    }.flatMapLatest { (profId, plId) ->
        db.channelOverrideDao().observeForPlaylist(profId, plId)
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val _isPlayerOpen = MutableStateFlow(false)
    val isPlayerOpen: StateFlow<Boolean> = _isPlayerOpen.asStateFlow()

    // S1/S2: Cold-start splash readiness & mandatory startup profile gate
    private val _startupReady = MutableStateFlow(false)
    val startupReady: StateFlow<Boolean> = _startupReady.asStateFlow()

    private val _startupProfileGateActive = MutableStateFlow(true)
    val startupProfileGateActive: StateFlow<Boolean> = _startupProfileGateActive.asStateFlow()

    private val _isAppForeground = MutableStateFlow(true)

    private var driveAccessToken: String = ""
    private val activeImportJobs = ConcurrentHashMap<String, Job>()
    private val stalkerEnrichJobs = ConcurrentHashMap<String, Job>()
    private var linkTestJob: Job? = null
    private var bulkMagJob: Job? = null
    private var bulkXtreamJob: Job? = null
    private var refreshAllJob: Job? = null
    private var digitClearJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var previousLiveRequest: PlaybackRequest? = null
    private var currentLiveRequest: PlaybackRequest? = null
    private var playbackStartedAtMs: Long = 0L
    private var playbackActiveCategory: String = ""
    private var localMediaHydrated = false
    private var orderBootstrapChecked = false

    init {
        KeepAlive.onTimeoutHook = { fgsType ->
            flightRecorder.log("service", "KEEPALIVE_TIMEOUT", "Android 15 FGS zaman aşımı (type=$fgsType)", "WARN")
        }
        initializeStartupState()
        observeInitialSelection()
        hydrateLocalMediaFromPrefs()
        bootstrapPlaylistOrderOnce()
        loadRecordings()
        refreshOrphanedCount()
        startForegroundAutoRefreshLoop()
        viewModelScope.launch {
            settings.collect { st ->
                playbackCoordinator.setBackgroundPlaybackEnabled(st.backgroundPlaybackEnabled)
                if (st.tvLastFocusKey.isNotBlank()) {
                    tvFocusMemory.seed(TvFocusMemoryStore.SCOPE_TV_CHANNELS, st.tvLastFocusKey)
                }
            }
        }
    }

    private fun initializeStartupState() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val allProfiles = db.profileDao().getAll()
                if (allProfiles.isEmpty()) {
                    db.profileDao().upsert(ProfileEntity(id = "default", name = "Ana Profil"))
                }
                val initialSettings = prefs.settingsFlow.first()
                val initialPlaylists = db.playlistDao().getAll()
                // Skip startup profile gate only when first-launch Welcome Wizard should show immediately
                if (!initialSettings.onboardingCompleted && initialPlaylists.isEmpty()) {
                    _startupProfileGateActive.value = false
                }
            } catch (ise: IllegalStateException) {
                // H3: Surface Room migration error gracefully without deleting user data
                android.util.Log.e("KizilkanDB", "DB_MIGRATION_FAILED: ${ise.message}", ise)
                runCatching {
                    flightRecorder.log("database", "DB_MIGRATION_FAILED", ise.message ?: "Veritabanı sürüm uyumsuzluğu", "ERROR")
                }
                _catalogState.update {
                    it.copy(dbMigrationError = ise.message ?: "Veritabanı sürüm uyumsuzluğu algılandı.")
                }
                _startupProfileGateActive.value = false
            } finally {
                _startupReady.value = true
            }
        }
    }

    fun setAppForeground(foreground: Boolean) {
        _isAppForeground.value = foreground
    }

    fun completeStartupProfileGate(profileId: String) {
        switchProfile(profileId)
        _startupProfileGateActive.value = false
        tryOpenLastChannelIfEligible()
    }

    fun signOutToProfileGate() {
        if (_isPlayerOpen.value) {
            closePlayer()
        }
        _catalogState.update { it.copy(sessionUnlockedCategories = emptySet()) }
        _startupProfileGateActive.value = true
    }

    private fun startForegroundAutoRefreshLoop() {
        viewModelScope.launch(Dispatchers.IO) {
            delay(15_000L)
            while (true) {
                try {
                    if (_isAppForeground.value && !_startupProfileGateActive.value && !_isPlayerOpen.value && refreshAllJob?.isActive != true) {
                        val st = prefs.settingsFlow.first()
                        val perMap = AutoRefreshIntervals.parsePerPlaylistMap(st.playlistAutoRefreshJson)
                        val globalMinutes = if (st.autoRefreshEnabled) {
                            if (st.autoRefreshIntervalMinutes > 0) st.autoRefreshIntervalMinutes
                            else st.autoRefreshIntervalHours.coerceIn(1, 168) * 60
                        } else {
                            AutoRefreshIntervals.MODE_OFF
                        }
                        val now = System.currentTimeMillis()
                        val candidates = db.playlistDao().getAll().filter { pl ->
                            pl.source != "m3u_file" && run {
                                val intervalMs = AutoRefreshIntervals.effectiveIntervalMs(
                                    playlistId = pl.id,
                                    globalEnabled = st.autoRefreshEnabled,
                                    globalIntervalMinutes = globalMinutes,
                                    perPlaylistMap = perMap
                                ) ?: 0L
                                intervalMs > 0L && (now - pl.lastUpdatedAt) >= intervalMs
                            }
                        }
                        if (candidates.isNotEmpty()) {
                            refreshSpecificPlaylistsSequentially(candidates)
                        }
                    }
                } catch (_: Throwable) {
                    // Best-effort foreground check
                }
                delay(60_000L)
            }
        }
    }

    private fun hydrateLocalMediaFromPrefs() {
        viewModelScope.launch(Dispatchers.IO) {
            if (localMediaHydrated) return@launch
            localMediaHydrated = true
            val st = prefs.settingsFlow.first()
            val stored = decodeLocalMediaEntries(st.localMediaJson)
            val storedFolders = LocalMediaScanner.decodeFolders(st.localMediaFoldersJson)
            if (stored.isEmpty() && storedFolders.isEmpty()) return@launch
            val resolver = getApplication<Application>().contentResolver
            val grantedUris = runCatching {
                resolver.persistedUriPermissions
                    .filter { it.isReadPermission }
                    .map { it.uri.toString() }
                    .toSet()
            }.getOrDefault(emptySet())

            val validFolders = storedFolders.filter { grantedUris.contains(it.treeUri.toString()) }
            val valid = mutableListOf<LocalMediaEntry>()
            val dropped = mutableListOf<LocalMediaEntry>()
            for (entry in stored) {
                val uriStr = entry.uri.toString()
                val ok = when {
                    entry.folderUri.isNotBlank() -> grantedUris.contains(entry.folderUri)
                    entry.uri.scheme.equals("content", ignoreCase = true) -> grantedUris.contains(uriStr)
                    entry.uri.scheme.equals("file", ignoreCase = true) -> entry.uri.path?.let { java.io.File(it).exists() } == true
                    else -> true
                }
                if (ok) valid.add(entry) else dropped.add(entry)
            }
            _catalogState.update { it.copy(localFiles = valid, localFolders = validFolders) }
            if (dropped.isNotEmpty()) {
                // H7: Hide revoked SAF URIs from UI without deleting persisted records from DataStore
                flightRecorder.log(
                    category = "local_media",
                    eventName = "LOCAL_MEDIA_PERMISSION_LOST",
                    message = "${dropped.size} yerel medya kaydının okuma izni geçici olarak bulunamadı (gizlendi)",
                    severity = "WARN"
                )
            }
        }
    }

    private fun bootstrapPlaylistOrderOnce() {
        viewModelScope.launch(Dispatchers.IO) {
            combine(playlists, settings) { list, st -> list to st }.collect { (list, st) ->
                if (orderBootstrapChecked || st.playlistOrderMigratedV1) {
                    orderBootstrapChecked = true
                    return@collect
                }
                if (list.isEmpty()) return@collect
                orderBootstrapChecked = true
                val allZeroOrDup = list.size > 1 && list.map { it.sortOrder }.distinct().size < list.size
                if (allZeroOrDup) {
                    list.forEachIndexed { idx, pl ->
                        db.playlistDao().updateSortOrder(pl.id, idx)
                    }
                    flightRecorder.log(
                        category = "playlists",
                        eventName = "PLAYLIST_ORDER_BOOTSTRAP",
                        message = "${list.size} liste için başlangıç sıra numaraları atandı (0..${list.size - 1})"
                    )
                }
                prefs.update { it.copy(playlistOrderMigratedV1 = true) }
            }
        }
    }

    private var startupLastChannelTriggered = false

    private fun observeInitialSelection() {
        viewModelScope.launch {
            combine(sortedPlaylists, settings) { list, st -> list to st }.collect { (list, st) ->
                val curActive = _catalogState.value.activePlaylistId
                val resolvedId = when {
                    curActive.isNotBlank() && list.any { it.id == curActive } -> curActive
                    st.activePlaylistId.isNotBlank() && list.any { it.id == st.activePlaylistId } -> st.activePlaylistId
                    list.isNotEmpty() -> list.first().id
                    else -> ""
                }
                if (resolvedId != curActive) {
                    _catalogState.update { it.copy(activePlaylistId = resolvedId, selectedCategory = "") }
                    if (resolvedId.isNotBlank()) {
                        loadCategoriesAndItems(resolvedId, _catalogState.value.selectedSection, "")
                    } else {
                        _catalogState.update { it.copy(categories = emptyList(), items = emptyList()) }
                    }
                }
                if (!_startupProfileGateActive.value && list.isNotEmpty()) {
                    tryOpenLastChannelIfEligible()
                }
            }
        }
    }

    /**
     * S4: Only auto-opens the last channel AFTER the startup profile gate has been completed
     * (so locked profile PIN is never bypassed).
     */
    private fun tryOpenLastChannelIfEligible() {
        if (startupLastChannelTriggered || _startupProfileGateActive.value) return
        val st = settings.value
        val list = sortedPlaylists.value
        if (!st.openLastChannelOnStart || st.lastChannelPlaylistId.isBlank() || st.lastChannelItemId.isBlank() || list.isEmpty()) {
            return
        }
        startupLastChannelTriggered = true
        viewModelScope.launch(Dispatchers.IO) {
            val lastItem = db.mediaItemDao().getItem(st.lastChannelPlaylistId, st.lastChannelKind, st.lastChannelItemId)
            if (lastItem != null) {
                launch(Dispatchers.Main) { playMediaItem(lastItem) }
            }
        }
    }

    fun selectSection(section: AppSection) {
        _catalogState.update { it.copy(selectedSection = section, selectedCategory = "") }
        val plId = _catalogState.value.activePlaylistId
        if (plId.isNotBlank() && (section == AppSection.LIVE || section == AppSection.VOD || section == AppSection.SERIES || section == AppSection.EPG)) {
            loadCategoriesAndItems(plId, section, "")
        }
    }

    fun selectPlaylist(playlistId: String) {
        _catalogState.update { it.copy(activePlaylistId = playlistId, selectedCategory = "") }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            prefs.update { st ->
                val meta = PlaylistSorting.decodeLocalMeta(st.playlistLocalMetaJson).toMutableMap()
                val prev = meta[playlistId] ?: PlaylistLocalMeta(addedAt = now, lastUsedAt = now)
                meta[playlistId] = prev.copy(lastUsedAt = now)
                st.copy(
                    activePlaylistId = playlistId,
                    playlistLocalMetaJson = PlaylistSorting.encodeLocalMeta(meta)
                )
            }
        }
        loadCategoriesAndItems(playlistId, _catalogState.value.selectedSection, "")
    }

    private fun recordPlaylistAddedAt(playlistId: String) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            prefs.update { st ->
                val meta = PlaylistSorting.decodeLocalMeta(st.playlistLocalMetaJson).toMutableMap()
                if (!meta.containsKey(playlistId)) {
                    meta[playlistId] = PlaylistLocalMeta(addedAt = now, lastUsedAt = now)
                }
                st.copy(playlistLocalMetaJson = PlaylistSorting.encodeLocalMeta(meta))
            }
        }
    }

    // --- Saved Playlists Sorting, Pinning, and Manual Reordering (L4, L6, L7) ---

    fun setPlaylistSortMode(mode: PlaylistSortMode) {
        viewModelScope.launch {
            val pinnedFirst = settings.value.playlistPinnedFirst
            prefs.update { it.copy(playlistSortMode = mode.key) }
            flightRecorder.log(
                "playlists",
                "PLAYLIST_SORT_CHANGED",
                "Liste sıralaması değiştirildi (${mode.label})",
                details = mapOf("mode" to mode.key, "pinnedFirst" to pinnedFirst)
            )
        }
    }

    fun setPlaylistPinnedFirst(enabled: Boolean) {
        viewModelScope.launch {
            val modeKey = settings.value.playlistSortMode
            prefs.update { it.copy(playlistPinnedFirst = enabled) }
            flightRecorder.log(
                "playlists",
                "PLAYLIST_SORT_CHANGED",
                "Sabitlenenler üstte ayarı: $enabled",
                details = mapOf("mode" to modeKey, "pinnedFirst" to enabled)
            )
        }
    }

    fun togglePlaylistPinned(playlistId: String) {
        viewModelScope.launch {
            var nowPinned = false
            prefs.update { st ->
                val next = st.playlistPinnedIds.toMutableSet()
                nowPinned = if (next.contains(playlistId)) {
                    next.remove(playlistId); false
                } else {
                    next.add(playlistId); true
                }
                st.copy(playlistPinnedIds = next)
            }
            flightRecorder.log(
                "playlists",
                "PLAYLIST_PIN_TOGGLED",
                if (nowPinned) "Liste sabitlendi" else "Liste sabitlemesi kaldırıldı",
                details = mapOf("pinned" to nowPinned)
            )
        }
    }

    fun saveManualPlaylistOrder(orderedIds: List<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            db.withTransaction {
                orderedIds.forEachIndexed { idx, id ->
                    db.playlistDao().updateSortOrder(id, idx)
                }
            }
            prefs.update { it.copy(playlistSortMode = PlaylistSortMode.MANUAL.key) }
            flightRecorder.log(
                "playlists",
                "PLAYLIST_ORDER_SAVED",
                "Özel liste sırası kaydedildi (${orderedIds.size} liste)",
                details = mapOf("count" to orderedIds.size)
            )
        }
    }

    fun movePlaylist(playlistId: String, delta: Int) {
        val current = sortedPlaylists.value
        val idx = current.indexOfFirst { it.id == playlistId }
        if (idx < 0) return
        val target = (idx + delta).coerceIn(0, current.lastIndex)
        if (target == idx) return
        val ids = current.map { it.id }.toMutableList()
        val moved = ids.removeAt(idx)
        ids.add(target, moved)
        saveManualPlaylistOrder(ids)
    }

    fun movePlaylistToTop(playlistId: String) {
        val current = sortedPlaylists.value
        val idx = current.indexOfFirst { it.id == playlistId }
        if (idx <= 0) return
        val ids = current.map { it.id }.toMutableList()
        val moved = ids.removeAt(idx)
        ids.add(0, moved)
        saveManualPlaylistOrder(ids)
    }

    fun movePlaylistToBottom(playlistId: String) {
        val current = sortedPlaylists.value
        val idx = current.indexOfFirst { it.id == playlistId }
        if (idx < 0 || idx >= current.lastIndex) return
        val ids = current.map { it.id }.toMutableList()
        val moved = ids.removeAt(idx)
        ids.add(moved)
        saveManualPlaylistOrder(ids)
    }

    fun selectCategory(categoryName: String) {
        val st = settings.value
        val unlocked = _catalogState.value.sessionUnlockedCategories
        if (categoryName.isNotBlank() &&
            !categoryName.startsWith(CUSTOM_GROUP_PREFIX) &&
            ParentalPolicy.isCategoryExplicitlyLocked(categoryName, st.parentalLockedCategories) &&
            !ParentalPolicy.isCategoryUnlockedInSession(categoryName, unlocked)
        ) {
            if (st.parentalPinHash.isNotBlank()) {
                _catalogState.update {
                    it.copy(pendingPinAction = { unlockLockedCategoryForSession(categoryName) })
                }
                return
            } else {
                unlockLockedCategoryForSession(categoryName)
                return
            }
        }
        val plId = _catalogState.value.activePlaylistId
        _catalogState.update { it.copy(selectedCategory = categoryName) }
        if (plId.isNotBlank()) {
            loadItemsOnly(plId, kindForSection(_catalogState.value.selectedSection), categoryName)
        }
    }

    fun unlockLockedCategoryForSession(categoryName: String) {
        _catalogState.update { it.copy(sessionUnlockedCategories = it.sessionUnlockedCategories + categoryName, selectedCategory = categoryName) }
        val plId = _catalogState.value.activePlaylistId
        if (plId.isNotBlank()) {
            loadItemsOnly(plId, kindForSection(_catalogState.value.selectedSection), categoryName)
        }
    }

    private fun kindForSection(section: AppSection): String = when (section) {
        AppSection.VOD -> "vod"
        AppSection.SERIES -> "series"
        else -> "live"
    }

    private fun loadCategoriesAndItems(playlistId: String, section: AppSection, categoryName: String) {
        val kind = kindForSection(section)
        val profileId = settings.value.activeProfileId
        viewModelScope.launch(Dispatchers.IO) {
            _catalogState.update { it.copy(isLoadingItems = true) }
            val overrides = db.channelOverrideDao().getForPlaylist(profileId, playlistId)
            val hiddenCats = overrides.filter { it.targetType == "category" && it.isHidden }.map { it.targetKey }.toSet()
            val hiddenItems = overrides.filter { it.targetType == "item" && it.isHidden }.map { it.targetKey }.toSet()
            val renamedItems = overrides.filter { it.targetType == "item" && it.customName.isNotBlank() }.associate { it.targetKey to it.customName }

            val cats = db.mediaItemDao().getCategories(playlistId, kind)
            val allPlaylistCategories = runCatching { db.mediaItemDao().getAllCategoryNames(playlistId) }.getOrDefault(emptyList())
            val st = settings.value
            val unlocked = _catalogState.value.sessionUnlockedCategories
            val visibleCats = cats
                .filterNot { hiddenCats.contains(it.categoryName) }
                .filterNot { cat ->
                    // Keep explicitly locked categories visible (with lock badge) unless hidden by standalone +18 or keyword policy
                    val explicitLocked = ParentalPolicy.isCategoryExplicitlyLocked(cat.categoryName, st.parentalLockedCategories)
                    if (explicitLocked && !st.hideAdultEnabled) {
                        false
                    } else {
                        isCategoryParentallyBlocked(cat.categoryName, st, unlocked)
                    }
                }
            val items = if (categoryName.isBlank()) {
                db.mediaItemDao().getItems(playlistId, kind, limit = 500)
            } else {
                db.mediaItemDao().getItemsByCategory(playlistId, kind, categoryName, limit = 500)
            }
            val visibleItems = items
                .filterNot { hiddenCats.contains(it.categoryName) || hiddenItems.contains("${it.kind}:${it.itemId}") }
                .filterNot { isItemParentallyBlocked(it.name, it.categoryName, st, unlocked) }
                .map { item -> renamedItems["${item.kind}:${item.itemId}"]?.let { custom -> item.copy(name = custom) } ?: item }
            val nowNext = if (kind == "live") {
                catalogRepo.epgRepository.getNowNextMap(playlistId, visibleItems.take(150).map { it.epgChannelId.ifBlank { it.itemId } })
            } else emptyMap()

            _catalogState.update {
                it.copy(
                    categories = visibleCats,
                    items = visibleItems,
                    nowNextMap = nowNext,
                    availableParentalCategories = allPlaylistCategories,
                    isLoadingItems = false
                )
            }
        }
    }

    private fun loadItemsOnly(playlistId: String, kind: String, categoryName: String) {
        val profileId = settings.value.activeProfileId
        viewModelScope.launch(Dispatchers.IO) {
            _catalogState.update { it.copy(isLoadingItems = true) }
            val overrides = db.channelOverrideDao().getForPlaylist(profileId, playlistId)
            val hiddenCats = overrides.filter { it.targetType == "category" && it.isHidden }.map { it.targetKey }.toSet()
            val hiddenItems = overrides.filter { it.targetType == "item" && it.isHidden }.map { it.targetKey }.toSet()
            val renamedItems = overrides.filter { it.targetType == "item" && it.customName.isNotBlank() }.associate { it.targetKey to it.customName }

            val st = settings.value
            val unlocked = _catalogState.value.sessionUnlockedCategories
            val items = when {
                categoryName.startsWith(CUSTOM_GROUP_PREFIX) -> {
                    val gid = categoryName.removePrefix(CUSTOM_GROUP_PREFIX)
                    val members = db.customGroupDao().getMembershipsForGroup(gid)
                    members.mapNotNull { m -> db.mediaItemDao().getItem(m.playlistId, m.kind, m.itemId) }
                }
                categoryName.isBlank() -> db.mediaItemDao().getItems(playlistId, kind, limit = 500)
                else -> db.mediaItemDao().getItemsByCategory(playlistId, kind, categoryName, limit = 500)
            }
            val visibleItems = items
                .filterNot { hiddenCats.contains(it.categoryName) || hiddenItems.contains("${it.kind}:${it.itemId}") }
                .filterNot { isItemParentallyBlocked(it.name, it.categoryName, st, unlocked) }
                .map { item -> renamedItems["${item.kind}:${item.itemId}"]?.let { custom -> item.copy(name = custom) } ?: item }
            val nowNext = if (kind == "live") {
                catalogRepo.epgRepository.getNowNextMap(playlistId, visibleItems.take(150).map { it.epgChannelId.ifBlank { it.itemId } })
            } else emptyMap()
            _catalogState.update {
                it.copy(items = visibleItems, nowNextMap = nowNext, isLoadingItems = false)
            }
        }
    }

    fun openSearch() {
        _catalogState.update { it.copy(isSearchOpen = true, searchQuery = "", searchResults = emptyList()) }
    }

    fun closeSearch() {
        _catalogState.update { it.copy(isSearchOpen = false, searchQuery = "", searchResults = emptyList()) }
    }

    fun updateSearchQuery(query: String) {
        _catalogState.update { it.copy(searchQuery = query) }
        val normalized = SearchNormalizer.normalize(query)
        if (normalized.length < 2) {
            _catalogState.update { it.copy(searchResults = emptyList()) }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val st = settings.value
            val unlocked = _catalogState.value.sessionUnlockedCategories
            val hits = db.mediaItemDao().globalSearch(normalized, limit = 150)
                .filterNot { isItemParentallyBlocked(it.name, it.categoryName, st, unlocked) }
            _catalogState.update { it.copy(searchResults = hits) }
        }
    }

    // --- Playback & Zapping ---

    fun playMediaItem(item: MediaItemEntity, bypassParental: Boolean = false) {
        val st = settings.value
        val unlocked = _catalogState.value.sessionUnlockedCategories
        if (!bypassParental && isItemParentallyBlocked(item.name, item.categoryName, st, unlocked)) {
            _catalogState.update {
                it.copy(pendingPinAction = { playMediaItem(item, bypassParental = true) })
            }
            return
        }

        if (item.kind == "series") {
            openMediaDetail(item)
            return
        }

        viewModelScope.launch {
            val playlist = db.playlistDao().getById(item.playlistId)
            val playlistHeaders = playlist?.let { HttpClients.parseHeadersMap(it.customHeadersJson) }.orEmpty()
            val itemHeaders = HttpClients.parseHeadersMap(item.customHeadersJson)
            val mergedHeaders = playlistHeaders + itemHeaders
            val backups = playlist?.let { HttpClients.parseStringList(it.backupHostsJson) }.orEmpty()
            val lib = db.libraryStateDao().getById(libraryKey(item.playlistId, item.kind, item.itemId))
            val resumeMs = if (item.kind != "live" && lib != null && lib.positionSec > 5 && !lib.isWatched) {
                lib.positionSec * 1000L
            } else 0L

            val epgNow = _catalogState.value.nowNextMap[item.epgChannelId.ifBlank { item.itemId }]?.now?.title.orEmpty()
            val req = PlaybackRequest(
                playlistId = item.playlistId,
                kind = item.kind,
                itemId = item.itemId,
                title = item.name,
                subtitle = epgNow.ifBlank { item.categoryName },
                logoUrl = item.logoUrl,
                streamUrl = item.streamUrl,
                streamCmd = item.streamCmd,
                headers = mergedHeaders,
                isLive = item.kind == "live",
                resumePositionMs = resumeMs,
                backupHosts = backups,
                playlist = playlist
            )
            launchPlayback(req, item.categoryName)
        }
    }

    fun playSeriesEpisode(seriesItem: MediaItemEntity, episode: SeriesEpisode) {
        viewModelScope.launch {
            val playlist = db.playlistDao().getById(seriesItem.playlistId)
            val headers = playlist?.let { HttpClients.parseHeadersMap(it.customHeadersJson) }.orEmpty()
            val backups = playlist?.let { HttpClients.parseStringList(it.backupHostsJson) }.orEmpty()
            val req = PlaybackRequest(
                playlistId = seriesItem.playlistId,
                kind = "series",
                itemId = "${seriesItem.itemId}_ep_${episode.id}",
                title = "${seriesItem.name} • S${episode.seasonNumber}B${episode.episodeNumber}",
                subtitle = episode.title,
                logoUrl = seriesItem.logoUrl,
                streamUrl = episode.streamUrl,
                headers = headers,
                isLive = false,
                backupHosts = backups,
                playlist = playlist
            )
            launchPlayback(req, seriesItem.categoryName)
            // Record last episode on series library row
            val key = libraryKey(seriesItem.playlistId, "series", seriesItem.itemId)
            val existing = db.libraryStateDao().getById(key)
            db.libraryStateDao().upsert(
                (existing ?: LibraryStateEntity(
                    id = key,
                    profileId = settings.value.activeProfileId,
                    playlistId = seriesItem.playlistId,
                    kind = "series",
                    itemId = seriesItem.itemId,
                    itemName = seriesItem.name,
                    itemLogo = seriesItem.logoUrl,
                    categoryName = seriesItem.categoryName
                )).copy(
                    lastWatchedAt = System.currentTimeMillis(),
                    lastEpisodeId = episode.id,
                    lastSeasonNum = episode.seasonNumber,
                    lastEpisodeNum = episode.episodeNumber
                )
            )
        }
    }

    fun playCatchupProgram(channel: MediaItemEntity, program: EpgProgramEntity) {
        viewModelScope.launch {
            val playlist = db.playlistDao().getById(channel.playlistId) ?: return@launch
            val durationMin = (((program.endEpochMs - program.startEpochMs) / 60_000L).toInt()).coerceAtLeast(15)
            val url = if (playlist.source == "xtream") {
                XtreamClient.buildCatchupUrl(playlist, channel.itemId, program.startEpochMs, durationMin)
            } else {
                channel.streamUrl
            }
            val headers = HttpClients.parseHeadersMap(playlist.customHeadersJson)
            val req = PlaybackRequest(
                playlistId = channel.playlistId,
                kind = "catchup",
                itemId = "${channel.itemId}_${program.startEpochMs}",
                title = "${channel.name} (Arşiv)",
                subtitle = program.title,
                logoUrl = channel.logoUrl,
                streamUrl = url,
                headers = headers,
                isLive = false,
                playlist = playlist
            )
            launchPlayback(req, channel.categoryName)
        }
    }

    fun playLocalMedia(entry: LocalMediaEntry) {
        val req = PlaybackRequest(
            playlistId = "local",
            kind = "local",
            itemId = entry.uri.toString(),
            title = entry.name,
            subtitle = "Yerel Dosya",
            streamUrl = entry.uri.toString(),
            isLive = false,
            localUri = entry.uri,
            localMimeType = entry.mimeType
        )
        launchPlayback(req, "Yerel Medya")
    }

    fun playFromLibraryState(state: LibraryStateEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val item = db.mediaItemDao().getItem(state.playlistId, state.kind, state.itemId)
            if (item != null) {
                launch(Dispatchers.Main) { playMediaItem(item) }
            } else {
                showToast("Bu içerik güncel listede bulunamadı.")
            }
        }
    }

    private fun launchPlayback(req: PlaybackRequest, categoryName: String) {
        recordActiveWatchStat()
        if (req.isLive) {
            if (currentLiveRequest != null && currentLiveRequest?.itemId != req.itemId) {
                previousLiveRequest = currentLiveRequest
            }
            currentLiveRequest = req
        }
        playbackStartedAtMs = System.currentTimeMillis()
        playbackActiveCategory = categoryName
        _isPlayerOpen.value = true
        val st = settings.value
        playbackCoordinator.play(
            request = req,
            bufferProfile = st.bufferProfile,
            preferredEngine = st.preferredEngine,
            timeshiftMode = st.timeshiftMode,
            fineBufferDelaySec = st.fineBufferDelaySec
        )

        if (req.playlistId != "local") {
            viewModelScope.launch(Dispatchers.IO) {
                val key = libraryKey(req.playlistId, req.kind, req.itemId)
                val existing = db.libraryStateDao().getById(key)
                db.libraryStateDao().upsert(
                    (existing ?: LibraryStateEntity(
                        id = key,
                        profileId = st.activeProfileId,
                        playlistId = req.playlistId,
                        kind = req.kind,
                        itemId = req.itemId,
                        itemName = req.title,
                        itemLogo = req.logoUrl,
                        categoryName = categoryName
                    )).copy(lastWatchedAt = System.currentTimeMillis())
                )
                if (req.isLive) {
                    prefs.update {
                        it.copy(
                            lastChannelPlaylistId = req.playlistId,
                            lastChannelKind = req.kind,
                            lastChannelItemId = req.itemId
                        )
                    }
                }
            }
        }
    }

    fun closePlayer() {
        recordActiveWatchStat()
        persistCurrentWatchProgress()
        playbackCoordinator.stopAndClose()
        _isPlayerOpen.value = false
        tvFocusMemory.requestRestore(source = "player_close")
    }

    private fun recordActiveWatchStat() {
        val req = playbackState.value.request ?: return
        if (playbackStartedAtMs <= 0L) return
        val elapsedSec = ((System.currentTimeMillis() - playbackStartedAtMs) / 1000L).coerceAtLeast(0L)
        playbackStartedAtMs = 0L
        if (elapsedSec < 5L) return
        val profileId = settings.value.activeProfileId
        val cat = playbackActiveCategory.ifBlank { req.subtitle }
        val statId = "$profileId|${req.playlistId}|${req.kind}|${req.itemId}"
        viewModelScope.launch(Dispatchers.IO) {
            val existing = db.watchStatDao().getById(statId)
            db.watchStatDao().upsert(
                WatchStatEntity(
                    id = statId,
                    profileId = profileId,
                    playlistId = req.playlistId,
                    kind = req.kind,
                    itemId = req.itemId,
                    itemName = req.title,
                    categoryName = cat,
                    totalWatchSec = (existing?.totalWatchSec ?: 0L) + elapsedSec,
                    playCount = (existing?.playCount ?: 0) + 1,
                    lastPlayedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun zapChannel(delta: Int) {
        val list = _catalogState.value.items.filter { it.kind == "live" }
        if (list.isEmpty()) return
        val curId = playbackState.value.request?.itemId
        val idx = list.indexOfFirst { it.itemId == curId }
        val nextIdx = if (idx < 0) 0 else (idx + delta + list.size) % list.size
        playMediaItem(list[nextIdx])
    }

    fun zapLastChannel() {
        val prev = previousLiveRequest ?: return
        launchPlayback(prev, prev.subtitle)
    }

    fun onRemoteDigit(digit: Int) {
        val next = (_catalogState.value.digitBuffer + digit.toString()).take(4)
        _catalogState.update { it.copy(digitBuffer = next) }
        digitClearJob?.cancel()
        digitClearJob = viewModelScope.launch {
            delay(1400L)
            val num = _catalogState.value.digitBuffer.toIntOrNull()
            _catalogState.update { it.copy(digitBuffer = "") }
            if (num != null && num > 0) {
                val live = _catalogState.value.items.filter { it.kind == "live" }
                val target = live.getOrNull(num - 1)
                if (target != null) playMediaItem(target)
                else showToast("Kanal #$num bulunamadı")
            }
        }
    }

    private fun persistCurrentWatchProgress() {
        val st = playbackState.value
        val req = st.request ?: return
        if (req.isLive || req.playlistId == "local") return
        val posSec = st.positionMs / 1000L
        val durSec = st.durationMs / 1000L
        if (posSec <= 3L) return
        val watched = durSec > 60 && posSec.toFloat() / durSec.toFloat() >= 0.90f
        viewModelScope.launch(Dispatchers.IO) {
            val key = libraryKey(req.playlistId, req.kind, req.itemId)
            val existing = db.libraryStateDao().getById(key)
            db.libraryStateDao().upsert(
                (existing ?: LibraryStateEntity(
                    id = key,
                    profileId = settings.value.activeProfileId,
                    playlistId = req.playlistId,
                    kind = req.kind,
                    itemId = req.itemId,
                    itemName = req.title,
                    itemLogo = req.logoUrl
                )).copy(
                    positionSec = posSec,
                    durationSec = durSec,
                    isWatched = watched || (existing?.isWatched == true),
                    lastWatchedAt = System.currentTimeMillis()
                )
            )
        }
    }

    // --- Favorites & Detail ---

    fun toggleFavorite(item: MediaItemEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val key = libraryKey(item.playlistId, item.kind, item.itemId)
            val existing = db.libraryStateDao().getById(key)
            val nextFav = !(existing?.isFavorite ?: false)
            db.libraryStateDao().upsert(
                (existing ?: LibraryStateEntity(
                    id = key,
                    profileId = settings.value.activeProfileId,
                    playlistId = item.playlistId,
                    kind = item.kind,
                    itemId = item.itemId,
                    itemName = item.name,
                    itemLogo = item.logoUrl,
                    categoryName = item.categoryName
                )).copy(isFavorite = nextFav)
            )
            showToast(if (nextFav) "Favorilere eklendi" else "Favorilerden çıkarıldı")
        }
    }

    fun openMediaDetail(item: MediaItemEntity) {
        _catalogState.update { it.copy(detailItem = item, seriesDetail = null, vodDetail = null, isLoadingDetail = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val playlist = db.playlistDao().getById(item.playlistId)
            if (playlist != null && playlist.source == "xtream") {
                if (item.kind == "series") {
                    val detail = runCatching { XtreamClient.fetchSeriesDetail(playlist, item.itemId) }.getOrNull()
                    _catalogState.update { it.copy(seriesDetail = detail, isLoadingDetail = false) }
                } else {
                    val detail = runCatching { XtreamClient.fetchVodDetail(playlist, item.itemId) }.getOrNull()
                    _catalogState.update { it.copy(vodDetail = detail, isLoadingDetail = false) }
                }
            } else {
                _catalogState.update { it.copy(isLoadingDetail = false) }
            }
        }
    }

    fun closeMediaDetail() {
        _catalogState.update { it.copy(detailItem = null, seriesDetail = null, vodDetail = null) }
    }

    // --- Playlist Import / Refresh / Delete (Isolated per-job concurrency + KeepAlive H5a) ---

    private fun launchTrackedImport(
        jobKey: String,
        keepAliveLabel: String,
        useKeepAlive: Boolean = true,
        block: suspend CoroutineScope.() -> Unit
    ) {
        // Only cancel a prior job for the exact same playlist/target key — never kill unrelated imports or MAG enrichment!
        activeImportJobs[jobKey]?.cancel()
        val job = viewModelScope.launch {
            val keepAliveToken = if (useKeepAlive) KeepAlive.acquire(getApplication(), keepAliveLabel) else null
            _catalogState.update { it.copy(isImporting = true) }
            try {
                block()
            } finally {
                keepAliveToken?.let { KeepAlive.release(it) }
                activeImportJobs.remove(jobKey)
                if (activeImportJobs.isEmpty()) {
                    _catalogState.update { it.copy(isImporting = false, importProgress = null) }
                }
            }
        }
        activeImportJobs[jobKey] = job
    }

    private fun launchStalkerEnrichment(playlistId: String, session: StalkerSession) {
        stalkerEnrichJobs[playlistId]?.cancel()
        val job = viewModelScope.launch(Dispatchers.IO) {
            val keepAliveToken = KeepAlive.acquire(getApplication(), "MAG film/dizi kataloğu yükleniyor…")
            try {
                catalogRepo.enrichStalkerVodAndSeries(playlistId, session)
            } finally {
                KeepAlive.release(keepAliveToken)
                stalkerEnrichJobs.remove(playlistId)
            }
        }
        stalkerEnrichJobs[playlistId] = job
    }

    fun confirmPendingDuplicateAppendDns() {
        val pending = _catalogState.value.pendingDuplicateAdd ?: return
        _catalogState.update { it.copy(pendingDuplicateAdd = null) }
        pending.onAppendBackupDns()
    }

    fun confirmPendingDuplicateAddSeparately() {
        val pending = _catalogState.value.pendingDuplicateAdd ?: return
        _catalogState.update { it.copy(pendingDuplicateAdd = null) }
        pending.onAddSeparately()
    }

    fun dismissPendingDuplicateAdd() {
        _catalogState.update { it.copy(pendingDuplicateAdd = null) }
    }

    fun addOrRefreshXtream(
        existingId: String? = null,
        name: String,
        host: String,
        username: String,
        password: String,
        backupHosts: List<String>,
        customHeaders: Map<String, String>,
        epgUrl: String,
        bypassDuplicateCheck: Boolean = false,
        onComplete: () -> Unit = {}
    ) {
        if (existingId == null && !bypassDuplicateCheck) {
            viewModelScope.launch(Dispatchers.IO) {
                val dup = mergeManager.findDuplicateCandidateForAdd("xtream", host, username, password, "")
                if (dup != null) {
                    _catalogState.update {
                        it.copy(
                            pendingDuplicateAdd = PendingDuplicateAdd(
                                existingPlaylist = dup,
                                newHost = host,
                                source = "xtream",
                                onAppendBackupDns = {
                                    viewModelScope.launch(Dispatchers.IO) {
                                        val updated = mergeManager.appendBackupDnsToExisting(dup.id, host)
                                        selectPlaylist(updated.id)
                                        showToast("Yedek DNS mevcut hesaba (${updated.name}) eklendi.")
                                        launch(Dispatchers.Main) { onComplete() }
                                    }
                                },
                                onAddSeparately = {
                                    addOrRefreshXtream(null, name, host, username, password, backupHosts, customHeaders, epgUrl, bypassDuplicateCheck = true, onComplete = onComplete)
                                }
                            )
                        )
                    }
                    return@launch
                }
                launch(Dispatchers.Main) {
                    addOrRefreshXtream(null, name, host, username, password, backupHosts, customHeaders, epgUrl, bypassDuplicateCheck = true, onComplete = onComplete)
                }
            }
            return
        }

        val key = existingId ?: "xtream_${UUID.randomUUID().toString().take(8)}"
        launchTrackedImport(key, "Xtream listesi yükleniyor: ${name.ifBlank { host }}") {
            _catalogState.update { it.copy(importProgress = ImportProgress("Bağlanılıyor…", 0, 1, 0)) }
            runCatching {
                val pl = catalogRepo.addOrRefreshXtream(
                    existingId = existingId,
                    name = name,
                    host = host,
                    username = username,
                    password = password,
                    backupHosts = backupHosts,
                    customHeaders = customHeaders,
                    epgUrl = epgUrl,
                    onProgress = { p -> _catalogState.update { it.copy(importProgress = p) } }
                )
                if (existingId == null) recordPlaylistAddedAt(pl.id)
                selectPlaylist(pl.id)
                showToast("${pl.name}: ${pl.liveCount} canlı, ${pl.vodCount} film, ${pl.seriesCount} dizi yüklendi")
                onComplete()
            }.onFailure { t ->
                showToast("Xtream hatası: ${t.message}")
            }
        }
    }

    fun addOrRefreshM3uUrl(
        existingId: String? = null,
        name: String,
        url: String,
        backupHosts: List<String>,
        customHeaders: Map<String, String>,
        epgUrl: String,
        onComplete: () -> Unit = {}
    ) {
        val key = existingId ?: "m3u_${UUID.randomUUID().toString().take(8)}"
        launchTrackedImport(key, "M3U listesi indiriliyor: ${name.ifBlank { "M3U" }}") {
            _catalogState.update { it.copy(importProgress = ImportProgress("M3U bağlanıyor…", 0, 2, 0)) }
            runCatching {
                val pl = catalogRepo.addOrRefreshM3uUrl(
                    existingId = existingId,
                    name = name,
                    url = url,
                    backupHosts = backupHosts,
                    customHeaders = customHeaders,
                    epgUrl = epgUrl,
                    onProgress = { p -> _catalogState.update { it.copy(importProgress = p) } }
                )
                if (existingId == null) recordPlaylistAddedAt(pl.id)
                selectPlaylist(pl.id)
                showToast("${pl.name}: ${pl.liveCount + pl.vodCount + pl.seriesCount} öğe yüklendi")
                onComplete()
            }.onFailure { t ->
                showToast("M3U hatası: ${t.message}")
            }
        }
    }

    fun importM3uSafFile(name: String, uri: Uri, onComplete: () -> Unit = {}) {
        val key = "m3u_file_${UUID.randomUUID().toString().take(8)}"
        launchTrackedImport(key, "Yerel M3U dosyası okunuyor…") {
            _catalogState.update { it.copy(importProgress = ImportProgress("Dosya okunuyor…", 0, 5, 0)) }
            runCatching {
                val pl = catalogRepo.importM3uFile(name, uri) { p ->
                    _catalogState.update { it.copy(importProgress = p) }
                }
                recordPlaylistAddedAt(pl.id)
                selectPlaylist(pl.id)
                showToast("${pl.name} dosyası eklendi (${pl.liveCount + pl.vodCount + pl.seriesCount} öğe)")
                onComplete()
            }.onFailure { t ->
                showToast("Dosya okunamadı: ${t.message}")
            }
        }
    }

    fun addOrRefreshStalker(
        existingId: String? = null,
        name: String,
        portal: String,
        mac: String,
        profile: String,
        backupPortals: List<String>,
        discoveryScope: MagDiscoveryScope = MagDiscoveryScope.FALLBACK,
        bypassDuplicateCheck: Boolean = false,
        onComplete: () -> Unit = {}
    ) {
        if (existingId == null && !bypassDuplicateCheck) {
            viewModelScope.launch(Dispatchers.IO) {
                val dup = mergeManager.findDuplicateCandidateForAdd("stalker", portal, "", "", mac)
                if (dup != null) {
                    _catalogState.update {
                        it.copy(
                            pendingDuplicateAdd = PendingDuplicateAdd(
                                existingPlaylist = dup,
                                newHost = portal,
                                source = "stalker",
                                onAppendBackupDns = {
                                    viewModelScope.launch(Dispatchers.IO) {
                                        val updated = mergeManager.appendBackupDnsToExisting(dup.id, portal)
                                        selectPlaylist(updated.id)
                                        showToast("Yedek portal mevcut MAG hesabına (${updated.name}) eklendi.")
                                        launch(Dispatchers.Main) { onComplete() }
                                    }
                                },
                                onAddSeparately = {
                                    addOrRefreshStalker(null, name, portal, mac, profile, backupPortals, discoveryScope, bypassDuplicateCheck = true, onComplete = onComplete)
                                }
                            )
                        )
                    }
                    return@launch
                }
                launch(Dispatchers.Main) {
                    addOrRefreshStalker(null, name, portal, mac, profile, backupPortals, discoveryScope, bypassDuplicateCheck = true, onComplete = onComplete)
                }
            }
            return
        }

        val key = existingId ?: "mag_${UUID.randomUUID().toString().take(8)}"
        launchTrackedImport(key, "MAG Portal yükleniyor: ${name.ifBlank { mac }}") {
            _catalogState.update { it.copy(importProgress = ImportProgress("MAG Portal keşfi başlatılıyor…", 0, 3, 0)) }
            runCatching {
                val (pl, session) = catalogRepo.addOrRefreshStalkerLiveFirst(
                    existingId = existingId,
                    name = name,
                    portal = portal,
                    mac = mac,
                    profile = profile,
                    backupPortals = backupPortals,
                    discoveryScope = discoveryScope,
                    onProgress = { p -> _catalogState.update { it.copy(importProgress = p) } }
                )
                if (existingId == null) recordPlaylistAddedAt(pl.id)
                selectPlaylist(pl.id)
                showToast("${pl.name}: ${pl.liveCount} canlı kanal hazır! Film/Dizi arka planda yükleniyor…")
                onComplete()
                launchStalkerEnrichment(pl.id, session)
            }.onFailure { t ->
                showToast("MAG Portal hatası: ${t.message}")
            }
        }
    }

    fun cancelActiveImport() {
        activeImportJobs.values.forEach { it.cancel() }
        activeImportJobs.clear()
        _catalogState.update { it.copy(isImporting = false, importProgress = null) }
        showToast("İçe aktarma iptal edildi; mevcut katalog korundu.")
    }

    fun refreshActivePlaylist() {
        val pl = playlists.value.firstOrNull { it.id == _catalogState.value.activePlaylistId } ?: return
        refreshPlaylist(pl)
    }

    fun refreshPlaylist(pl: PlaylistEntity) {
        val backups = HttpClients.parseStringList(pl.backupHostsJson)
        val headers = HttpClients.parseHeadersMap(pl.customHeadersJson)
        when (pl.source) {
            "xtream" -> addOrRefreshXtream(pl.id, pl.name, pl.url, pl.username, pl.password, backups, headers, pl.epgUrl, bypassDuplicateCheck = true)
            "m3u_url" -> addOrRefreshM3uUrl(pl.id, pl.name, pl.url, backups, headers, pl.epgUrl)
            "stalker" -> addOrRefreshStalker(pl.id, pl.name, pl.stalkerPortal, pl.stalkerMac, pl.stalkerProfile, backups, bypassDuplicateCheck = true)
            else -> showToast("Yerel dosya listeleri yeniden seçilerek güncellenir.")
        }
    }

    /**
     * A3: Sequentially refreshes every remote playlist (Xtream / M3U URL / MAG) with KeepAlive protection.
     */
    fun refreshAllPlaylists() {
        if (refreshAllJob?.isActive == true) {
            showToast("Tüm listeler zaten güncelleniyor…")
            return
        }
        refreshAllJob = viewModelScope.launch(Dispatchers.IO) {
            val targets = db.playlistDao().getAll().filter { it.source != "m3u_file" }
            if (targets.isEmpty()) {
                showToast("Güncellenecek çevrimiçi liste bulunamadı.")
                return@launch
            }
            refreshSpecificPlaylistsSequentially(targets, showSummaryToast = true)
        }
    }

    private suspend fun refreshSpecificPlaylistsSequentially(
        targets: List<PlaylistEntity>,
        showSummaryToast: Boolean = false
    ) {
        val keepAliveToken = KeepAlive.acquire(getApplication(), "Listeler güncelleniyor (${targets.size})…")
        _catalogState.update { it.copy(isRefreshingAll = true, refreshAllStatus = "Başlatılıyor (0/${targets.size})…") }
        var okCount = 0
        val failedNames = mutableListOf<String>()
        try {
            targets.forEachIndexed { idx, pl ->
                val stepLabel = "Güncelleniyor (${idx + 1}/${targets.size}): ${pl.name}"
                _catalogState.update { it.copy(refreshAllStatus = stepLabel) }
                KeepAlive.update(keepAliveToken, stepLabel)
                val backups = HttpClients.parseStringList(pl.backupHostsJson)
                val headers = HttpClients.parseHeadersMap(pl.customHeadersJson)
                val res = runCatching {
                    when (pl.source) {
                        "xtream" -> catalogRepo.addOrRefreshXtream(
                            existingId = pl.id,
                            name = pl.name,
                            host = pl.url,
                            username = pl.username,
                            password = pl.password,
                            backupHosts = backups,
                            customHeaders = headers,
                            epgUrl = pl.epgUrl,
                            onProgress = {}
                        )
                        "m3u_url" -> catalogRepo.addOrRefreshM3uUrl(
                            existingId = pl.id,
                            name = pl.name,
                            url = pl.url,
                            backupHosts = backups,
                            customHeaders = headers,
                            epgUrl = pl.epgUrl,
                            onProgress = {}
                        )
                        "stalker" -> {
                            val (updatedPl, session) = catalogRepo.addOrRefreshStalkerLiveFirst(
                                existingId = pl.id,
                                name = pl.name,
                                portal = pl.stalkerPortal,
                                mac = pl.stalkerMac,
                                profile = pl.stalkerProfile,
                                backupPortals = backups,
                                onProgress = {}
                            )
                            launchStalkerEnrichment(updatedPl.id, session)
                        }
                    }
                }
                if (res.isSuccess) okCount++ else failedNames.add(pl.name)
            }
            prefs.update { it.copy(lastAutoRefreshAt = System.currentTimeMillis()) }
            val activeId = _catalogState.value.activePlaylistId
            if (activeId.isNotBlank()) {
                loadCategoriesAndItems(activeId, _catalogState.value.selectedSection, "")
            }
            if (showSummaryToast) {
                val msg = if (failedNames.isEmpty()) {
                    "Tüm listeler güncellendi ($okCount/${targets.size})."
                } else {
                    val sample = failedNames.take(3).joinToString(", ")
                    val more = if (failedNames.size > 3) " (+${failedNames.size - 3})" else ""
                    "$okCount liste güncellendi, ${failedNames.size} hata: $sample$more"
                }
                showToast(msg)
            }
        } finally {
            KeepAlive.release(keepAliveToken)
            _catalogState.update { it.copy(isRefreshingAll = false, refreshAllStatus = "") }
        }
    }

    fun cancelRefreshAll() {
        refreshAllJob?.cancel()
        refreshAllJob = null
        _catalogState.update { it.copy(isRefreshingAll = false, refreshAllStatus = "") }
        showToast("Toplu yenileme durduruldu.")
    }

    fun setAutoRefresh(enabled: Boolean, intervalHours: Int) {
        val clamped = intervalHours.coerceIn(1, 168)
        setAutoRefreshMinutes(enabled, clamped * 60)
    }

    fun setAutoRefreshMinutes(enabled: Boolean, intervalMinutes: Int) {
        val clampedMin = intervalMinutes.coerceIn(5, 43_200)
        val hours = (clampedMin / 60).coerceIn(1, 168)
        viewModelScope.launch {
            prefs.update {
                it.copy(
                    autoRefreshEnabled = enabled,
                    autoRefreshIntervalHours = hours,
                    autoRefreshIntervalMinutes = clampedMin
                )
            }
            val label = AutoRefreshIntervals.labelForMinutes(clampedMin)
            showToast(if (enabled) "Otomatik yenileme açık ($label)." else "Otomatik yenileme kapatıldı.")
        }
    }

    fun setPlaylistAutoRefreshMinutes(playlistId: String, modeMinutes: Int) {
        viewModelScope.launch {
            prefs.update { st ->
                val map = AutoRefreshIntervals.parsePerPlaylistMap(st.playlistAutoRefreshJson).toMutableMap()
                if (modeMinutes == AutoRefreshIntervals.MODE_GLOBAL) {
                    map.remove(playlistId)
                } else {
                    map[playlistId] = modeMinutes
                }
                st.copy(playlistAutoRefreshJson = AutoRefreshIntervals.encodePerPlaylistMap(map))
            }
        }
    }

    fun refreshOrphanedCount() {
        viewModelScope.launch(Dispatchers.IO) {
            val count = runCatching { db.mediaItemDao().countOrphanedItems() }.getOrDefault(0)
            _catalogState.update { it.copy(orphanedItemsCount = count) }
        }
    }

    fun cleanOrphanedCatalogItems() {
        viewModelScope.launch(Dispatchers.IO) {
            val deleted = runCatching { db.mediaItemDao().deleteOrphanedItems() }.getOrDefault(0)
            val remaining = runCatching { db.mediaItemDao().countOrphanedItems() }.getOrDefault(0)
            _catalogState.update { it.copy(orphanedItemsCount = remaining) }
            showToast(
                if (deleted > 0) "$deleted sahipsiz katalog kaydı temizlendi."
                else "Temizlenecek sahipsiz katalog kaydı yok."
            )
        }
    }

    // --- A5: Recordings (Kayıtlarım) ---

    fun loadRecordings() {
        viewModelScope.launch(Dispatchers.IO) {
            val list = playbackCoordinator.streamRecorder.listRecordings()
            _catalogState.update { it.copy(recordings = list) }
        }
    }

    fun playRecording(entry: RecordingEntry) {
        val file = File(entry.filePath)
        if (!file.exists()) {
            showToast("Kayıt dosyası bulunamadı.")
            loadRecordings()
            return
        }
        val uri = Uri.fromFile(file)
        val req = PlaybackRequest(
            playlistId = "recordings",
            kind = "recording",
            itemId = entry.filePath,
            title = entry.title,
            subtitle = "Canlı Kayıt (${entry.fileName})",
            streamUrl = uri.toString(),
            isLive = false,
            localUri = uri
        )
        launchPlayback(req, "Kayıtlarım")
    }

    fun deleteRecording(entry: RecordingEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            val deleted = playbackCoordinator.streamRecorder.deleteRecording(entry.filePath)
            loadRecordings()
            showToast(if (deleted) "Kayıt silindi: ${entry.title}" else "Kayıt silinemedi.")
        }
    }

    // --- A1: Quick Connection Test for Account Info Card ---

    suspend fun testPlaylistConnection(pl: PlaylistEntity): Pair<Boolean, String> =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            val headers = HttpClients.parseHeadersMap(pl.customHeadersJson)
            runCatching {
                when (pl.source) {
                    "xtream" -> {
                        val auth = XtreamClient.authenticate(pl.url, pl.username, pl.password, headers)
                        val ms = System.currentTimeMillis() - start
                        val status = auth.status.ifBlank { "Active" }
                        // Persist refreshed live account metadata into DB
                        db.playlistDao().upsert(
                            pl.copy(
                                status = status,
                                expDate = auth.expDate.ifBlank { pl.expDate },
                                createdAtRaw = auth.createdAt.ifBlank { pl.createdAtRaw },
                                maxConnections = auth.maxConnections.coerceAtLeast(1),
                                activeConnections = auth.activeConnections.coerceAtLeast(0),
                                lastUpdatedAt = System.currentTimeMillis()
                            )
                        )
                        true to "Bağlantı başarılı (${ms} ms) • Durum: $status • Aktif: ${auth.activeConnections}/${auth.maxConnections}"
                    }
                    "stalker" -> {
                        val session = StalkerClient.handshake(pl.stalkerPortal, pl.stalkerMac, pl.stalkerProfile.ifBlank { "MAG254" })
                        val ms = System.currentTimeMillis() - start
                        val status = session.accountStatus.ifBlank { "Active" }
                        db.playlistDao().upsert(
                            pl.copy(
                                status = status,
                                expDate = session.expDate.ifBlank { pl.expDate },
                                createdAtRaw = session.createdAt.ifBlank { pl.createdAtRaw },
                                lastUpdatedAt = System.currentTimeMillis()
                            )
                        )
                        true to "MAG el sıkışma başarılı (${ms} ms) • Durum: $status"
                    }
                    "m3u_url" -> {
                        val req = okhttp3.Request.Builder()
                            .url(pl.url)
                            .header("User-Agent", headers["User-Agent"] ?: HttpClients.DEFAULT_UA)
                            .head()
                            .build()
                        HttpClients.apiClient.newCall(req).execute().use { resp ->
                            val ms = System.currentTimeMillis() - start
                            if (resp.isSuccessful || resp.code in 200..399) {
                                true to "M3U sunucusu yanıt verdi (HTTP ${resp.code}, ${ms} ms)"
                            } else {
                                false to "M3U yanıt hatası: HTTP ${resp.code} (${ms} ms)"
                            }
                        }
                    }
                    else -> true to "Yerel dosya listesi çevrimdışı kullanıma hazır."
                }
            }.getOrElse { err ->
                val ms = System.currentTimeMillis() - start
                false to "Bağlantı başarısız (${ms} ms): ${err.message ?: "Yanıt yok"}"
            }
        }

    /**
     * 4b Account Diagnostics: Probes primary + all backup DNS hosts and returns per-host latency.
     */
    suspend fun testAllPlaylistDns(pl: PlaylistEntity): List<DnsProbeInfo> =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            val primary = if (pl.source == "stalker") pl.stalkerPortal else pl.url
            val backups = HttpClients.parseStringList(pl.backupHostsJson)
            val allHosts = (listOf(primary) + backups)
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase(java.util.Locale.ROOT) }
            val headers = HttpClients.parseHeadersMap(pl.customHeadersJson)
            allHosts.map { host ->
                val started = System.currentTimeMillis()
                runCatching {
                    val req = okhttp3.Request.Builder()
                        .url(HttpClients.normalizeBaseUrl(host))
                        .header("User-Agent", headers["User-Agent"] ?: HttpClients.DEFAULT_UA)
                        .head()
                        .build()
                    HttpClients.apiClient.newCall(req).execute().use { resp ->
                        val ms = (System.currentTimeMillis() - started).coerceAtLeast(1L)
                        val ok = resp.code in 200..499 && resp.code != 429
                        DnsProbeInfo(host, ok, ms, "HTTP ${resp.code} (${ms} ms)")
                    }
                }.getOrElse { err ->
                    val ms = (System.currentTimeMillis() - started).coerceAtLeast(1L)
                    DnsProbeInfo(host, false, ms, err.message?.take(48) ?: "Erişilemedi")
                }
            }
        }

    /**
     * 4b Account Diagnostics: Promotes [newPrimary] to primary host while moving the previous
     * primary into `backupHostsJson` — NEVER deletes any DNS address.
     */
    suspend fun promotePlaylistDns(pl: PlaylistEntity, newPrimary: String): Boolean =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            val cleanNew = newPrimary.trim()
            if (cleanNew.isBlank()) return@withContext false
            val oldPrimary = (if (pl.source == "stalker") pl.stalkerPortal else pl.url).trim()
            if (oldPrimary.equals(cleanNew, ignoreCase = true)) return@withContext true
            val existingBackups = HttpClients.parseStringList(pl.backupHostsJson)
            val updatedBackups = (listOf(oldPrimary) + existingBackups)
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.equals(cleanNew, ignoreCase = true) }
                .distinctBy { it.lowercase(java.util.Locale.ROOT) }
            val backupsJson = updatedBackups.joinToString(",", "[", "]") { SimpleJson.quote(it) }
            val updated = if (pl.source == "stalker") {
                pl.copy(stalkerPortal = cleanNew, backupHostsJson = backupsJson)
            } else {
                pl.copy(url = cleanNew, backupHostsJson = backupsJson)
            }
            db.playlistDao().upsert(updated)
            true
        }

    /**
     * 4b Account Diagnostics: Live MPEG-TS / HLS video stream verification.
     * Blocked while player is open to strictly obey the single upstream connection rule.
     */
    suspend fun testPlaylistVideoStream(pl: PlaylistEntity): Pair<Boolean, String> =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            if (_isPlayerOpen.value) {
                return@withContext false to "Tek bağlantı kuralı: Oynatıcı açıkken video testi çalıştırılamaz."
            }
            if (pl.source == "stalker") {
                return@withContext false to "MAG/Stalker portallarında tek kullanımlık play_token nedeniyle video testi yerine bağlantı testi kullanın."
            }
            val sample = db.mediaItemDao().getItems(pl.id, "live", limit = 1).firstOrNull()
                ?: return@withContext false to "Bu listede test edilecek canlı kanal bulunamadı."
            val headers = HttpClients.parseHeadersMap(pl.customHeadersJson) + HttpClients.parseHeadersMap(sample.customHeadersJson)
            val started = System.currentTimeMillis()
            runCatching {
                val reqBuilder = okhttp3.Request.Builder()
                    .url(sample.streamUrl)
                    .header("User-Agent", headers["User-Agent"] ?: HttpClients.DEFAULT_UA)
                headers.forEach { (k, v) -> if (!k.equals("User-Agent", true)) reqBuilder.header(k, v) }
                HttpClients.mediaClient.newCall(reqBuilder.build()).execute().use { resp ->
                    val ttfb = (System.currentTimeMillis() - started).coerceAtLeast(1L)
                    if (!resp.isSuccessful) {
                        return@withContext false to "Video akışı HTTP ${resp.code} döndürdü (${ttfb} ms)"
                    }
                    val buf = ByteArray(2048)
                    val read = resp.body?.byteStream()?.use { it.read(buf) } ?: 0
                    val prefix = if (read > 0) String(buf, 0, read, Charsets.ISO_8859_1) else ""
                    val isTs = read >= 189 && buf[0] == 0x47.toByte() && buf[188] == 0x47.toByte()
                    val isSingleSyncTs = read > 0 && buf[0] == 0x47.toByte()
                    val isHls = prefix.trimStart().startsWith("#EXTM3U")
                    when {
                        isTs -> true to "Canlı MPEG-TS akışı doğrulandı (0x47 senkron, ${ttfb} ms) • ${sample.name}"
                        isHls -> true to "Canlı HLS (#EXTM3U) akışı doğrulandı (${ttfb} ms) • ${sample.name}"
                        isSingleSyncTs -> true to "MPEG-TS başlığı algılandı (${ttfb} ms) • ${sample.name}"
                        read > 0 -> false to "Akış yanıt verdi ancak MPEG-TS/HLS başlığı bulunamadı (${read} bayt, ${ttfb} ms)"
                        else -> false to "Akış gövdesi boş döndü (${ttfb} ms)"
                    }
                }
            }.getOrElse { err ->
                false to "Video testi başarısız: ${err.message ?: "Zaman aşımı"}"
            }
        }

    /**
     * 4b Account Diagnostics: Measures Xtream TTFB and throughput (Mbps) via catalog API.
     */
    suspend fun testPlaylistSpeed(pl: PlaylistEntity): Pair<Boolean, String> =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            if (pl.source != "xtream") {
                return@withContext false to "Hız testi (TTFB + Mbps) yalnızca Xtream hesapları için desteklenir."
            }
            val headers = HttpClients.parseHeadersMap(pl.customHeadersJson)
            val base = HttpClients.normalizeBaseUrl(pl.url)
            val u = java.net.URLEncoder.encode(pl.username, "UTF-8")
            val p = java.net.URLEncoder.encode(pl.password, "UTF-8")
            val url = "$base/player_api.php?username=$u&password=$p&action=get_live_streams"
            val started = System.currentTimeMillis()
            runCatching {
                val req = okhttp3.Request.Builder()
                    .url(url)
                    .header("User-Agent", headers["User-Agent"] ?: HttpClients.DEFAULT_UA)
                    .get()
                    .build()
                HttpClients.apiClient.newCall(req).execute().use { resp ->
                    val ttfb = (System.currentTimeMillis() - started).coerceAtLeast(1L)
                    if (!resp.isSuccessful) {
                        return@withContext false to "Hız testi başarısız: HTTP ${resp.code} (${ttfb} ms)"
                    }
                    val input = resp.body?.byteStream() ?: return@withContext false to "Boş yanıt gövdesi"
                    val buf = ByteArray(16 * 1024)
                    var totalBytes = 0L
                    val maxSampleBytes = 1024L * 1024L // 1 MB cap
                    val dlStart = System.currentTimeMillis()
                    while (totalBytes < maxSampleBytes) {
                        val r = input.read(buf)
                        if (r <= 0) break
                        totalBytes += r
                    }
                    val dlMs = (System.currentTimeMillis() - dlStart).coerceAtLeast(1L)
                    val mbps = (totalBytes * 8.0) / (dlMs * 1000.0)
                    val mbpsText = String.format(java.util.Locale.US, "%.2f", mbps)
                    true to "TTFB: ${ttfb} ms • Hız: $mbpsText Mbps (${totalBytes / 1024} KB örnek)"
                }
            }.getOrElse { err ->
                false to "Hız testi başarısız: ${err.message ?: "Yanıt yok"}"
            }
        }

    fun savePlaylistEdits(updated: PlaylistEntity) {
        viewModelScope.launch {
            catalogRepo.updatePlaylistMetadata(updated)
            showToast("${updated.name} güncellendi")
        }
    }

    fun dismissRefreshDiff() {
        catalogRepo.clearRefreshDiff()
    }

    fun deletePlaylist(playlistId: String) {
        stalkerEnrichJobs.remove(playlistId)?.cancel()
        viewModelScope.launch {
            catalogRepo.deletePlaylist(playlistId)
            prefs.update { st ->
                val meta = PlaylistSorting.decodeLocalMeta(st.playlistLocalMetaJson).toMutableMap()
                meta.remove(playlistId)
                st.copy(
                    playlistPinnedIds = st.playlistPinnedIds - playlistId,
                    playlistLocalMetaJson = PlaylistSorting.encodeLocalMeta(meta)
                )
            }
            showToast("Liste silindi")
        }
    }

    // --- Channel / Category Overrides (Hide & Rename) ---

    fun toggleCategoryHidden(categoryName: String, hidden: Boolean) {
        val plId = _catalogState.value.activePlaylistId
        val profId = settings.value.activeProfileId
        if (plId.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val id = "$profId|$plId|category|$categoryName"
            val existing = db.channelOverrideDao().getForPlaylist(profId, plId).firstOrNull { it.id == id }
            db.channelOverrideDao().upsert(
                (existing ?: ChannelOverrideEntity(id = id, profileId = profId, playlistId = plId, targetType = "category", targetKey = categoryName))
                    .copy(isHidden = hidden, updatedAt = System.currentTimeMillis())
            )
            loadCategoriesAndItems(plId, _catalogState.value.selectedSection, "")
        }
    }

    fun renameOverride(override: ChannelOverrideEntity, customName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.channelOverrideDao().upsert(override.copy(customName = customName, updatedAt = System.currentTimeMillis()))
            loadCategoriesAndItems(override.playlistId, _catalogState.value.selectedSection, _catalogState.value.selectedCategory)
            showToast("Özel ad kaydedildi")
        }
    }

    fun deleteOverride(id: String) {
        val plId = _catalogState.value.activePlaylistId
        viewModelScope.launch(Dispatchers.IO) {
            db.channelOverrideDao().deleteById(id)
            if (plId.isNotBlank()) loadCategoriesAndItems(plId, _catalogState.value.selectedSection, _catalogState.value.selectedCategory)
        }
    }

    // --- Offline Downloads, External Player, Home Shortcuts, Photo Cast ---

    fun downloadMovie(item: MediaItemEntity) {
        if (item.streamUrl.isBlank()) {
            showToast("İndirilebilir yayın adresi bulunamadı.")
            return
        }
        viewModelScope.launch {
            val pl = db.playlistDao().getById(item.playlistId)
            val headers = pl?.let { HttpClients.parseHeadersMap(it.customHeadersJson) }.orEmpty()
            downloadManager.enqueue(item.playlistId, item.kind, item.itemId, item.name, item.logoUrl, item.streamUrl, headers)
            showToast("İndirme başlatıldı: ${item.name}")
        }
    }

    fun downloadEpisode(seriesItem: MediaItemEntity, ep: SeriesEpisode) {
        if (ep.streamUrl.isBlank()) return
        viewModelScope.launch {
            val pl = db.playlistDao().getById(seriesItem.playlistId)
            val headers = pl?.let { HttpClients.parseHeadersMap(it.customHeadersJson) }.orEmpty()
            val title = "${seriesItem.name} S${ep.seasonNumber}B${ep.episodeNumber}"
            downloadManager.enqueue(seriesItem.playlistId, "series", "${seriesItem.itemId}_ep_${ep.id}", title, seriesItem.logoUrl, ep.streamUrl, headers)
            showToast("Bölüm indiriliyor: $title")
        }
    }

    fun playDownloadedItem(dl: DownloadEntity) {
        val file = java.io.File(dl.localFilePath)
        if (!file.exists()) {
            showToast("İndirilen dosya bulunamadı.")
            return
        }
        val uri = Uri.fromFile(file)
        val req = PlaybackRequest(
            playlistId = "local",
            kind = "local",
            itemId = dl.id,
            title = dl.title,
            subtitle = "Çevrimdışı İndirme",
            logoUrl = dl.posterUrl,
            streamUrl = uri.toString(),
            isLive = false,
            localUri = uri
        )
        launchPlayback(req, "İndirmeler")
    }

    fun launchExternalPlayerForItem(item: MediaItemEntity) {
        viewModelScope.launch {
            val pl = db.playlistDao().getById(item.playlistId)
            val headers = pl?.let { HttpClients.parseHeadersMap(it.customHeadersJson) }.orEmpty()
            val ok = ExternalPlayerLauncher.launch(getApplication(), item.streamUrl, item.name, headers)
            if (!ok) showToast("Harici oynatıcı açılamadı.")
        }
    }

    fun launchExternalPlayerForCurrent() {
        val st = playbackState.value
        val req = st.request ?: return
        val url = st.resolvedUrl.ifBlank { req.streamUrl }
        val ok = ExternalPlayerLauncher.launch(getApplication(), url, req.title, st.resolvedHeaders)
        if (!ok) showToast("Harici oynatıcı açılamadı.")
    }

    fun pinCurrentChannelShortcut() {
        val req = playbackState.value.request ?: return
        if (req.playlistId == "local") {
            showToast("Yerel dosyalar kısayol olarak sabitlenemez.")
            return
        }
        val ok = ShortcutHelper.pinChannelShortcut(
            context = getApplication(),
            playlistId = req.playlistId,
            kind = req.kind,
            itemId = req.itemId,
            label = req.title
        )
        showToast(if (ok) "Kısayol isteği ana ekrana gönderildi." else "Bu başlatıcı kısayol sabitlemeyi desteklemiyor.")
    }

    fun openShortcutChannel(playlistId: String, kind: String, itemId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val item = db.mediaItemDao().getItem(playlistId, kind, itemId)
            if (item != null) {
                launch(Dispatchers.Main) { playMediaItem(item) }
            }
        }
    }

    fun castLocalMedia(entry: LocalMediaEntry) {
        val ok = playbackCoordinator.castController.castLocalMedia(entry.uri, entry.name, entry.mimeType)
        val kindLabel = when {
            entry.mimeType.startsWith("image/", true) -> "Fotoğraf"
            entry.mimeType.startsWith("audio/", true) -> "Ses"
            else -> "Video"
        }
        showToast(if (ok) "$kindLabel Chromecast'e gönderildi." else "Önce üstteki Cast simgesinden Chromecast cihazına bağlanın.")
    }

    fun castLocalPhoto(entry: LocalMediaEntry) = castLocalMedia(entry)

    // --- Proxy Pool & Stream Health Diagnostics ---

    fun importProxies(rawText: String) {
        viewModelScope.launch {
            val count = proxyPoolManager.importProxies(rawText)
            showToast(if (count > 0) "$count proxy eklendi" else "Geçerli proxy satırı bulunamadı")
        }
    }

    fun testAllProxies() {
        viewModelScope.launch {
            _catalogState.update { it.copy(isTestingProxies = true) }
            val (ok, total) = proxyPoolManager.testAllProxies()
            _catalogState.update { it.copy(isTestingProxies = false) }
            showToast("Proxy testi bitti: $ok/$total çalışıyor")
        }
    }

    fun clearProxies() {
        viewModelScope.launch {
            proxyPoolManager.clearAll()
            showToast("Proxy havuzu temizlendi")
        }
    }

    fun runStreamHealthCheck() {
        val items = _catalogState.value.items.take(40)
        if (items.isEmpty()) {
            showToast("Test edilecek kanal bulunamadı.")
            return
        }
        viewModelScope.launch {
            _catalogState.update { it.copy(isTestingHealth = true, streamHealthMap = emptyMap()) }
            val pl = db.playlistDao().getById(_catalogState.value.activePlaylistId)
            val headers = pl?.let { HttpClients.parseHeadersMap(it.customHeadersJson) }.orEmpty()
            val map = streamHealthTester.testBatch(items, headers, concurrency = 8) { res ->
                _catalogState.update { it.copy(streamHealthMap = it.streamHealthMap + (res.itemKey to res)) }
            }
            val ok = map.values.count { it.isHealthy }
            _catalogState.update { it.copy(isTestingHealth = false) }
            showToast("Yayın sağlığı: $ok/${map.size} erişilebilir")
        }
    }

    fun deleteProfile(profileId: String) {
        if (profileId == "default") return
        viewModelScope.launch(Dispatchers.IO) {
            db.profileDao().deleteById(profileId)
            if (settings.value.activeProfileId == profileId) {
                switchProfile("default")
            }
            showToast("Profil silindi")
        }
    }

    fun clearWatchStats() {
        viewModelScope.launch(Dispatchers.IO) {
            db.watchStatDao().clearForProfile(settings.value.activeProfileId)
            showToast("İzleme istatistikleri sıfırlandı")
        }
    }

    // --- Duplicate Account Merge ---

    fun analyzeDuplicateAccounts() {
        viewModelScope.launch(Dispatchers.IO) {
            val groups = mergeManager.findDuplicateGroups()
            _catalogState.update { it.copy(duplicateGroups = groups) }
            if (groups.isEmpty()) showToast("Aynı hesaba ait kopya liste bulunamadı.")
        }
    }

    fun mergeDuplicateGroup(group: DuplicateAccountGroup) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val res = mergeManager.executeMerge(group.primary.id, group.duplicates.map { it.id })
                val remaining = mergeManager.findDuplicateGroups()
                _catalogState.update { it.copy(duplicateGroups = remaining) }
                showToast("${res.mergedDuplicateCount} kopya birleştirildi (${res.totalBackupHosts} yedek DNS, ${res.migratedLibraryRows} kayıt taşındı)")
            }.onFailure { showToast("Birleştirme hatası: ${it.message}") }
        }
    }

    // --- Parallel Link Tester ---

    fun runLinkTests(rawText: String, concurrency: Int) {
        val candidates = LinkTester.parseBulkInput(rawText)
        if (candidates.isEmpty()) {
            showToast("Geçerli M3U, Xtream veya MAG satırı bulunamadı.")
            return
        }
        linkTestJob?.cancel()
        _catalogState.update { it.copy(isTestingLinks = true, linkTestResults = emptyList(), linkTestTotal = candidates.size) }
        linkTestJob = viewModelScope.launch {
            LinkTester.testAllParallel(candidates, concurrency) { res ->
                _catalogState.update { it.copy(linkTestResults = it.linkTestResults + res) }
            }
            _catalogState.update { it.copy(isTestingLinks = false) }
        }
    }

    fun stopLinkTests() {
        linkTestJob?.cancel()
        _catalogState.update { it.copy(isTestingLinks = false) }
    }

    fun importHitResult(hit: LinkTestResult) {
        val c = hit.candidate
        when (c.type) {
            com.example.data.iptv.LinkCandidateType.XTREAM ->
                addOrRefreshXtream(null, c.host.substringAfter("://").substringBefore("/"), c.host, c.username, c.password, emptyList(), emptyMap(), "")
            com.example.data.iptv.LinkCandidateType.STALKER ->
                addOrRefreshStalker(null, "MAG ${c.mac.takeLast(5)}", c.host, c.mac, "MAG254", emptyList())
            com.example.data.iptv.LinkCandidateType.M3U ->
                addOrRefreshM3uUrl(null, "M3U Hit", c.host, emptyList(), emptyMap(), "")
        }
    }

    // --- EPG ---

    fun refreshEpg() {
        val pl = playlists.value.firstOrNull { it.id == _catalogState.value.activePlaylistId } ?: return
        viewModelScope.launch {
            val keepAliveToken = KeepAlive.acquire(getApplication(), "EPG rehberi güncelleniyor…")
            try {
                showToast("EPG rehberi indiriliyor…")
                val count = runCatching { catalogRepo.epgRepository.refreshXmltv(pl) }.getOrDefault(0)
                showToast(if (count > 0) "EPG güncellendi ($count program)" else "EPG kaynağı bulunamadı veya boş")
                loadCategoriesAndItems(pl.id, _catalogState.value.selectedSection, _catalogState.value.selectedCategory)
            } finally {
                KeepAlive.release(keepAliveToken)
            }
        }
    }

    fun loadEpgTimeline(channel: MediaItemEntity) {
        _catalogState.update { it.copy(epgSelectedChannel = channel, epgTimeline = emptyList()) }
        viewModelScope.launch {
            val pl = db.playlistDao().getById(channel.playlistId) ?: return@launch
            val list = catalogRepo.epgRepository.getTimeline(pl, channel.epgChannelId.ifBlank { channel.itemId }, channel.itemId)
            _catalogState.update { it.copy(epgTimeline = list) }
        }
    }

    // --- Local SAF Media (Persisted via DataStore + SAF permission cleanup H7) ---

    fun addLocalMediaEntry(uri: Uri, name: String, mimeType: String) {
        addLocalMediaEntries(listOf(LocalMediaEntry(uri, name, mimeType)))
    }

    fun addLocalMediaEntries(entries: List<LocalMediaEntry>) {
        if (entries.isEmpty()) return
        var nextList: List<LocalMediaEntry> = emptyList()
        _catalogState.update { st ->
            nextList = (entries + st.localFiles).distinctBy { it.uri }.take(1500)
            st.copy(localFiles = nextList)
        }
        viewModelScope.launch(Dispatchers.IO) {
            prefs.update { it.copy(localMediaJson = encodeLocalMediaEntries(nextList)) }
        }
        showToast("${entries.size} yerel medya eklendi")
    }

    fun addLocalMediaFolder(treeUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val resolver = getApplication<Application>().contentResolver
            val folderName = LocalMediaScanner.resolveTreeDisplayName(resolver, treeUri)
            val scanned = LocalMediaScanner.scanFolderTree(resolver, treeUri)
            val folder = LocalMediaFolder(
                treeUri = treeUri,
                displayName = folderName,
                itemCount = scanned.size,
                lastScannedAtMs = System.currentTimeMillis()
            )
            var nextFiles: List<LocalMediaEntry> = emptyList()
            var nextFolders: List<LocalMediaFolder> = emptyList()
            val folderKey = treeUri.toString()
            _catalogState.update { st ->
                val kept = st.localFiles.filterNot { it.folderUri == folderKey }
                nextFiles = (scanned + kept).distinctBy { it.uri }.take(1500)
                nextFolders = (listOf(folder) + st.localFolders.filterNot { it.treeUri == treeUri }).take(30)
                st.copy(localFiles = nextFiles, localFolders = nextFolders)
            }
            prefs.update {
                it.copy(
                    localMediaJson = encodeLocalMediaEntries(nextFiles),
                    localMediaFoldersJson = LocalMediaScanner.encodeFolders(nextFolders)
                )
            }
            showToast("Klasör tarandı: $folderName (${scanned.size} medya)")
        }
    }

    fun rescanLocalMediaFolder(treeUri: Uri) = addLocalMediaFolder(treeUri)

    fun removeLocalMediaFolder(treeUri: Uri) {
        val folderKey = treeUri.toString()
        var nextFiles: List<LocalMediaEntry> = emptyList()
        var nextFolders: List<LocalMediaFolder> = emptyList()
        _catalogState.update { st ->
            nextFiles = st.localFiles.filterNot { it.folderUri == folderKey }
            nextFolders = st.localFolders.filterNot { it.treeUri == treeUri }
            st.copy(localFiles = nextFiles, localFolders = nextFolders)
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                getApplication<Application>().contentResolver.releasePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            prefs.update {
                it.copy(
                    localMediaJson = encodeLocalMediaEntries(nextFiles),
                    localMediaFoldersJson = LocalMediaScanner.encodeFolders(nextFolders)
                )
            }
        }
        showToast("Klasör kaldırıldı")
    }

    fun removeLocalMediaEntry(uri: Uri) {
        var nextList: List<LocalMediaEntry> = emptyList()
        _catalogState.update { st ->
            nextList = st.localFiles.filterNot { it.uri == uri }
            st.copy(localFiles = nextList)
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                getApplication<Application>().contentResolver.releasePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            prefs.update { it.copy(localMediaJson = encodeLocalMediaEntries(nextList)) }
        }
        showToast("Yerel medya listeden kaldırıldı")
    }

    internal fun encodeLocalMediaEntries(entries: List<LocalMediaEntry>): String {
        val sb = StringBuilder("[")
        entries.forEachIndexed { idx, e ->
            if (idx > 0) sb.append(',')
            sb.append("{\"uri\":").append(SimpleJson.quote(e.uri.toString()))
                .append(",\"name\":").append(SimpleJson.quote(e.name))
                .append(",\"mime\":").append(SimpleJson.quote(e.mimeType))
                .append(",\"size\":").append(e.sizeBytes)
                .append(",\"folder\":").append(SimpleJson.quote(e.folderUri)).append('}')
        }
        sb.append(']')
        return sb.toString()
    }

    internal fun decodeLocalMediaEntries(raw: String?): List<LocalMediaEntry> {
        val trimmed = raw?.trim().orEmpty()
        if (!trimmed.startsWith("[")) return emptyList()
        val arr = SimpleJson.parse(trimmed) as? List<*> ?: return emptyList()
        return arr.mapNotNull { obj ->
            val m = obj as? Map<*, *> ?: return@mapNotNull null
            val uriStr = (m["uri"] as? String)?.trim().orEmpty()
            if (uriStr.isBlank()) return@mapNotNull null
            LocalMediaEntry(
                uri = uriStr.toUri(),
                name = (m["name"] as? String)?.ifBlank { "Yerel Dosya" } ?: "Yerel Dosya",
                mimeType = (m["mime"] as? String)?.ifBlank { "video/*" } ?: "video/*",
                sizeBytes = (m["size"] as? Number)?.toLong() ?: -1L,
                folderUri = (m["folder"] as? String).orEmpty()
            )
        }
    }

    // --- Profiles, Settings, Parental, Sleep Timer, Backup ---

    fun createProfile(name: String, isChild: Boolean, pin: String? = null) {
        if (name.isBlank()) return
        val cleanName = name.trim()
        val cleanPin = pin?.trim().orEmpty()
        if (cleanPin.isNotEmpty()) {
            val err = ProfileSecurityManager.pinValidationError(cleanPin)
            if (err != null) {
                showToast(err)
                return
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val id = "prof_${UUID.randomUUID().toString().take(8)}"
            val artifacts = if (cleanPin.isNotEmpty()) ProfileSecurityManager.createPinSetup(cleanPin) else null
            db.profileDao().upsert(
                ProfileEntity(
                    id = id,
                    name = cleanName,
                    isChild = isChild,
                    pinHash = artifacts?.pinHash.orEmpty(),
                    recoveryCodeHash = artifacts?.recoveryCodeHash.orEmpty()
                )
            )
            if (artifacts != null) {
                _oneTimeRecoveryCodeNotice.value = cleanName to artifacts.oneTimeRecoveryCodePlain
            }
            switchProfile(id)
        }
    }

    fun setOrChangeProfilePin(profileId: String, newPin: String) {
        val err = ProfileSecurityManager.pinValidationError(newPin)
        if (err != null) {
            showToast(err)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val prof = db.profileDao().getById(profileId) ?: return@launch
            val artifacts = ProfileSecurityManager.createPinSetup(newPin)
            db.profileDao().upsert(
                prof.copy(
                    pinHash = artifacts.pinHash,
                    recoveryCodeHash = artifacts.recoveryCodeHash
                )
            )
            _oneTimeRecoveryCodeNotice.value = prof.name to artifacts.oneTimeRecoveryCodePlain
            showToast("${prof.name} profil şifresi kaydedildi")
        }
    }

    fun removeProfilePin(profileId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val prof = db.profileDao().getById(profileId) ?: return@launch
            db.profileDao().upsert(prof.copy(pinHash = "", recoveryCodeHash = ""))
            showToast("${prof.name} profil şifresi kaldırıldı")
        }
    }

    fun verifyProfilePin(profile: ProfileEntity, input: String): Boolean =
        ProfileSecurityManager.verifyProfilePin(input, profile.pinHash)

    fun verifyProfileRecoveryCode(profile: ProfileEntity, input: String): Boolean =
        ProfileSecurityManager.verifyRecoveryCode(input, profile.recoveryCodeHash)

    fun dismissOneTimeRecoveryCodeNotice() {
        _oneTimeRecoveryCodeNotice.value = null
    }

    fun switchProfile(profileId: String) {
        viewModelScope.launch {
            val prof = db.profileDao().getById(profileId) ?: return@launch
            prefs.update {
                it.copy(
                    activeProfileId = prof.id,
                    themeId = prof.themeId,
                    tvLayoutMode = TvLayoutMode.fromKey(prof.tvLayout),
                    tvPreviewEnabled = prof.tvPreviewEnabled,
                    parentalEnabled = prof.isChild || it.parentalEnabled
                )
            }
            showToast("Profil: ${prof.name}")
        }
    }

    fun setTheme(themeId: String) {
        viewModelScope.launch {
            prefs.update { it.copy(themeId = themeId) }
            val prof = db.profileDao().getById(settings.value.activeProfileId)
            if (prof != null) db.profileDao().upsert(prof.copy(themeId = themeId))
        }
    }

    fun setTvModeOverride(mode: TvModeOverride) { viewModelScope.launch { prefs.update { it.copy(tvModeOverride = mode) } } }
    fun setTvLayout(layout: TvLayoutMode) {
        viewModelScope.launch {
            prefs.update { it.copy(tvLayoutMode = layout) }
            val prof = db.profileDao().getById(settings.value.activeProfileId)
            if (prof != null) db.profileDao().upsert(prof.copy(tvLayout = layout.key))
        }
    }
    fun setPosterGridDensity(density: PosterGridDensity) {
        viewModelScope.launch {
            prefs.update { it.copy(posterGridDensity = density) }
        }
    }
    fun setBufferProfile(profile: BufferProfile) { viewModelScope.launch { prefs.update { it.copy(bufferProfile = profile, fineBufferDelaySec = -1.0) } } }
    fun setFineBufferDelay(delaySec: Double?) {
        viewModelScope.launch {
            prefs.update { it.copy(fineBufferDelaySec = delaySec ?: -1.0) }
            showToast(
                if (delaySec == null || delaySec < 0.0) "Ön yükleme profil varsayılanına döndürüldü."
                else "İnce tampon gecikmesi: ${BufferTuning.formatSec(delaySec)}"
            )
        }
    }
    fun setHideAdultEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.update { it.copy(hideAdultEnabled = enabled) }
            val activeId = _catalogState.value.activePlaylistId
            if (activeId.isNotBlank()) {
                loadCategoriesAndItems(activeId, _catalogState.value.selectedSection, "")
            }
            showToast(if (enabled) "+18 içerikler gizlendi." else "+18 filtresi kapatıldı.")
        }
    }
    fun setHomeShortcutsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.update { it.copy(homeShortcutsEnabled = enabled) }
            ShortcutHelper.syncDynamicLauncherShortcuts(getApplication(), enabled)
            showToast(if (enabled) "Ana ekran kısayolları etkinleştirildi." else "Ana ekran kısayolları kaldırıldı.")
        }
    }
    fun setPreferredEngine(engine: PreferredEngine) { viewModelScope.launch { prefs.update { it.copy(preferredEngine = engine) } } }
    fun setTimeshiftMode(mode: TimeshiftMode) { viewModelScope.launch { prefs.update { it.copy(timeshiftMode = mode) } } }
    fun setTvPreviewEnabled(enabled: Boolean) { viewModelScope.launch { prefs.update { it.copy(tvPreviewEnabled = enabled) } } }
    fun setOpenLastChannel(enabled: Boolean) { viewModelScope.launch { prefs.update { it.copy(openLastChannelOnStart = enabled) } } }
    fun setBackgroundPlaybackEnabled(enabled: Boolean) {
        playbackCoordinator.setBackgroundPlaybackEnabled(enabled)
        viewModelScope.launch { prefs.update { it.copy(backgroundPlaybackEnabled = enabled) } }
        showToast(if (enabled) "Arka planda oynatma etkinleştirildi." else "Arka planda oynatma kapatıldı.")
    }
    fun setAspectRatio(mode: AspectRatioMode) {
        playbackCoordinator.setAspectMode(mode)
        viewModelScope.launch { prefs.update { it.copy(aspectRatioMode = mode) } }
    }

    fun configureParental(enabled: Boolean, newPin: String?, keywords: String) {
        viewModelScope.launch {
            prefs.update { cur ->
                cur.copy(
                    parentalEnabled = enabled,
                    parentalPinHash = if (!newPin.isNullOrBlank()) sha256(newPin) else cur.parentalPinHash,
                    parentalBlockedKeywords = keywords
                )
            }
            val activeId = _catalogState.value.activePlaylistId
            if (activeId.isNotBlank()) {
                loadCategoriesAndItems(activeId, _catalogState.value.selectedSection, "")
            }
            showToast("Ebeveyn kilidi güncellendi")
        }
    }

    fun toggleParentalLockedCategory(categoryName: String) {
        val clean = categoryName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            prefs.update { cur ->
                val next = if (cur.parentalLockedCategories.any { it.equals(clean, ignoreCase = true) }) {
                    cur.parentalLockedCategories.filterNot { it.equals(clean, ignoreCase = true) }.toSet()
                } else {
                    cur.parentalLockedCategories + clean
                }
                cur.copy(parentalLockedCategories = next)
            }
            val activeId = _catalogState.value.activePlaylistId
            if (activeId.isNotBlank()) {
                loadCategoriesAndItems(activeId, _catalogState.value.selectedSection, "")
            }
        }
    }

    fun clearParentalLockedCategories() {
        viewModelScope.launch {
            prefs.update { it.copy(parentalLockedCategories = emptySet()) }
            _catalogState.update { it.copy(sessionUnlockedCategories = emptySet()) }
            val activeId = _catalogState.value.activePlaylistId
            if (activeId.isNotBlank()) {
                loadCategoriesAndItems(activeId, _catalogState.value.selectedSection, "")
            }
            showToast("Tüm kilitli kategoriler temizlendi.")
        }
    }

    /**
     * 4a-1: Pure verification helper for HiddenManagerScreen (never passes plaintext PIN to UI).
     */
    fun verifyParentalPinRaw(pin: String): Boolean {
        val stored = settings.value.parentalPinHash
        return stored.isBlank() || sha256(pin.trim()) == stored
    }

    fun verifyParentalPin(pin: String): Boolean {
        val ok = verifyParentalPinRaw(pin)
        if (ok) {
            val action = _catalogState.value.pendingPinAction
            _catalogState.update { it.copy(pendingPinAction = null) }
            action?.invoke()
        }
        return ok
    }

    fun dismissPinDialog() {
        _catalogState.update { it.copy(pendingPinAction = null) }
    }

    fun setSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        viewModelScope.launch { prefs.update { it.copy(sleepTimerMinutes = minutes) } }
        if (minutes > 0) {
            showToast("Uyku zamanlayıcısı: $minutes dk")
            sleepTimerJob = viewModelScope.launch {
                delay(minutes * 60_000L)
                closePlayer()
                prefs.update { it.copy(sleepTimerMinutes = 0) }
                showToast("Uyku zamanlayıcısı doldu; oynatma durduruldu.")
            }
        }
    }

    suspend fun exportEncryptedBackup(
        passphrase: String,
        selection: BackupSelection = BackupSelection()
    ): String = backupManager.createEncryptedBackup(passphrase, selection)

    suspend fun restoreEncryptedBackup(
        content: String,
        passphrase: String,
        selection: BackupSelection = BackupSelection()
    ): RestoreSummary {
        val summary = backupManager.restoreEncryptedBackup(content, passphrase, selection)
        showToast("Yedek geri yüklendi: ${summary.playlistsCount} liste, ${summary.profilesCount} profil")
        return summary
    }

    fun showToast(message: String) {
        _catalogState.update { it.copy(toastMessage = message) }
    }

    fun clearToast() {
        _catalogState.update { it.copy(toastMessage = "") }
    }

    private fun libraryKey(playlistId: String, kind: String, itemId: String): String =
        "${settings.value.activeProfileId}|$playlistId|$kind|$itemId"

    private fun isCategoryParentallyBlocked(
        categoryName: String,
        st: UserSettings,
        sessionUnlocked: Set<String> = _catalogState.value.sessionUnlockedCategories
    ): Boolean =
        ParentalPolicy.isCategoryBlocked(
            categoryName = categoryName,
            parentalEnabled = st.parentalEnabled,
            blockedKeywordsRaw = st.parentalBlockedKeywords,
            lockedCategories = st.parentalLockedCategories,
            hideAdultEnabled = st.hideAdultEnabled,
            sessionUnlockedCategories = sessionUnlocked
        )

    private fun isItemParentallyBlocked(
        itemName: String,
        categoryName: String,
        st: UserSettings,
        sessionUnlocked: Set<String> = _catalogState.value.sessionUnlockedCategories
    ): Boolean =
        ParentalPolicy.isItemBlocked(
            itemName = itemName,
            categoryName = categoryName,
            parentalEnabled = st.parentalEnabled,
            blockedKeywordsRaw = st.parentalBlockedKeywords,
            lockedCategories = st.parentalLockedCategories,
            hideAdultEnabled = st.hideAdultEnabled,
            sessionUnlockedCategories = sessionUnlocked
        )

    // --- Phase 3: Custom Groups, Channel Menu, Multi-View, Catch-up Archive, Welcome, Colored Remote, Google Drive ---

    fun toggleItemInCustomGroup(item: MediaItemEntity, rawGroupName: String) {
        val groupName = rawGroupName.trim()
        if (groupName.isEmpty()) return
        val profileId = settings.value.activeProfileId
        viewModelScope.launch(Dispatchers.IO) {
            val existingGroups = customGroups.value
            val group = existingGroups.firstOrNull { it.name.equals(groupName, ignoreCase = true) }
                ?: CustomGroupEntity(
                    id = "grp_${UUID.randomUUID().toString().take(8)}",
                    profileId = profileId,
                    name = groupName
                ).also { db.customGroupDao().upsertGroup(it) }

            val membershipId = "${group.id}|${item.playlistId}|${item.kind}|${item.itemId}"
            val currentMembers = db.customGroupDao().getMembershipsForGroup(group.id)
            if (currentMembers.any { it.id == membershipId }) {
                db.customGroupDao().deleteMembershipById(membershipId)
                showToast("\"${group.name}\" grubundan çıkarıldı")
            } else {
                db.customGroupDao().upsertMembership(
                    CustomGroupItemEntity(
                        id = membershipId,
                        groupId = group.id,
                        profileId = profileId,
                        playlistId = item.playlistId,
                        kind = item.kind,
                        itemId = item.itemId,
                        itemName = item.name,
                        itemLogo = item.logoUrl
                    )
                )
                showToast("\"${group.name}\" grubuna eklendi")
            }
            if (_catalogState.value.selectedCategory == "$CUSTOM_GROUP_PREFIX${group.id}") {
                loadItemsOnly(_catalogState.value.activePlaylistId, kindForSection(_catalogState.value.selectedSection), _catalogState.value.selectedCategory)
            }
        }
    }

    fun deleteCustomGroup(groupId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.customGroupDao().deleteGroupAndMembers(groupId)
            if (_catalogState.value.selectedCategory == "$CUSTOM_GROUP_PREFIX$groupId") {
                selectCategory("")
            }
            showToast("Özel grup silindi")
        }
    }

    fun hideMediaItem(item: MediaItemEntity) {
        val profileId = settings.value.activeProfileId
        val targetKey = "${item.kind}:${item.itemId}"
        viewModelScope.launch(Dispatchers.IO) {
            db.channelOverrideDao().upsert(
                ChannelOverrideEntity(
                    id = "$profileId|${item.playlistId}|item|$targetKey",
                    profileId = profileId,
                    playlistId = item.playlistId,
                    targetType = "item",
                    targetKey = targetKey,
                    isHidden = true
                )
            )
            loadCategoriesAndItems(_catalogState.value.activePlaylistId, _catalogState.value.selectedSection, _catalogState.value.selectedCategory)
            showToast("${item.name} gizlendi (Ayarlar → Gizli Öğeler'den geri alabilirsiniz)")
        }
    }

    fun renameMediaItem(item: MediaItemEntity, customName: String) {
        val profileId = settings.value.activeProfileId
        val targetKey = "${item.kind}:${item.itemId}"
        viewModelScope.launch(Dispatchers.IO) {
            val existing = db.channelOverrideDao().getForPlaylist(profileId, item.playlistId)
                .firstOrNull { it.targetType == "item" && it.targetKey == targetKey }
            db.channelOverrideDao().upsert(
                (existing ?: ChannelOverrideEntity(
                    id = "$profileId|${item.playlistId}|item|$targetKey",
                    profileId = profileId,
                    playlistId = item.playlistId,
                    targetType = "item",
                    targetKey = targetKey
                )).copy(customName = customName.trim(), updatedAt = System.currentTimeMillis())
            )
            loadCategoriesAndItems(_catalogState.value.activePlaylistId, _catalogState.value.selectedSection, _catalogState.value.selectedCategory)
            showToast("Ad güncellendi: $customName")
        }
    }

    fun pinChannelShortcut(item: MediaItemEntity) {
        val ok = ShortcutHelper.pinChannelShortcut(
            context = getApplication(),
            playlistId = item.playlistId,
            kind = item.kind,
            itemId = item.itemId,
            label = item.name
        )
        showToast(if (ok) "Kısayol isteği ana ekrana gönderildi." else "Bu başlatıcı kısayol sabitlemeyi desteklemiyor.")
    }

    suspend fun queryMultiViewChannels(allPlaylists: Boolean, rawQuery: String): List<MediaItemEntity> {
        val normalized = SearchNormalizer.normalize(rawQuery)
        val st = settings.value
        val list = kotlinx.coroutines.withContext(Dispatchers.IO) {
            if (allPlaylists) {
                db.mediaItemDao().queryAllLiveChannels(normalized, limit = 250)
            } else {
                val plId = _catalogState.value.activePlaylistId
                if (plId.isBlank()) emptyList()
                else if (normalized.isBlank()) db.mediaItemDao().getItems(plId, "live", limit = 250)
                else db.mediaItemDao().searchItems(plId, "live", "", normalized, limit = 250)
            }
        }
        return list.filterNot { isItemParentallyBlocked(it.name, it.categoryName, st) }
    }

    suspend fun resolveMultiViewSlot(item: MediaItemEntity): MultiViewSlotData? {
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            val playlist = db.playlistDao().getById(item.playlistId)
            val baseHeaders = playlist?.let { HttpClients.parseHeadersMap(it.customHeadersJson) }.orEmpty() +
                HttpClients.parseHeadersMap(item.customHeadersJson)
            if (playlist?.source == "stalker" && item.streamCmd.isNotBlank()) {
                val target = runCatching {
                    StalkerClient.resolveStreamLink(playlist, item.streamCmd, item.kind)
                }.getOrNull()
                if (target != null && target.url.isNotBlank()) {
                    return@withContext MultiViewSlotData(item, target.url, target.headers + baseHeaders)
                }
            }
            if (item.streamUrl.isBlank()) null else MultiViewSlotData(item, item.streamUrl, baseHeaders)
        }
    }

    fun loadArchiveChannels(focusChannel: MediaItemEntity? = null) {
        val plId = focusChannel?.playlistId ?: _catalogState.value.activePlaylistId
        viewModelScope.launch(Dispatchers.IO) {
            _catalogState.update { it.copy(isLoadingCatchup = true) }
            val archived = if (plId.isNotBlank()) {
                val flagged = db.mediaItemDao().getArchiveChannels(plId, limit = 400)
                if (flagged.isNotEmpty()) flagged else db.mediaItemDao().getItems(plId, "live", limit = 80)
            } else emptyList()
            val target = focusChannel ?: archived.firstOrNull()
            _catalogState.update {
                it.copy(
                    archiveChannels = archived,
                    epgSelectedChannel = target,
                    isLoadingCatchup = false
                )
            }
            if (target != null) loadEpgTimeline(target)
        }
    }

    fun completeWelcomeWizard(profileName: String, pin: String?, themeId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val activeId = settings.value.activeProfileId
            val existing = db.profileDao().getById(activeId) ?: ProfileEntity(id = activeId, name = profileName)
            val cleanPin = pin?.trim().orEmpty()
            val artifacts = if (cleanPin.isNotEmpty() && ProfileSecurityManager.isValidNewPin(cleanPin)) {
                ProfileSecurityManager.createPinSetup(cleanPin)
            } else null
            db.profileDao().upsert(
                existing.copy(
                    name = profileName,
                    themeId = themeId,
                    pinHash = artifacts?.pinHash ?: if (cleanPin.isNotEmpty()) sha256(cleanPin) else existing.pinHash,
                    recoveryCodeHash = artifacts?.recoveryCodeHash ?: existing.recoveryCodeHash
                )
            )
            if (artifacts != null) {
                _oneTimeRecoveryCodeNotice.value = profileName to artifacts.oneTimeRecoveryCodePlain
            }
            prefs.update { cur ->
                cur.copy(
                    themeId = themeId,
                    onboardingCompleted = true,
                    parentalEnabled = cleanPin.isNotEmpty() || cur.parentalEnabled,
                    parentalPinHash = if (cleanPin.isNotEmpty()) sha256(cleanPin) else cur.parentalPinHash
                )
            }
        }
    }

    fun skipWelcomeWizard() {
        viewModelScope.launch {
            prefs.update { it.copy(onboardingCompleted = true) }
        }
    }

    fun setColoredRemoteAction(key: ColoredKey, action: ColoredRemoteAction) {
        viewModelScope.launch {
            prefs.update { cur ->
                val updated = cur.coloredRemoteMap.withKey(key, action)
                cur.copy(coloredRemoteJson = updated.toJson())
            }
        }
    }

    fun toggleFavoriteForCurrentPlayback() {
        val req = playbackState.value.request ?: return
        if (req.playlistId == "local") return
        viewModelScope.launch(Dispatchers.IO) {
            val item = db.mediaItemDao().getItem(req.playlistId, req.kind, req.itemId)
            if (item != null) {
                toggleFavorite(item)
            }
        }
    }

    // --- Google Drive Encrypted Cloud Backup ---

    fun onDriveAuthorized(accessToken: String) {
        driveAccessToken = accessToken
        _catalogState.update { it.copy(driveConnected = true) }
        showToast("Google Drive bağlantısı kuruldu.")
        refreshDriveBackups()
        refreshDriveTransferInbox()
    }

    fun reportDriveAuthFailure(message: String, statusCode: Int?, signingSha1: String?) {
        flightRecorder.log(
            category = "drive",
            eventName = "DRIVE_AUTH_FAILED",
            message = message,
            severity = "ERROR",
            details = mapOf(
                "statusCode" to (statusCode ?: -1),
                "sha1" to (signingSha1 ?: "unknown")
            )
        )
        showToast(message)
    }

    fun refreshDriveBackups() {
        val token = driveAccessToken
        if (token.isBlank()) {
            showToast("Önce Google Drive hesabınızı bağlayın.")
            return
        }
        viewModelScope.launch {
            _catalogState.update { it.copy(isDriveBusy = true) }
            runCatching {
                val files = GoogleDriveBackupClient.listBackups(token)
                _catalogState.update { it.copy(driveBackups = files, isDriveBusy = false) }
            }.onFailure { err ->
                _catalogState.update { it.copy(isDriveBusy = false) }
                showToast("Drive yedekleri okunamadı: ${err.message}")
            }
        }
    }

    fun uploadEncryptedBackupToDrive(passphrase: String, selection: BackupSelection) {
        val token = driveAccessToken
        if (token.isBlank()) {
            showToast("Önce Google Drive hesabınızı bağlayın.")
            return
        }
        if (passphrase.length < 4) {
            showToast("Yedekleme parolası en az 4 karakter olmalıdır.")
            return
        }
        viewModelScope.launch {
            val keepAliveToken = KeepAlive.acquire(getApplication(), "Google Drive yedeği yükleniyor…")
            _catalogState.update { it.copy(isDriveBusy = true) }
            try {
                runCatching {
                    val envelope = backupManager.createEncryptedBackup(passphrase, selection)
                    val ts = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date())
                    val uploaded = GoogleDriveBackupClient.uploadEncryptedBackup(
                        accessToken = token,
                        fileName = "kizilkan-backup-$ts.kzbak",
                        encryptedEnvelopeJson = envelope
                    )
                    val refreshed = runCatching { GoogleDriveBackupClient.listBackups(token) }
                        .getOrDefault(listOf(uploaded) + _catalogState.value.driveBackups)
                    _catalogState.update { it.copy(driveBackups = refreshed, isDriveBusy = false) }
                    showToast("Şifreli yedek Google Drive'a yüklendi: ${uploaded.name}")
                }.onFailure { err ->
                    _catalogState.update { it.copy(isDriveBusy = false) }
                    showToast("Drive yükleme hatası: ${err.message}")
                }
            } finally {
                KeepAlive.release(keepAliveToken)
            }
        }
    }

    fun restoreBackupFromDrive(file: DriveBackupFile, passphrase: String, selection: BackupSelection) {
        val token = driveAccessToken
        if (token.isBlank()) {
            showToast("Önce Google Drive hesabınızı bağlayın.")
            return
        }
        if (passphrase.length < 4) {
            showToast("Geri yüklemek için yedekleme parolasını girin.")
            return
        }
        viewModelScope.launch {
            val keepAliveToken = KeepAlive.acquire(getApplication(), "Google Drive yedeği geri yükleniyor…")
            _catalogState.update { it.copy(isDriveBusy = true) }
            try {
                runCatching {
                    val envelope = GoogleDriveBackupClient.downloadBackup(token, file.id)
                    val summary = backupManager.restoreEncryptedBackup(envelope, passphrase, selection)
                    _catalogState.update { it.copy(isDriveBusy = false) }
                    showToast("Drive yedeği geri yüklendi: ${summary.playlistsCount} liste, ${summary.groupsCount} özel grup")
                }.onFailure { err ->
                    _catalogState.update { it.copy(isDriveBusy = false) }
                    showToast("Drive geri yükleme hatası: ${err.message}")
                }
            } finally {
                KeepAlive.release(keepAliveToken)
            }
        }
    }

    // --- Phone <-> TV Playlist Transfer Import & Drive Inbox ---

    fun importTransferredPlaylists(items: List<PlaylistTransferItem>, onDone: () -> Unit = {}) {
        if (items.isEmpty()) return
        launchTrackedImport("transfer_import", "Aktarılan ${items.size} liste içe aktarılıyor…") {
            _catalogState.update {
                it.copy(
                    isImporting = true,
                    importProgress = ImportProgress("Aktarılan ${items.size} liste içe aktarılıyor…", 0, 5, 0)
                )
            }
            var importedCount = 0
            var lastPlaylistId = ""
            for ((idx, item) in items.withIndex()) {
                val backups = HttpClients.parseStringList(item.backupHostsJson)
                val headers = HttpClients.parseHeadersMap(item.customHeadersJson)
                runCatching {
                    val pl = when (item.source) {
                        "xtream" -> catalogRepo.addOrRefreshXtream(
                            existingId = null,
                            name = item.name,
                            host = item.url,
                            username = item.username,
                            password = item.password,
                            backupHosts = backups,
                            customHeaders = headers,
                            epgUrl = item.epgUrl,
                            onProgress = { p -> _catalogState.update { it.copy(importProgress = p) } }
                        )
                        "m3u_url" -> catalogRepo.addOrRefreshM3uUrl(
                            existingId = null,
                            name = item.name,
                            url = item.url,
                            backupHosts = backups,
                            customHeaders = headers,
                            epgUrl = item.epgUrl,
                            onProgress = { p -> _catalogState.update { it.copy(importProgress = p) } }
                        )
                        "stalker" -> {
                            val (plEntity, session) = catalogRepo.addOrRefreshStalkerLiveFirst(
                                existingId = null,
                                name = item.name,
                                portal = item.stalkerPortal,
                                mac = item.stalkerMac,
                                profile = item.stalkerProfile.ifBlank { "MAG254" },
                                backupPortals = backups,
                                onProgress = { p -> _catalogState.update { it.copy(importProgress = p) } }
                            )
                            launchStalkerEnrichment(plEntity.id, session)
                            plEntity
                        }
                        else -> null
                    }
                    if (pl != null) {
                        recordPlaylistAddedAt(pl.id)
                        importedCount++
                        lastPlaylistId = pl.id
                    }
                }.onFailure { err ->
                    showToast("${item.name} (${idx + 1}/${items.size}) eklenemedi: ${err.message}")
                }
            }
            if (lastPlaylistId.isNotBlank()) selectPlaylist(lastPlaylistId)
            if (importedCount > 0) {
                showToast("$importedCount oynatma listesi başarıyla aktarıldı!")
                onDone()
            }
        }
    }

    fun refreshDriveTransferInbox() {
        val token = driveAccessToken
        if (token.isBlank()) return
        viewModelScope.launch {
            _catalogState.update { it.copy(isDriveBusy = true) }
            runCatching {
                val files = GoogleDriveBackupClient.listTransferInbox(token)
                _catalogState.update { it.copy(driveTransferFiles = files, isDriveBusy = false) }
            }.onFailure { err ->
                _catalogState.update { it.copy(isDriveBusy = false) }
                showToast("Drive gelen kutusu okunamadı: ${err.message}")
            }
        }
    }

    fun sendPlaylistsToDriveInbox(selectedPlaylists: List<PlaylistEntity>, passphrase: String) {
        val token = driveAccessToken
        if (token.isBlank()) {
            showToast("Önce Google Drive hesabınızı bağlayın.")
            return
        }
        viewModelScope.launch {
            _catalogState.update { it.copy(isDriveBusy = true) }
            runCatching {
                val bundle = PlaylistTransferCrypto.fromPlaylists(
                    selectedPlaylists,
                    LanNsdDiscovery.friendlyDeviceName()
                )
                val code = PlaylistTransferCrypto.encryptToCode(bundle, passphrase)
                val ts = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date())
                val uploaded = GoogleDriveBackupClient.uploadTransferInbox(
                    accessToken = token,
                    fileName = "kizilkan-transfer-$ts.kztx",
                    encryptedCode = code
                )
                val refreshed = runCatching { GoogleDriveBackupClient.listTransferInbox(token) }
                    .getOrDefault(listOf(uploaded) + _catalogState.value.driveTransferFiles)
                _catalogState.update { it.copy(driveTransferFiles = refreshed, isDriveBusy = false) }
                showToast("${bundle.items.size} liste şifrelenip Drive Gelen Kutusuna gönderildi.")
            }.onFailure { err ->
                _catalogState.update { it.copy(isDriveBusy = false) }
                showToast("Drive gönderim hatası: ${err.message}")
            }
        }
    }

    fun receivePlaylistsFromDriveInbox(
        file: DriveBackupFile,
        passphrase: String,
        deleteAfter: Boolean,
        onDecrypted: (PlaylistTransferBundle) -> Unit
    ) {
        val token = driveAccessToken
        if (token.isBlank()) {
            showToast("Önce Google Drive hesabınızı bağlayın.")
            return
        }
        viewModelScope.launch {
            _catalogState.update { it.copy(isDriveBusy = true) }
            runCatching {
                val code = GoogleDriveBackupClient.downloadBackup(token, file.id)
                val bundle = PlaylistTransferCrypto.decryptFromCode(code, passphrase)
                if (deleteAfter) {
                    runCatching { GoogleDriveBackupClient.deleteFile(token, file.id) }
                    val remaining = _catalogState.value.driveTransferFiles.filterNot { it.id == file.id }
                    _catalogState.update { it.copy(driveTransferFiles = remaining) }
                }
                _catalogState.update { it.copy(isDriveBusy = false) }
                onDecrypted(bundle)
            }.onFailure { err ->
                _catalogState.update { it.copy(isDriveBusy = false) }
                showToast("Drive paketi çözülemedi: ${err.message}")
            }
        }
    }

    // --- Firebase RTDB DNS Directory & Single Xtream / Single STB Discovery ---

    private var firebaseDiscoveryJob: Job? = null
    @Volatile
    private var firebaseDiscoveryPaused: Boolean = false

    fun setBulkAccountAddEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.update { it.copy(bulkAccountAddEnabled = enabled) }
            showToast(if (enabled) "Çoklu hesap ekleme modu etkinleştirildi." else "Çoklu hesap ekleme modu pasif hale getirildi.")
        }
    }

    fun setFirebaseCodeSourceUrl(url: String) {
        val clean = FirebaseDnsDirectory.trimBase(url).ifBlank { FirebaseDnsDirectory.DEFAULT_CODE_SOURCE }
        viewModelScope.launch {
            prefs.update { it.copy(firebaseCodeSourceUrl = clean) }
            _catalogState.update { it.copy(firebaseDirectory = emptyList()) }
            loadFirebasePanelDirectory(forceRefresh = true)
        }
    }

    fun loadFirebasePanelDirectory(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            _catalogState.update { it.copy(isLoadingFirebaseDirectory = true) }
            runCatching {
                val src = settings.value.firebaseCodeSourceUrl
                FirebaseDnsClient.fetchPanelDirectoryWithStats(getApplication(), src, forceRefresh)
            }.onSuccess { (list, stats) ->
                _catalogState.update {
                    it.copy(
                        firebaseDirectory = list,
                        firebaseDirectoryStats = stats,
                        isLoadingFirebaseDirectory = false
                    )
                }
            }.onFailure { err ->
                _catalogState.update { it.copy(isLoadingFirebaseDirectory = false) }
                showToast("Firebase rehberi yüklenemedi: ${err.message}")
            }
        }
    }

    fun toggleFirebaseDiscoveryPause() {
        firebaseDiscoveryPaused = !firebaseDiscoveryPaused
        _catalogState.update { st ->
            st.copy(firebaseDiscoveryProgress = st.firebaseDiscoveryProgress?.copy(isPaused = firebaseDiscoveryPaused))
        }
    }

    fun cancelFirebaseDiscovery() {
        firebaseDiscoveryPaused = false
        firebaseDiscoveryJob?.cancel()
        firebaseDiscoveryJob = null
        _catalogState.update {
            it.copy(isFirebaseDiscovering = false, firebaseDiscoveryProgress = null)
        }
        showToast("Firebase DNS araması durduruldu.")
    }

    fun startFirebaseSingleXtreamDiscovery(
        mode: SingleDiscoveryMode,
        scope: DirectoryScope,
        panelCode: String,
        selectedPanels: List<DirectoryPanel>,
        selectedHostsOverride: List<String>?,
        username: String,
        password: String,
        speed: ScanSpeedProfile
    ) {
        firebaseDiscoveryJob?.cancel()
        firebaseDiscoveryPaused = false
        firebaseDiscoveryJob = viewModelScope.launch {
            _catalogState.update {
                it.copy(
                    isFirebaseDiscovering = true,
                    firebaseXtreamMatches = emptyList(),
                    firebaseDiscoveryProgress = DiscoveryProgress(currentLabel = "Firebase rehberi hazırlanıyor…")
                )
            }
            runCatching {
                val srcUrl = settings.value.firebaseCodeSourceUrl
                val targetPanels: List<DirectoryPanel> = when (mode) {
                    SingleDiscoveryMode.CODE -> {
                        val dir = _catalogState.value.firebaseDirectory.ifEmpty {
                            runCatching {
                                val (list, stats) = FirebaseDnsClient.fetchPanelDirectoryWithStats(getApplication(), srcUrl, false)
                                _catalogState.update { it.copy(firebaseDirectory = list, firebaseDirectoryStats = stats) }
                                list
                            }.getOrDefault(emptyList())
                        }
                        val wanted = FirebaseDnsDirectory.panelNameKey(panelCode)
                        val foundInDir = dir.firstOrNull { p ->
                            p.codes.any { FirebaseDnsDirectory.panelNameKey(it) == wanted }
                        }
                        if (foundInDir != null) {
                            listOf(foundInDir)
                        } else {
                            val pName = FirebaseDnsClient.resolvePanelName(srcUrl, panelCode)
                            val (hosts, ua) = FirebaseDnsClient.resolvePanelRecordMeta(srcUrl, pName)
                            listOf(
                                DirectoryPanel(
                                    panelName = pName,
                                    directoryKey = FirebaseDnsDirectory.panelNameKey(pName),
                                    code = panelCode.trim(),
                                    codes = listOf(panelCode.trim()),
                                    hosts = hosts,
                                    userAgent = ua,
                                    sources = listOf(PanelOrigin(DirectorySource.SPLAYER, srcUrl, pName, panelCode.trim(), hosts))
                                )
                            )
                        }
                    }
                    SingleDiscoveryMode.DIRECTORY -> {
                        if (selectedPanels.isEmpty()) throw IllegalArgumentException("Lütfen rehberden en az bir panel seçin.")
                        if (selectedPanels.size == 1 && !selectedHostsOverride.isNullOrEmpty()) {
                            listOf(selectedPanels.first().copy(hosts = selectedHostsOverride))
                        } else {
                            selectedPanels
                        }
                    }
                    SingleDiscoveryMode.AUTO -> {
                        if (selectedPanels.isNotEmpty()) {
                            if (selectedPanels.size == 1 && !selectedHostsOverride.isNullOrEmpty()) {
                                listOf(selectedPanels.first().copy(hosts = selectedHostsOverride))
                            } else {
                                selectedPanels
                            }
                        } else {
                            val dir = _catalogState.value.firebaseDirectory.ifEmpty {
                                val (list, stats) = FirebaseDnsClient.fetchPanelDirectoryWithStats(getApplication(), srcUrl, false)
                                _catalogState.update { it.copy(firebaseDirectory = list, firebaseDirectoryStats = stats) }
                                list
                            }
                            FirebaseDnsDirectory.filterDirectory(dir, scope, "")
                        }
                    }
                }

                val matches = FirebaseDnsClient.discoverSingleXtream(
                    panels = targetPanels,
                    username = username,
                    password = password,
                    speed = speed,
                    isPaused = { firebaseDiscoveryPaused },
                    onMatchFound = { found ->
                        _catalogState.update { cur ->
                            val without = cur.firebaseXtreamMatches.filterNot {
                                it.panelName == found.panelName && it.server.equals(found.server, ignoreCase = true)
                            }
                            cur.copy(firebaseXtreamMatches = without + found)
                        }
                    },
                    onMatchUpdated = { updated ->
                        _catalogState.update { cur ->
                            val list = cur.firebaseXtreamMatches.map {
                                if (it.panelName == updated.panelName && it.server.equals(updated.server, ignoreCase = true)) updated else it
                            }
                            cur.copy(firebaseXtreamMatches = list)
                        }
                    },
                    onProgress = { prog ->
                        _catalogState.update { it.copy(firebaseDiscoveryProgress = prog) }
                    }
                )
                _catalogState.update {
                    it.copy(
                        isFirebaseDiscovering = false,
                        firebaseDiscoveryProgress = null,
                        firebaseXtreamMatches = matches
                    )
                }
                if (matches.isEmpty()) {
                    showToast("Bu bilgiler seçilen Firebase DNS adreslerinde doğrulanamadı.")
                } else {
                    showToast("${matches.size} geçerli Xtream eşleşmesi bulundu. Eklemek istediğinizi seçin.")
                }
            }.onFailure { err ->
                if (err !is kotlinx.coroutines.CancellationException) {
                    _catalogState.update { it.copy(isFirebaseDiscovering = false, firebaseDiscoveryProgress = null) }
                    showToast("Xtream doğrulama hatası: ${err.message}")
                }
            }
        }
    }

    fun startFirebaseSingleStbDiscovery(
        mode: StbAddMode,
        scope: DirectoryScope,
        panelCode: String,
        selectedPanels: List<DirectoryPanel>,
        selectedHostsOverride: List<String>?,
        macAddress: String,
        profile: String,
        speed: ScanSpeedProfile
    ) {
        firebaseDiscoveryJob?.cancel()
        firebaseDiscoveryPaused = false
        firebaseDiscoveryJob = viewModelScope.launch {
            _catalogState.update {
                it.copy(
                    isFirebaseDiscovering = true,
                    firebaseStbMatches = emptyList(),
                    firebaseDiscoveryProgress = DiscoveryProgress(currentLabel = "Firebase STB rehberi hazırlanıyor…")
                )
            }
            runCatching {
                val srcUrl = settings.value.firebaseCodeSourceUrl
                val targetPanels: List<DirectoryPanel> = when (mode) {
                    StbAddMode.CODE -> {
                        val dir = _catalogState.value.firebaseDirectory.ifEmpty {
                            runCatching {
                                val (list, stats) = FirebaseDnsClient.fetchPanelDirectoryWithStats(getApplication(), srcUrl, false)
                                _catalogState.update { it.copy(firebaseDirectory = list, firebaseDirectoryStats = stats) }
                                list
                            }.getOrDefault(emptyList())
                        }
                        val wanted = FirebaseDnsDirectory.panelNameKey(panelCode)
                        val foundInDir = dir.firstOrNull { p ->
                            p.codes.any { FirebaseDnsDirectory.panelNameKey(it) == wanted }
                        }
                        if (foundInDir != null) {
                            listOf(foundInDir)
                        } else {
                            val pName = FirebaseDnsClient.resolvePanelName(srcUrl, panelCode)
                            val (hosts, ua) = FirebaseDnsClient.resolvePanelRecordMeta(srcUrl, pName)
                            listOf(
                                DirectoryPanel(
                                    panelName = pName,
                                    directoryKey = FirebaseDnsDirectory.panelNameKey(pName),
                                    code = panelCode.trim(),
                                    codes = listOf(panelCode.trim()),
                                    hosts = hosts,
                                    userAgent = ua,
                                    sources = listOf(PanelOrigin(DirectorySource.SPLAYER, srcUrl, pName, panelCode.trim(), hosts))
                                )
                            )
                        }
                    }
                    StbAddMode.DIRECTORY -> {
                        if (selectedPanels.isEmpty()) throw IllegalArgumentException("Lütfen rehberden en az bir panel seçin.")
                        if (selectedPanels.size == 1 && !selectedHostsOverride.isNullOrEmpty()) {
                            listOf(selectedPanels.first().copy(hosts = selectedHostsOverride))
                        } else {
                            selectedPanels
                        }
                    }
                    StbAddMode.AUTO -> {
                        if (selectedPanels.isNotEmpty()) {
                            if (selectedPanels.size == 1 && !selectedHostsOverride.isNullOrEmpty()) {
                                listOf(selectedPanels.first().copy(hosts = selectedHostsOverride))
                            } else {
                                selectedPanels
                            }
                        } else {
                            val dir = _catalogState.value.firebaseDirectory.ifEmpty {
                                val (list, stats) = FirebaseDnsClient.fetchPanelDirectoryWithStats(getApplication(), srcUrl, false)
                                _catalogState.update { it.copy(firebaseDirectory = list, firebaseDirectoryStats = stats) }
                                list
                            }
                            FirebaseDnsDirectory.filterDirectory(dir, scope, "")
                        }
                    }
                    StbAddMode.MANUAL -> emptyList()
                }

                val matches = FirebaseDnsClient.discoverSingleStb(
                    panels = targetPanels,
                    macAddress = macAddress,
                    profile = profile,
                    speed = speed,
                    isPaused = { firebaseDiscoveryPaused },
                    onMatchFound = { found ->
                        _catalogState.update { cur ->
                            val without = cur.firebaseStbMatches.filterNot {
                                it.panelName == found.panelName && it.portalBase.equals(found.portalBase, ignoreCase = true)
                            }
                            cur.copy(firebaseStbMatches = without + found)
                        }
                    },
                    onMatchUpdated = { updated ->
                        _catalogState.update { cur ->
                            val list = cur.firebaseStbMatches.map {
                                if (it.panelName == updated.panelName && it.portalBase.equals(updated.portalBase, ignoreCase = true)) updated else it
                            }
                            cur.copy(firebaseStbMatches = list)
                        }
                    },
                    onProgress = { prog ->
                        _catalogState.update { it.copy(firebaseDiscoveryProgress = prog) }
                    }
                )
                _catalogState.update {
                    it.copy(
                        isFirebaseDiscovering = false,
                        firebaseDiscoveryProgress = null,
                        firebaseStbMatches = matches
                    )
                }
                if (matches.isEmpty()) {
                    showToast("Bu MAC adresi seçilen Firebase panellerinde doğrulanamadı.")
                } else {
                    showToast("${matches.size} geçerli tekli STB eşleşmesi bulundu. Eklemek istediğinizi seçin.")
                }
            }.onFailure { err ->
                if (err !is kotlinx.coroutines.CancellationException) {
                    _catalogState.update { it.copy(isFirebaseDiscovering = false, firebaseDiscoveryProgress = null) }
                    showToast("STB doğrulama hatası: ${err.message}")
                }
            }
        }
    }

    fun confirmAddFirebaseXtreamMatch(
        match: XtreamDiscoveryMatch,
        customName: String,
        username: String,
        password: String,
        bypassDuplicateCheck: Boolean = false,
        onComplete: () -> Unit = {}
    ) {
        val binding = ServerCodeBinding(
            panelName = match.panelName,
            code = match.code,
            codeSource = settings.value.firebaseCodeSourceUrl,
            sources = match.sources,
            preferredServer = match.server,
            validatedHosts = listOf(match.server),
            autoResolve = true,
            allowDirectoryAlternatives = true,
            userAgent = match.userAgent
        )
        if (!bypassDuplicateCheck) {
            viewModelScope.launch(Dispatchers.IO) {
                val dup = mergeManager.findDuplicateCandidateForAdd("xtream", match.server, username, password, "")
                if (dup != null) {
                    _catalogState.update {
                        it.copy(
                            pendingDuplicateAdd = PendingDuplicateAdd(
                                existingPlaylist = dup,
                                newHost = match.server,
                                source = "xtream",
                                onAppendBackupDns = {
                                    viewModelScope.launch(Dispatchers.IO) {
                                        val updated = mergeManager.appendBackupDnsToExisting(dup.id, match.server, binding)
                                        selectPlaylist(updated.id)
                                        _catalogState.update { st -> st.copy(firebaseXtreamMatches = emptyList()) }
                                        showToast("Yedek DNS ve panel kaynağı mevcut hesaba (${updated.name}) eklendi.")
                                        launch(Dispatchers.Main) { onComplete() }
                                    }
                                },
                                onAddSeparately = {
                                    confirmAddFirebaseXtreamMatch(match, customName, username, password, bypassDuplicateCheck = true, onComplete = onComplete)
                                }
                            )
                        )
                    }
                    return@launch
                }
                launch(Dispatchers.Main) {
                    confirmAddFirebaseXtreamMatch(match, customName, username, password, bypassDuplicateCheck = true, onComplete = onComplete)
                }
            }
            return
        }

        launchTrackedImport("fb_xtream_${UUID.randomUUID().toString().take(8)}", "Firebase Xtream ekleniyor: ${match.panelName}") {
            _catalogState.update { it.copy(importProgress = ImportProgress("Firebase Xtream hesabı ekleniyor…", 0, 2, 0)) }
            runCatching {
                val pl = catalogRepo.addOrRefreshXtream(
                    existingId = null,
                    name = customName.ifBlank { match.panelName },
                    host = match.server,
                    username = username,
                    password = password,
                    backupHosts = match.sources.flatMap { it.hosts }.filterNot { it.equals(match.server, true) }.distinct().take(6),
                    serverCodeBinding = binding,
                    onProgress = { p -> _catalogState.update { it.copy(importProgress = p) } }
                )
                recordPlaylistAddedAt(pl.id)
                selectPlaylist(pl.id)
                _catalogState.update { it.copy(firebaseXtreamMatches = emptyList()) }
                showToast("${pl.name}: ${pl.liveCount} canlı, ${pl.vodCount} film, ${pl.seriesCount} dizi yüklendi (DNS Self-Heal aktif)")
                onComplete()
            }.onFailure { err ->
                showToast("Xtream ekleme hatası: ${err.message}")
            }
        }
    }

    fun confirmAddFirebaseStbMatch(
        match: StbDiscoveryMatch,
        customName: String,
        bypassDuplicateCheck: Boolean = false,
        onComplete: () -> Unit = {}
    ) {
        val binding = ServerCodeBinding(
            panelName = match.panelName,
            code = match.code,
            codeSource = settings.value.firebaseCodeSourceUrl,
            sources = match.sources,
            preferredServer = match.portalBase,
            validatedHosts = listOf(match.portalBase),
            autoResolve = true,
            allowDirectoryAlternatives = true,
            userAgent = match.userAgent
        )
        if (!bypassDuplicateCheck) {
            viewModelScope.launch(Dispatchers.IO) {
                val dup = mergeManager.findDuplicateCandidateForAdd("stalker", match.portalBase, "", "", match.mac)
                if (dup != null) {
                    _catalogState.update {
                        it.copy(
                            pendingDuplicateAdd = PendingDuplicateAdd(
                                existingPlaylist = dup,
                                newHost = match.portalBase,
                                source = "stalker",
                                onAppendBackupDns = {
                                    viewModelScope.launch(Dispatchers.IO) {
                                        val updated = mergeManager.appendBackupDnsToExisting(dup.id, match.portalBase, binding)
                                        selectPlaylist(updated.id)
                                        _catalogState.update { st -> st.copy(firebaseStbMatches = emptyList()) }
                                        showToast("Yedek MAG DNS ve panel kaynağı mevcut hesaba (${updated.name}) eklendi.")
                                        launch(Dispatchers.Main) { onComplete() }
                                    }
                                },
                                onAddSeparately = {
                                    confirmAddFirebaseStbMatch(match, customName, bypassDuplicateCheck = true, onComplete = onComplete)
                                }
                            )
                        )
                    }
                    return@launch
                }
                launch(Dispatchers.Main) {
                    confirmAddFirebaseStbMatch(match, customName, bypassDuplicateCheck = true, onComplete = onComplete)
                }
            }
            return
        }

        launchTrackedImport("fb_stb_${UUID.randomUUID().toString().take(8)}", "Firebase STB (MAG) ekleniyor: ${match.panelName}") {
            _catalogState.update { it.copy(importProgress = ImportProgress("Firebase STB (MAG) hesabı ekleniyor…", 0, 5, 0)) }
            runCatching {
                val (pl, session) = catalogRepo.addOrRefreshStalkerLiveFirst(
                    existingId = null,
                    name = customName.ifBlank { match.panelName },
                    portal = match.portalBase,
                    mac = match.mac,
                    profile = match.profile,
                    backupPortals = match.sources.flatMap { it.hosts }.filterNot { it.equals(match.portalBase, true) }.distinct().take(6),
                    serverCodeBinding = binding,
                    onProgress = { p -> _catalogState.update { it.copy(importProgress = p) } }
                )
                recordPlaylistAddedAt(pl.id)
                selectPlaylist(pl.id)
                _catalogState.update { it.copy(firebaseStbMatches = emptyList()) }
                showToast("${pl.name}: ${pl.liveCount} canlı kanal hazır (DNS Self-Heal aktif). Film/Dizi arka planda yükleniyor…")
                launchStalkerEnrichment(pl.id, session)
                onComplete()
            }.onFailure { err ->
                showToast("STB ekleme hatası: ${err.message}")
            }
        }
    }

    // --- Phase 6: Bulk MAG (3-Phase) & Bulk Xtream Scan Orchestration + Checkpoints ---

    private suspend fun resolveServerCodesToHosts(rawCodes: String): List<String> {
        val codes = rawCodes
            .split(',', ';', '\n', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (codes.isEmpty()) return emptyList()

        val srcUrl = settings.value.firebaseCodeSourceUrl
        val dir = _catalogState.value.firebaseDirectory.ifEmpty {
            runCatching {
                val (list, stats) = FirebaseDnsClient.fetchPanelDirectoryWithStats(getApplication(), srcUrl, false)
                _catalogState.update { it.copy(firebaseDirectory = list, firebaseDirectoryStats = stats) }
                list
            }.getOrDefault(emptyList())
        }

        val resolved = linkedSetOf<String>()
        for (code in codes) {
            val wantedKey = FirebaseDnsDirectory.panelNameKey(code)
            val fromDir = dir.filter { p ->
                p.codes.any { FirebaseDnsDirectory.panelNameKey(it) == wantedKey } ||
                    FirebaseDnsDirectory.panelNameKey(p.code) == wantedKey ||
                    FirebaseDnsDirectory.panelNameKey(p.panelName) == wantedKey
            }
            if (fromDir.isNotEmpty()) {
                fromDir.forEach { p -> resolved.addAll(p.hosts) }
            } else {
                runCatching {
                    val pName = FirebaseDnsClient.resolvePanelName(srcUrl, code)
                    val (hosts, _) = FirebaseDnsClient.resolvePanelRecordMeta(srcUrl, pName)
                    resolved.addAll(hosts)
                }
            }
        }
        return resolved.toList()
    }

    fun startBulkMagScan(
        portals: List<String>,
        macs: List<String>,
        explicitPairs: List<Pair<String, String>> = emptyList(),
        scope: MagDiscoveryScope = MagDiscoveryScope.FALLBACK,
        budget: MagBudgetProfile = MagBudgetProfile.BALANCED,
        concurrency: Int = 10,
        manualSelection: Boolean = false,
        useProxyPool: Boolean = false,
        verifyFirstFrame: Boolean = false,
        preferredProfile: String = "MAG254",
        serverCode: String = ""
    ) {
        bulkMagJob?.cancel()
        bulkMagJob = viewModelScope.launch {
            val codeHosts = if (serverCode.isNotBlank()) resolveServerCodesToHosts(serverCode) else emptyList()
            val mergedPortals = (portals + codeHosts).distinct()
            if (serverCode.isNotBlank() && mergedPortals.isEmpty()) {
                showToast("Sunucu kodu '$serverCode' için DNS/portal bulunamadı.")
                return@launch
            }
            bulkScanEngine.startBulkMagScan(
                portalsInput = mergedPortals,
                macsInput = macs,
                explicitPairs = explicitPairs,
                scope = scope,
                budgetProfile = budget,
                concurrency = concurrency,
                manualSelectionMode = manualSelection,
                useProxyPool = useProxyPool,
                verifyFirstFrame = verifyFirstFrame,
                preferredProfile = preferredProfile
            )
        }
    }

    fun proceedBulkMagSelectedCandidates() {
        bulkMagJob?.cancel()
        bulkMagJob = viewModelScope.launch {
            bulkScanEngine.proceedWithSelectedMagCandidates()
        }
    }

    fun retryUncertainBulkMag() {
        bulkMagJob?.cancel()
        bulkMagJob = viewModelScope.launch {
            bulkScanEngine.retryUncertainMagResults()
        }
    }

    fun stopBulkMagScan() {
        bulkMagJob?.cancel()
    }

    fun importSelectedBulkMagResults(items: List<MagBulkResultItem>, onDone: () -> Unit = {}) {
        if (items.isEmpty()) return
        // Strict constraint: NEVER wrap bulk scan/import in KeepAliveService
        launchTrackedImport("bulk_mag_import", "Seçili ${items.size} MAG hesabı ekleniyor…", useKeepAlive = false) {
            var added = 0
            _catalogState.update { it.copy(importProgress = ImportProgress("Seçili MAG hesapları ekleniyor (0/${items.size})…", 0, 5, 0)) }
            for ((idx, item) in items.withIndex()) {
                runCatching {
                    val (pl, session) = catalogRepo.addOrRefreshStalkerLiveFirst(
                        existingId = null,
                        name = "MAG ${item.mac.takeLast(5)}",
                        portal = item.endpoint,
                        mac = item.mac,
                        profile = item.profile,
                        discoveryScope = MagDiscoveryScope.EXACT,
                        onProgress = { p ->
                            _catalogState.update {
                                it.copy(importProgress = p.copy(stage = "[${idx + 1}/${items.size}] ${p.stage}"))
                            }
                        }
                    )
                    added++
                    recordPlaylistAddedAt(pl.id)
                    selectPlaylist(pl.id)
                    launchStalkerEnrichment(pl.id, session)
                }
            }
            showToast("$added/${items.size} MAG hesabı listeye eklendi")
            if (added > 0) onDone()
        }
    }

    fun startBulkXtreamScan(
        candidates: List<XtreamBulkCandidate>,
        selectedDirectoryHosts: List<String> = emptyList(),
        concurrency: Int = 12,
        timeoutSec: Long = 8L,
        useProxyPool: Boolean = false,
        verifyFirstFrame: Boolean = false,
        serverCode: String = ""
    ) {
        bulkXtreamJob?.cancel()
        bulkXtreamJob = viewModelScope.launch {
            val codeHosts = if (serverCode.isNotBlank()) resolveServerCodesToHosts(serverCode) else emptyList()
            val effectiveHosts = (selectedDirectoryHosts + codeHosts).distinct()
            if (serverCode.isNotBlank() && effectiveHosts.isEmpty() && candidates.all { it.needsFirebaseLookup }) {
                showToast("Sunucu kodu '$serverCode' için DNS bulunamadı.")
                return@launch
            }
            if (candidates.any { it.needsFirebaseLookup } && effectiveHosts.isEmpty() && _catalogState.value.firebaseDirectory.isEmpty()) {
                runCatching {
                    val (panels, stats) = FirebaseDnsClient.fetchPanelDirectoryWithStats(
                        getApplication(),
                        settings.value.firebaseCodeSourceUrl,
                        forceRefresh = false
                    )
                    _catalogState.update { it.copy(firebaseDirectory = panels, firebaseDirectoryStats = stats) }
                }
            }
            bulkScanEngine.startBulkXtreamScan(
                candidates = candidates,
                firebaseDirectory = _catalogState.value.firebaseDirectory,
                selectedDirectoryHosts = effectiveHosts,
                concurrency = concurrency,
                timeoutSec = timeoutSec,
                useProxyPool = useProxyPool,
                verifyFirstFrame = verifyFirstFrame
            )
        }
    }

    fun retryFailedBulkXtream() {
        bulkXtreamJob?.cancel()
        bulkXtreamJob = viewModelScope.launch {
            bulkScanEngine.retryFailedXtreamResults()
        }
    }

    fun stopBulkXtreamScan() {
        bulkXtreamJob?.cancel()
    }

    fun importSelectedBulkXtreamResults(items: List<XtreamBulkResultItem>, onDone: () -> Unit = {}) {
        if (items.isEmpty()) return
        // Strict constraint: NEVER wrap bulk scan/import in KeepAliveService
        launchTrackedImport("bulk_xtream_import", "Seçili ${items.size} Xtream hesabı ekleniyor…", useKeepAlive = false) {
            var added = 0
            _catalogState.update { it.copy(importProgress = ImportProgress("Seçili Xtream hesapları ekleniyor (0/${items.size})…", 0, 5, 0)) }
            for ((idx, item) in items.withIndex()) {
                runCatching {
                    val pl = catalogRepo.addOrRefreshXtream(
                        existingId = null,
                        name = item.displayName.ifBlank { item.username },
                        host = item.resolvedHost,
                        username = item.username,
                        password = item.password,
                        onProgress = { p ->
                            _catalogState.update {
                                it.copy(importProgress = p.copy(stage = "[${idx + 1}/${items.size}] ${p.stage}"))
                            }
                        }
                    )
                    added++
                    recordPlaylistAddedAt(pl.id)
                    selectPlaylist(pl.id)
                }
            }
            showToast("$added/${items.size} Xtream hesabı listeye eklendi")
            if (added > 0) onDone()
        }
    }

    fun resumeScanSession(session: ScanSessionEntity) {
        if (session.scanType == "mag_bulk") {
            bulkMagJob?.cancel()
            bulkMagJob = viewModelScope.launch { bulkScanEngine.resumeCheckpoint(session) }
        } else {
            bulkXtreamJob?.cancel()
            bulkXtreamJob = viewModelScope.launch { bulkScanEngine.resumeCheckpoint(session) }
        }
    }

    fun deleteScanSession(sessionId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.scanSessionDao().deleteById(sessionId)
        }
    }

    private fun sha256(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    override fun onCleared() {
        super.onCleared()
        activeImportJobs.values.forEach { it.cancel() }
        activeImportJobs.clear()
        stalkerEnrichJobs.values.forEach { it.cancel() }
        stalkerEnrichJobs.clear()
        firebaseDiscoveryJob?.cancel()
        bulkMagJob?.cancel()
        bulkXtreamJob?.cancel()
        playbackCoordinator.releaseAll()
    }

    companion object {
        const val CUSTOM_GROUP_PREFIX = "__GROUP__:"
    }
}
