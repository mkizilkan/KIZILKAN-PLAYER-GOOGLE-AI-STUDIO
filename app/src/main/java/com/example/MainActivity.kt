package com.example

import android.Manifest
import android.app.PictureInPictureParams
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.KeyEvent
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.data.db.DatabaseGate
import com.example.data.db.DatabaseGateState
import com.example.data.db.MediaItemEntity
import com.example.data.db.PlaylistEntity
import com.example.data.prefs.AutoRefreshIntervals
import com.example.data.prefs.ColoredKey
import com.example.data.prefs.ColoredRemoteAction
import com.example.data.prefs.TvLayoutMode
import com.example.data.prefs.TvModeOverride
import com.example.ui.mobile.MobileHomeScreen
import com.example.ui.player.PlayerOverlay
import com.example.ui.screens.AddPlaylistScreen
import com.example.ui.screens.CatchupArchiveScreen
import com.example.ui.screens.ChannelActionSheetDialog
import com.example.ui.screens.CustomGroupDialog
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.EditPlaylistScreen
import com.example.ui.screens.EpgTimelineScreen
import com.example.ui.screens.GlobalSearchOverlay
import com.example.ui.screens.HiddenManagerScreen
import com.example.ui.screens.LinkTesterScreen
import com.example.ui.screens.MediaCenterScreen
import com.example.ui.screens.MediaDetailScreen
import com.example.ui.screens.MultiViewScreen
import com.example.ui.screens.ParentalPinModal
import com.example.ui.screens.PlaylistSelectScreen
import com.example.ui.screens.PlaylistTransferScreen
import com.example.ui.screens.ProfileSelectScreen
import com.example.ui.screens.CategorizedSettingsScreen
import com.example.ui.screens.ProxyAndHealthScreen
import com.example.ui.screens.RecordingsScreen
import com.example.ui.screens.StatsScreen
import com.example.ui.screens.WelcomeWizardScreen
import com.example.ui.theme.KizilkanTheme
import com.example.ui.theme.LocalKizilkanPalette
import com.example.ui.tv.LocalTvFocusMemory
import com.example.ui.tv.RemoteKeyAction
import com.example.ui.tv.RemoteKeyDispatcher
import com.example.ui.tv.TvClassicHomeScreen
import com.example.ui.tv.TvHomeScreen
import com.example.ui.viewmodel.AppSection
import com.example.ui.viewmodel.MainViewModel
import com.example.util.ShortcutHelper

enum class ActiveModalRoute {
    NONE,
    ADD_PLAYLIST,
    PLAYLIST_SELECT,
    EDIT_PLAYLIST,
    HIDDEN_MANAGER,
    DOWNLOADS,
    RECORDINGS,
    LINK_TESTER,
    SETTINGS,
    EPG,
    LOCAL_MEDIA,
    PROFILE_SELECT,
    STATS,
    PROXY_HEALTH,
    MULTI_VIEW,
    CATCHUP_ARCHIVE,
    WELCOME_WIZARD,
    PLAYLIST_TRANSFER
}

class MainActivity : AppCompatActivity() {
    private var mainViewModelRef: MainViewModel? = null
    private var pendingShortcutIntent by mutableStateOf<Intent?>(null)
    private var pendingShortcutRoute by mutableStateOf<ActiveModalRoute?>(null)

    private fun resolveViewModel(): MainViewModel {
        mainViewModelRef?.let { return it }
        return ViewModelProvider(this)[MainViewModel::class.java].also { vm ->
            mainViewModelRef = vm
            pendingShortcutIntent?.let {
                pendingShortcutIntent = null
                dispatchShortcutToViewModel(vm, it)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        val hardwareIsTv = detectTvDevice(this)
        val isRobolectric = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
        pendingShortcutIntent = intent

        setContent {
            val scope = rememberCoroutineScope()
            var dbGateState by remember {
                mutableStateOf<DatabaseGateState>(
                    if (isRobolectric) DatabaseGate.verifySync(applicationContext) else DatabaseGateState.Checking
                )
            }

            if (!isRobolectric) {
                LaunchedEffect(Unit) {
                    if (dbGateState is DatabaseGateState.Checking) {
                        dbGateState = DatabaseGate.verify(applicationContext)
                    }
                }
            }

            when (val gate = dbGateState) {
                is DatabaseGateState.Checking -> {
                    KizilkanTheme(themeId = "turkish_flag", isTvMode = hardwareIsTv) {
                        KizilkanSplashScreen()
                    }
                }
                is DatabaseGateState.Failed -> {
                    KizilkanTheme(themeId = "turkish_flag", isTvMode = hardwareIsTv) {
                        DatabaseRecoveryScreen(
                            failed = gate,
                            onRetry = {
                                scope.launch {
                                    dbGateState = DatabaseGateState.Checking
                                    dbGateState = DatabaseGate.verify(applicationContext)
                                }
                            },
                            onBackupOnly = {
                                DatabaseGate.backupDatabaseFiles(applicationContext)
                            },
                            onBackupAndReset = {
                                val res = DatabaseGate.backupAndReset(applicationContext)
                                if (res.isSuccess) {
                                    dbGateState = DatabaseGate.verify(applicationContext)
                                }
                                res
                            },
                            onCloseApp = { finishAffinity() }
                        )
                    }
                }
                is DatabaseGateState.Ready -> {
                    val vm = remember { resolveViewModel() }
                    KizilkanAppRoot(
                        viewModel = vm,
                        hardwareIsTv = hardwareIsTv,
                        isRobolectric = isRobolectric,
                        pendingShortcutRoute = pendingShortcutRoute,
                        onConsumeShortcutRoute = { pendingShortcutRoute = null },
                        onExitApp = { finishAffinity() },
                        onEnterPiP = { enterAppPiP() },
                        onUpdatePiPAutoEnter = { autoEnter -> updatePiPParams(autoEnter) }
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        mainViewModelRef?.setAppForeground(true)
    }

    override fun onStop() {
        super.onStop()
        mainViewModelRef?.setAppForeground(false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val vm = mainViewModelRef
        if (vm != null) {
            dispatchShortcutToViewModel(vm, intent)
        } else {
            pendingShortcutIntent = intent
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val vm = mainViewModelRef ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
            vm.isPlayerOpen.value &&
            !vm.playbackState.value.isCasting &&
            !vm.settings.value.backgroundPlaybackEnabled
        ) {
            enterAppPiP()
        }
    }

    private fun buildPiPParams(autoEnter: Boolean): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
        val decor = window?.decorView
        if (decor != null && decor.width > 0 && decor.height > 0) {
            val rect = android.graphics.Rect(0, 0, decor.width, decor.height)
            builder.setSourceRectHint(rect)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    private fun updatePiPParams(autoEnter: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) {
            runCatching {
                buildPiPParams(autoEnter)?.let { setPictureInPictureParams(it) }
            }
        }
    }

    private fun enterAppPiP() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) {
            runCatching {
                val params = buildPiPParams(autoEnter = false) ?: return
                enterPictureInPictureMode(params)
            }
        }
    }

    private fun dispatchShortcutToViewModel(vm: MainViewModel, intent: Intent?) {
        when (intent?.action) {
            ShortcutHelper.ACTION_SHORTCUT_SEARCH -> {
                ShortcutHelper.reportShortcutUsed(this, ShortcutHelper.ID_SEARCH)
                vm.openSearch()
                return
            }
            ShortcutHelper.ACTION_SHORTCUT_FAVORITES -> {
                ShortcutHelper.reportShortcutUsed(this, ShortcutHelper.ID_FAVORITES)
                vm.selectSection(AppSection.FAVORITES)
                return
            }
            ShortcutHelper.ACTION_SHORTCUT_EPG -> {
                ShortcutHelper.reportShortcutUsed(this, ShortcutHelper.ID_EPG)
                vm.selectSection(AppSection.LIVE)
                pendingShortcutRoute = ActiveModalRoute.EPG
                return
            }
        }
        val plId = intent?.getStringExtra(ShortcutHelper.EXTRA_SHORTCUT_PLAYLIST_ID).orEmpty()
        val kind = intent?.getStringExtra(ShortcutHelper.EXTRA_SHORTCUT_KIND).orEmpty()
        val itemId = intent?.getStringExtra(ShortcutHelper.EXTRA_SHORTCUT_ITEM_ID).orEmpty()
        if (plId.isNotBlank() && kind.isNotBlank() && itemId.isNotBlank()) {
            vm.openShortcutChannel(plId, kind, itemId)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (RemoteKeyDispatcher.onKeyEvent(event)) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun detectTvDevice(context: Context): Boolean {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val isTvMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        val hasLeanback = context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        val noTouch = !context.packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
        return isTvMode || hasLeanback || noTouch
    }
}

@Composable
private fun KizilkanSplashScreen() {
    val palette = LocalKizilkanPalette.current
    Surface(
        color = palette.background,
        modifier = Modifier.fillMaxSize().testTag("kizilkan_splash_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_foreground),
                contentDescription = "KIZILKAN Player",
                modifier = Modifier
                    .size(80.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.primary.copy(alpha = 0.16f))
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "KIZILKAN Player",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
                color = palette.textPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelMedium,
                color = palette.primary
            )
            Spacer(Modifier.height(24.dp))
            LinearProgressIndicator(
                color = palette.primary,
                trackColor = palette.surfaceElevated,
                modifier = Modifier.fillMaxWidth(0.55f)
            )
        }
    }
}

@Composable
fun DatabaseRecoveryScreen(
    failed: DatabaseGateState.Failed,
    onRetry: () -> Unit,
    onBackupOnly: suspend () -> Result<java.io.File>,
    onBackupAndReset: suspend () -> Result<java.io.File>,
    onCloseApp: () -> Unit
) {
    val palette = LocalKizilkanPalette.current
    val scope = rememberCoroutineScope()
    var statusText by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    Surface(
        color = palette.background,
        modifier = Modifier.fillMaxSize().testTag("db_gate_recovery_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = failed.title,
                style = MaterialTheme.typography.headlineMedium,
                color = palette.danger,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Kayıtlı listeleriniz, favorileriniz ve profilleriniz güvende tutulmak için veritabanı otomatik silinmedi.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = failed.detail,
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary,
                textAlign = TextAlign.Center
            )
            if (statusText.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.primary,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onRetry,
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                modifier = Modifier.fillMaxWidth().testTag("db_gate_retry_btn")
            ) {
                Text("Tekrar Dene")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    busy = true
                    scope.launch {
                        val res = onBackupOnly()
                        statusText = res.fold(
                            onSuccess = { dir -> "Yedek alındı: ${dir.absolutePath}" },
                            onFailure = { err -> "Yedekleme hatası: ${err.message}" }
                        )
                        busy = false
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().testTag("db_gate_backup_btn")
            ) {
                Text("Yedekle")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { showResetConfirm = true },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().testTag("db_gate_reset_btn")
            ) {
                Text("Yedekle ve Sıfırla", color = palette.warning)
            }
            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = onCloseApp,
                enabled = !busy,
                modifier = Modifier.testTag("db_gate_close_btn")
            ) {
                Text("Kapat", color = palette.textSecondary)
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = palette.surface,
            title = { Text("Yedekle ve Sıfırla", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Önce mevcut veritabanı dosyalarının doğrulanmış bir yedeği alınır. Yedekleme başarısız olursa hiçbir veri silinmez. Devam edilsin mi?",
                    color = palette.textPrimary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        busy = true
                        scope.launch {
                            val res = onBackupAndReset()
                            statusText = res.fold(
                                onSuccess = { dir -> "Yedeklendi ve sıfırlandı: ${dir.absolutePath}" },
                                onFailure = { err -> "İşlem durduruldu (veri silinmedi): ${err.message}" }
                            )
                            busy = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.danger)
                ) {
                    Text("Evet, Yedekle ve Sıfırla")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("İptal") }
            }
        )
    }
}

@Composable
private fun KizilkanAppRoot(
    viewModel: MainViewModel,
    hardwareIsTv: Boolean,
    isRobolectric: Boolean,
    pendingShortcutRoute: ActiveModalRoute?,
    onConsumeShortcutRoute: () -> Unit,
    onExitApp: () -> Unit,
    onEnterPiP: () -> Unit,
    onUpdatePiPAutoEnter: (Boolean) -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val playlists by viewModel.sortedPlaylists.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val proxies by viewModel.proxies.collectAsStateWithLifecycle()
    val watchStats by viewModel.watchStats.collectAsStateWithLifecycle()
    val activeOverrides by viewModel.activeOverrides.collectAsStateWithLifecycle()
    val lastRefreshDiff by viewModel.lastRefreshDiff.collectAsStateWithLifecycle()
    val catalogState by viewModel.catalogState.collectAsStateWithLifecycle()
    val flightEvents by viewModel.flightEvents.collectAsStateWithLifecycle()
    val customGroups by viewModel.customGroups.collectAsStateWithLifecycle()
    val customGroupMemberships by viewModel.customGroupMemberships.collectAsStateWithLifecycle()
    val isPlayerOpen by viewModel.isPlayerOpen.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val bulkMagState by viewModel.bulkMagState.collectAsStateWithLifecycle()
    val bulkXtreamState by viewModel.bulkXtreamState.collectAsStateWithLifecycle()
    val scanSessions by viewModel.scanSessions.collectAsStateWithLifecycle()
    val oneTimeRecoveryCodeNotice by viewModel.oneTimeRecoveryCodeNotice.collectAsStateWithLifecycle()
    val startupReady by viewModel.startupReady.collectAsStateWithLifecycle()
    val startupProfileGateActive by viewModel.startupProfileGateActive.collectAsStateWithLifecycle()

    var splashMinElapsed by remember { mutableStateOf(isRobolectric) }
    var splashMaxElapsed by remember { mutableStateOf(isRobolectric) }
    if (!isRobolectric) {
        LaunchedEffect(Unit) {
            delay(900L)
            splashMinElapsed = true
        }
        LaunchedEffect(Unit) {
            delay(2500L)
            splashMaxElapsed = true
        }
    }

    LaunchedEffect(isPlayerOpen, playbackState.isCasting, settings.backgroundPlaybackEnabled) {
        val shouldAutoEnter = isPlayerOpen && !playbackState.isCasting && !settings.backgroundPlaybackEnabled
        onUpdatePiPAutoEnter(shouldAutoEnter)
    }

    val isTvMode = when (settings.tvModeOverride) {
        TvModeOverride.TV -> true
        TvModeOverride.MOBILE -> false
        TvModeOverride.AUTO -> hardwareIsTv
    }

    var activeRoute by remember { mutableStateOf(ActiveModalRoute.NONE) }
    LaunchedEffect(pendingShortcutRoute) {
        if (pendingShortcutRoute != null) {
            activeRoute = pendingShortcutRoute
            onConsumeShortcutRoute()
        }
    }
    var editingPlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }
    var actionSheetItem by remember { mutableStateOf<MediaItemEntity?>(null) }
    var groupDialogItem by remember { mutableStateOf<MediaItemEntity?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(settings.homeShortcutsEnabled) {
        ShortcutHelper.syncDynamicLauncherShortcuts(context, settings.homeShortcutsEnabled)
    }
    var askedNotifPerm by remember { mutableStateOf(false) }
    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Graceful whether granted or denied */ }

    val ensureNotificationPermissionIfNeeded: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !askedNotifPerm) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                askedNotifPerm = true
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(catalogState.isImporting, settings.backgroundPlaybackEnabled) {
        if (catalogState.isImporting || settings.backgroundPlaybackEnabled) {
            ensureNotificationPermissionIfNeeded()
        }
    }

    LaunchedEffect(catalogState.toastMessage) {
        if (catalogState.toastMessage.isNotBlank()) {
            snackbarHostState.showSnackbar(catalogState.toastMessage)
            viewModel.clearToast()
        }
    }

    // Global TV remote shortcuts (Guide, Last Channel, 0-9 direct channel jump, Colored R/G/Y/B keys)
    LaunchedEffect(settings.coloredRemoteJson, isPlayerOpen) {
        val colorMap = settings.coloredRemoteMap
        fun dispatchColored(action: ColoredRemoteAction) {
            when (action) {
                ColoredRemoteAction.FAVORITE -> {
                    if (isPlayerOpen) viewModel.toggleFavoriteForCurrentPlayback()
                    else viewModel.showToast("Favori kısayolu yayın açıkken çalışır.")
                }
                ColoredRemoteAction.GUIDE -> {
                    if (isPlayerOpen) viewModel.closePlayer()
                    viewModel.selectSection(AppSection.LIVE)
                    activeRoute = ActiveModalRoute.EPG
                }
                ColoredRemoteAction.LAST_CHANNEL -> viewModel.zapLastChannel()
                ColoredRemoteAction.CONTROLS -> {
                    if (!isPlayerOpen) activeRoute = ActiveModalRoute.SETTINGS
                    else viewModel.showToast("Oynatıcı kontrolleri aktif.")
                }
                ColoredRemoteAction.STATS -> {
                    if (isPlayerOpen) viewModel.closePlayer()
                    activeRoute = ActiveModalRoute.STATS
                }
                ColoredRemoteAction.NONE -> Unit
            }
        }
        RemoteKeyDispatcher.actions.collect { action ->
            when (action) {
                is RemoteKeyAction.Digit -> viewModel.onRemoteDigit(action.digit)
                RemoteKeyAction.LastChannel -> viewModel.zapLastChannel()
                RemoteKeyAction.Guide -> if (!isPlayerOpen) activeRoute = ActiveModalRoute.EPG
                RemoteKeyAction.Menu -> if (!isPlayerOpen) activeRoute = ActiveModalRoute.SETTINGS
                RemoteKeyAction.ColorRed -> dispatchColored(colorMap.actionFor(ColoredKey.RED))
                RemoteKeyAction.ColorGreen -> dispatchColored(colorMap.actionFor(ColoredKey.GREEN))
                RemoteKeyAction.ColorYellow -> dispatchColored(colorMap.actionFor(ColoredKey.YELLOW))
                RemoteKeyAction.ColorBlue -> dispatchColored(colorMap.actionFor(ColoredKey.BLUE))
                else -> Unit
            }
        }
    }

    val openCatchupFor: (MediaItemEntity?) -> Unit = { focusChannel ->
        viewModel.loadArchiveChannels(focusChannel)
        activeRoute = ActiveModalRoute.CATCHUP_ARCHIVE
    }

    CompositionLocalProvider(LocalTvFocusMemory provides viewModel.tvFocusMemory) {
    KizilkanTheme(themeId = settings.themeId, isTvMode = isTvMode) {
        val palette = LocalKizilkanPalette.current
        Box(modifier = Modifier.fillMaxSize().background(palette.background)) {
            // Base Home Layer: TV Box (TiviMate 4-zone or Classic Grid) vs Adaptive Mobile/Tablet UI
            if (isTvMode) {
                if (settings.tvLayoutMode == TvLayoutMode.CLASSIC) {
                    TvClassicHomeScreen(
                        state = catalogState,
                        playlists = playlists,
                        favorites = favorites,
                        recent = recent,
                        customGroups = customGroups,
                        onSelectSection = viewModel::selectSection,
                        onSelectCategory = viewModel::selectCategory,
                        onPlayItem = viewModel::playMediaItem,
                        onLongClickItem = { actionSheetItem = it },
                        onPlayLibraryItem = viewModel::playFromLibraryState,
                        onOpenSearch = viewModel::openSearch,
                        onOpenAddPlaylist = { activeRoute = ActiveModalRoute.ADD_PLAYLIST },
                        onOpenPlaylistSelect = { activeRoute = ActiveModalRoute.PLAYLIST_SELECT },
                        onOpenDownloads = { activeRoute = ActiveModalRoute.DOWNLOADS },
                        onOpenLocalMedia = { activeRoute = ActiveModalRoute.LOCAL_MEDIA },
                        onOpenStats = { activeRoute = ActiveModalRoute.STATS },
                        onOpenProfiles = { activeRoute = ActiveModalRoute.PROFILE_SELECT },
                        onOpenSettings = { activeRoute = ActiveModalRoute.SETTINGS },
                        onOpenMultiView = { activeRoute = ActiveModalRoute.MULTI_VIEW },
                        onOpenCatchupArchive = { openCatchupFor(null) },
                        onOpenTransferHub = { activeRoute = ActiveModalRoute.PLAYLIST_TRANSFER }
                    )
                } else {
                    TvHomeScreen(
                        state = catalogState,
                        playlists = playlists,
                        favorites = favorites,
                        recent = recent,
                        customGroups = customGroups,
                        previewEnabled = settings.tvPreviewEnabled,
                        isFullscreenPlayerOpen = isPlayerOpen,
                        onSelectSection = viewModel::selectSection,
                        onSelectPlaylist = viewModel::selectPlaylist,
                        onSelectCategory = viewModel::selectCategory,
                        onPlayItem = viewModel::playMediaItem,
                        onLongClickItem = { actionSheetItem = it },
                        onPlayLibraryItem = viewModel::playFromLibraryState,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onOpenSearch = viewModel::openSearch,
                        onOpenAddPlaylist = { activeRoute = ActiveModalRoute.ADD_PLAYLIST },
                        onRefreshPlaylist = viewModel::refreshActivePlaylist,
                        onOpenSettings = { activeRoute = ActiveModalRoute.SETTINGS },
                        onOpenEpgScreen = {
                            viewModel.selectSection(AppSection.LIVE)
                            activeRoute = ActiveModalRoute.EPG
                        },
                        onOpenLocalMedia = { activeRoute = ActiveModalRoute.LOCAL_MEDIA },
                        onOpenMultiView = { activeRoute = ActiveModalRoute.MULTI_VIEW },
                        onOpenCatchupArchive = { openCatchupFor(null) },
                        onOpenTransferHub = { activeRoute = ActiveModalRoute.PLAYLIST_TRANSFER }
                    )
                }
            } else {
                MobileHomeScreen(
                    state = catalogState,
                    playlists = playlists,
                    favorites = favorites,
                    recent = recent,
                    customGroups = customGroups,
                    lockedCategories = settings.parentalLockedCategories,
                    onSelectSection = viewModel::selectSection,
                    onSelectPlaylist = viewModel::selectPlaylist,
                    onSelectCategory = viewModel::selectCategory,
                    onPlayItem = viewModel::playMediaItem,
                    onLongClickItem = { actionSheetItem = it },
                    onPlayLibraryItem = viewModel::playFromLibraryState,
                    onToggleFavorite = viewModel::toggleFavorite,
                    onOpenSearch = viewModel::openSearch,
                    onOpenAddPlaylist = { activeRoute = ActiveModalRoute.ADD_PLAYLIST },
                    onRefreshPlaylist = viewModel::refreshActivePlaylist,
                    onOpenSettings = { activeRoute = ActiveModalRoute.SETTINGS },
                    onOpenEpgScreen = {
                        viewModel.selectSection(AppSection.LIVE)
                        activeRoute = ActiveModalRoute.EPG
                    },
                    onOpenLocalMedia = { activeRoute = ActiveModalRoute.LOCAL_MEDIA },
                    onOpenPlaylistSelect = { activeRoute = ActiveModalRoute.PLAYLIST_SELECT },
                    onOpenDownloads = { activeRoute = ActiveModalRoute.DOWNLOADS },
                    onOpenRecordings = {
                        viewModel.loadRecordings()
                        activeRoute = ActiveModalRoute.RECORDINGS
                    },
                    onOpenStats = { activeRoute = ActiveModalRoute.STATS },
                    onOpenProfiles = { activeRoute = ActiveModalRoute.PROFILE_SELECT },
                    onSignOutProfile = viewModel::signOutToProfileGate,
                    onOpenMultiView = { activeRoute = ActiveModalRoute.MULTI_VIEW },
                    onOpenCatchupArchive = { openCatchupFor(null) },
                    onOpenTransferHub = { activeRoute = ActiveModalRoute.PLAYLIST_TRANSFER },
                    refreshDiff = lastRefreshDiff,
                    onDismissDiff = viewModel::dismissRefreshDiff
                )
            }

            // First-Launch Welcome / Onboarding Wizard (shown automatically if no playlists & onboarding not yet done)
            val showWelcomeWizard = activeRoute == ActiveModalRoute.WELCOME_WIZARD ||
                (!settings.onboardingCompleted && playlists.isEmpty() && activeRoute == ActiveModalRoute.NONE)
            if (showWelcomeWizard) {
                WelcomeWizardScreen(
                    selectedThemeId = settings.themeId,
                    onSelectTheme = viewModel::setTheme,
                    onCompleteAndAddPlaylist = { name, pin, theme ->
                        viewModel.completeWelcomeWizard(name, pin, theme)
                        activeRoute = ActiveModalRoute.ADD_PLAYLIST
                    },
                    onSkipToHome = {
                        viewModel.skipWelcomeWizard()
                        activeRoute = ActiveModalRoute.NONE
                    }
                )
            }

            // S2: Mandatory Startup Profile Gate ("Kim İzliyor?") when multiple profiles or a locked profile exists
            if (!showWelcomeWizard && startupProfileGateActive && activeRoute == ActiveModalRoute.NONE) {
                ProfileSelectScreen(
                    profiles = profiles,
                    activeProfileId = settings.activeProfileId,
                    isStartupGate = true,
                    onExitApp = onExitApp,
                    onClose = {},
                    onSelectProfile = viewModel::completeStartupProfileGate,
                    onCreateProfile = viewModel::createProfile,
                    onSetProfilePin = viewModel::setOrChangeProfilePin,
                    onRemoveProfilePin = viewModel::removeProfilePin,
                    onVerifyProfilePin = viewModel::verifyProfilePin,
                    onVerifyProfileRecoveryCode = viewModel::verifyProfileRecoveryCode,
                    onDeleteProfile = viewModel::deleteProfile
                )
            }

            // Secondary Screens
            when (activeRoute) {
                ActiveModalRoute.ADD_PLAYLIST -> {
                    AddPlaylistScreen(
                        playlists = playlists,
                        duplicateGroups = catalogState.duplicateGroups,
                        isImporting = catalogState.isImporting,
                        importProgress = catalogState.importProgress,
                        bulkAccountAddEnabled = settings.bulkAccountAddEnabled,
                        firebaseCodeSourceUrl = settings.firebaseCodeSourceUrl,
                        firebaseDirectory = catalogState.firebaseDirectory,
                        firebaseDirectoryStats = catalogState.firebaseDirectoryStats,
                        isLoadingFirebaseDirectory = catalogState.isLoadingFirebaseDirectory,
                        isFirebaseDiscovering = catalogState.isFirebaseDiscovering,
                        firebaseDiscoveryProgress = catalogState.firebaseDiscoveryProgress,
                        firebaseXtreamMatches = catalogState.firebaseXtreamMatches,
                        firebaseStbMatches = catalogState.firebaseStbMatches,
                        bulkMagState = bulkMagState,
                        bulkXtreamState = bulkXtreamState,
                        scanSessions = scanSessions,
                        workingProxyCount = proxies.count { it.isWorking },
                        onClose = { activeRoute = ActiveModalRoute.NONE },
                        onAddXtream = { n, h, u, p, b, hdr, epg ->
                            viewModel.addOrRefreshXtream(null, n, h, u, p, b, hdr, epg) { activeRoute = ActiveModalRoute.NONE }
                        },
                        onAddM3uUrl = { n, u, b, hdr, epg ->
                            viewModel.addOrRefreshM3uUrl(null, n, u, b, hdr, epg) { activeRoute = ActiveModalRoute.NONE }
                        },
                        onImportM3uFile = { n, uri ->
                            viewModel.importM3uSafFile(n, uri) { activeRoute = ActiveModalRoute.NONE }
                        },
                        onAddStalker = { n, portal, mac, prof, backups, scope ->
                            viewModel.addOrRefreshStalker(null, n, portal, mac, prof, backups, scope) { activeRoute = ActiveModalRoute.NONE }
                        },
                        onLoadFirebaseDirectory = viewModel::loadFirebasePanelDirectory,
                        onUpdateFirebaseCodeSource = viewModel::setFirebaseCodeSourceUrl,
                        onStartFirebaseXtreamDiscovery = viewModel::startFirebaseSingleXtreamDiscovery,
                        onStartFirebaseStbDiscovery = viewModel::startFirebaseSingleStbDiscovery,
                        onTogglePauseFirebaseDiscovery = viewModel::toggleFirebaseDiscoveryPause,
                        onCancelFirebaseDiscovery = viewModel::cancelFirebaseDiscovery,
                        onConfirmFirebaseXtreamMatch = { match, customName, user, pass ->
                            viewModel.confirmAddFirebaseXtreamMatch(match, customName, user, pass) {
                                activeRoute = ActiveModalRoute.NONE
                            }
                        },
                        onConfirmFirebaseStbMatch = { match, customName ->
                            viewModel.confirmAddFirebaseStbMatch(match, customName) {
                                activeRoute = ActiveModalRoute.NONE
                            }
                        },
                        onStartBulkMagScan = viewModel::startBulkMagScan,
                        onToggleBulkMagPause = viewModel.bulkScanEngine::toggleMagPause,
                        onStopBulkMag = viewModel::stopBulkMagScan,
                        onToggleBulkMagCandidate = viewModel.bulkScanEngine::toggleMagCandidateSelection,
                        onProceedBulkMagCandidates = viewModel::proceedBulkMagSelectedCandidates,
                        onRetryUncertainBulkMag = viewModel::retryUncertainBulkMag,
                        onToggleBulkMagResult = viewModel.bulkScanEngine::toggleMagResultSelection,
                        onSelectAllAddableBulkMag = viewModel.bulkScanEngine::selectAllAddableMagResults,
                        onImportSelectedBulkMag = { items ->
                            viewModel.importSelectedBulkMagResults(items) { activeRoute = ActiveModalRoute.NONE }
                        },
                        onStartBulkXtreamScan = viewModel::startBulkXtreamScan,
                        onToggleBulkXtreamPause = viewModel.bulkScanEngine::toggleXtreamPause,
                        onStopBulkXtream = viewModel::stopBulkXtreamScan,
                        onRetryFailedBulkXtream = viewModel::retryFailedBulkXtream,
                        onToggleBulkXtreamResult = viewModel.bulkScanEngine::toggleXtreamResultSelection,
                        onSelectAllActiveBulkXtream = viewModel.bulkScanEngine::selectAllActiveXtreamResults,
                        onImportSelectedBulkXtream = { items ->
                            viewModel.importSelectedBulkXtreamResults(items) { activeRoute = ActiveModalRoute.NONE }
                        },
                        onResumeScanSession = viewModel::resumeScanSession,
                        onDeleteScanSession = viewModel::deleteScanSession,
                        onShowMessage = viewModel::showToast,
                        onCancelImport = viewModel::cancelActiveImport,
                        onDeletePlaylist = viewModel::deletePlaylist,
                        onEditPlaylist = { pl ->
                            editingPlaylist = pl
                            activeRoute = ActiveModalRoute.EDIT_PLAYLIST
                        },
                        onAnalyzeDuplicates = viewModel::analyzeDuplicateAccounts,
                        onMergeDuplicateGroup = viewModel::mergeDuplicateGroup,
                        onOpenLinkTester = { activeRoute = ActiveModalRoute.LINK_TESTER },
                        onOpenTransferHub = { activeRoute = ActiveModalRoute.PLAYLIST_TRANSFER },
                        onOpenSettings = { activeRoute = ActiveModalRoute.SETTINGS }
                    )
                }
                ActiveModalRoute.PLAYLIST_SELECT -> {
                    PlaylistSelectScreen(
                        playlists = playlists,
                        activePlaylistId = catalogState.activePlaylistId,
                        onClose = { activeRoute = ActiveModalRoute.NONE },
                        onSelect = viewModel::selectPlaylist,
                        onEdit = { pl ->
                            editingPlaylist = pl
                            activeRoute = ActiveModalRoute.EDIT_PLAYLIST
                        },
                        onRefresh = viewModel::refreshPlaylist,
                        onDelete = viewModel::deletePlaylist,
                        onAddNew = { activeRoute = ActiveModalRoute.ADD_PLAYLIST },
                        onRunHealthCheck = { activeRoute = ActiveModalRoute.PROXY_HEALTH },
                        sortMode = com.example.ui.screens.PlaylistSortMode.fromKey(settings.playlistSortMode),
                        pinnedFirst = settings.playlistPinnedFirst,
                        pinnedIds = settings.playlistPinnedIds,
                        onSortModeChange = viewModel::setPlaylistSortMode,
                        onPinnedFirstChange = viewModel::setPlaylistPinnedFirst,
                        onTogglePin = viewModel::togglePlaylistPinned,
                        onMove = viewModel::movePlaylist,
                        onMoveTop = viewModel::movePlaylistToTop,
                        onMoveBottom = viewModel::movePlaylistToBottom,
                        isRefreshingAll = catalogState.isRefreshingAll,
                        refreshAllStatus = catalogState.refreshAllStatus,
                        onRefreshAll = {
                            ensureNotificationPermissionIfNeeded()
                            viewModel.refreshAllPlaylists()
                        },
                        onCancelRefreshAll = viewModel::cancelRefreshAll,
                        isPlayerOpen = isPlayerOpen,
                        onTestConnection = viewModel::testPlaylistConnection,
                        onTestAllDns = viewModel::testAllPlaylistDns,
                        onPromoteDns = viewModel::promotePlaylistDns,
                        onTestVideoStream = viewModel::testPlaylistVideoStream,
                        onTestSpeed = viewModel::testPlaylistSpeed,
                        onShowMessage = viewModel::showToast
                    )
                }
                ActiveModalRoute.EDIT_PLAYLIST -> {
                    val target = editingPlaylist
                    if (target != null) {
                        val perPlMode = remember(settings.playlistAutoRefreshJson, target.id) {
                            AutoRefreshIntervals.parsePerPlaylistMap(settings.playlistAutoRefreshJson)[target.id]
                                ?: AutoRefreshIntervals.MODE_GLOBAL
                        }
                        EditPlaylistScreen(
                            playlist = target,
                            playlistAutoRefreshMinutes = perPlMode,
                            onSetPlaylistAutoRefreshMinutes = { mins ->
                                viewModel.setPlaylistAutoRefreshMinutes(target.id, mins)
                            },
                            onClose = { activeRoute = ActiveModalRoute.PLAYLIST_SELECT },
                            onSave = { updated ->
                                viewModel.savePlaylistEdits(updated)
                                activeRoute = ActiveModalRoute.PLAYLIST_SELECT
                            }
                        )
                    } else {
                        activeRoute = ActiveModalRoute.NONE
                    }
                }
                ActiveModalRoute.HIDDEN_MANAGER -> {
                    HiddenManagerScreen(
                        overrides = activeOverrides,
                        categories = catalogState.categories.map { it.categoryName },
                        requirePin = settings.parentalPinHash.isNotBlank(),
                        onVerifyPin = viewModel::verifyParentalPinRaw,
                        lockedCategories = settings.parentalLockedCategories,
                        onToggleCategoryLocked = viewModel::toggleParentalLockedCategory,
                        onClose = { activeRoute = ActiveModalRoute.SETTINGS },
                        onToggleCategoryHidden = viewModel::toggleCategoryHidden,
                        onRenameTarget = viewModel::renameOverride,
                        onDeleteOverride = viewModel::deleteOverride
                    )
                }
                ActiveModalRoute.DOWNLOADS -> {
                    DownloadsScreen(
                        downloads = downloads,
                        onClose = { activeRoute = ActiveModalRoute.NONE },
                        onPause = viewModel.downloadManager::pause,
                        onResume = viewModel.downloadManager::resume,
                        onDelete = viewModel.downloadManager::delete,
                        onPlayOffline = viewModel::playDownloadedItem
                    )
                }
                ActiveModalRoute.RECORDINGS -> {
                    RecordingsScreen(
                        recordings = catalogState.recordings,
                        onRefresh = viewModel::loadRecordings,
                        onPlay = { entry ->
                            activeRoute = ActiveModalRoute.NONE
                            viewModel.playRecording(entry)
                        },
                        onDelete = viewModel::deleteRecording,
                        onShowMessage = viewModel::showToast,
                        onClose = { activeRoute = ActiveModalRoute.SETTINGS }
                    )
                }
                ActiveModalRoute.LINK_TESTER -> {
                    LinkTesterScreen(
                        results = catalogState.linkTestResults,
                        total = catalogState.linkTestTotal,
                        isTesting = catalogState.isTestingLinks,
                        onClose = { activeRoute = ActiveModalRoute.ADD_PLAYLIST },
                        onStartTest = viewModel::runLinkTests,
                        onStopTest = viewModel::stopLinkTests,
                        onImportHit = viewModel::importHitResult
                    )
                }
                ActiveModalRoute.EPG -> {
                    EpgTimelineScreen(
                        liveChannels = catalogState.items.filter { it.kind == "live" },
                        selectedChannel = catalogState.epgSelectedChannel,
                        timeline = catalogState.epgTimeline,
                        onClose = { activeRoute = ActiveModalRoute.NONE },
                        onRefreshEpg = viewModel::refreshEpg,
                        onSelectChannel = viewModel::loadEpgTimeline,
                        onPlayLive = viewModel::playMediaItem,
                        onPlayCatchup = viewModel::playCatchupProgram
                    )
                }
                ActiveModalRoute.LOCAL_MEDIA -> {
                    MediaCenterScreen(
                        files = catalogState.localFiles,
                        onClose = { activeRoute = ActiveModalRoute.NONE },
                        onAddFile = { viewModel.addLocalMediaEntry(it.uri, it.name, it.mimeType) },
                        onPlayLocal = viewModel::playLocalMedia,
                        onCastLocalPhoto = viewModel::castLocalPhoto,
                        onRemoveFile = viewModel::removeLocalMediaEntry
                    )
                }
                ActiveModalRoute.PROFILE_SELECT -> {
                    ProfileSelectScreen(
                        profiles = profiles,
                        activeProfileId = settings.activeProfileId,
                        onClose = { activeRoute = ActiveModalRoute.NONE },
                        onSelectProfile = viewModel::switchProfile,
                        onCreateProfile = viewModel::createProfile,
                        onSetProfilePin = viewModel::setOrChangeProfilePin,
                        onRemoveProfilePin = viewModel::removeProfilePin,
                        onVerifyProfilePin = viewModel::verifyProfilePin,
                        onVerifyProfileRecoveryCode = viewModel::verifyProfileRecoveryCode,
                        onDeleteProfile = viewModel::deleteProfile
                    )
                }
                ActiveModalRoute.STATS -> {
                    StatsScreen(
                        stats = watchStats,
                        onClose = { activeRoute = ActiveModalRoute.NONE },
                        onClearStats = viewModel::clearWatchStats
                    )
                }
                ActiveModalRoute.PROXY_HEALTH -> {
                    ProxyAndHealthScreen(
                        proxies = proxies,
                        healthMap = catalogState.streamHealthMap,
                        isTestingProxies = catalogState.isTestingProxies,
                        isTestingHealth = catalogState.isTestingHealth,
                        onClose = { activeRoute = ActiveModalRoute.SETTINGS },
                        onImportProxies = viewModel::importProxies,
                        onTestProxies = viewModel::testAllProxies,
                        onClearProxies = viewModel::clearProxies,
                        onRunStreamHealthCheck = viewModel::runStreamHealthCheck
                    )
                }
                ActiveModalRoute.MULTI_VIEW -> {
                    MultiViewScreen(
                        playlists = playlists,
                        activePlaylistId = catalogState.activePlaylistId,
                        onClose = { activeRoute = ActiveModalRoute.NONE },
                        onQueryChannels = viewModel::queryMultiViewChannels,
                        onResolveSlot = viewModel::resolveMultiViewSlot,
                        onExpandToFullscreen = { item ->
                            activeRoute = ActiveModalRoute.NONE
                            viewModel.playMediaItem(item)
                        }
                    )
                }
                ActiveModalRoute.CATCHUP_ARCHIVE -> {
                    CatchupArchiveScreen(
                        archiveChannels = catalogState.archiveChannels,
                        selectedChannel = catalogState.epgSelectedChannel,
                        programs = catalogState.epgTimeline,
                        isLoading = catalogState.isLoadingCatchup,
                        onClose = { activeRoute = ActiveModalRoute.NONE },
                        onSelectChannel = viewModel::loadEpgTimeline,
                        onRefreshEpg = viewModel::refreshEpg,
                        onPlayLive = viewModel::playMediaItem,
                        onPlayArchiveProgram = viewModel::playCatchupProgram
                    )
                }
                ActiveModalRoute.SETTINGS -> {
                    CategorizedSettingsScreen(
                        settings = settings,
                        profiles = profiles,
                        flightEvents = flightEvents,
                        availableCategories = catalogState.availableParentalCategories,
                        isRefreshingAll = catalogState.isRefreshingAll,
                        refreshAllStatus = catalogState.refreshAllStatus,
                        recordingsCount = catalogState.recordings.size,
                        orphanedItemsCount = catalogState.orphanedItemsCount,
                        driveConnected = catalogState.driveConnected,
                        driveBackups = catalogState.driveBackups,
                        isDriveBusy = catalogState.isDriveBusy,
                        onClose = { activeRoute = ActiveModalRoute.NONE },
                        onSetTheme = viewModel::setTheme,
                        onSetTvMode = viewModel::setTvModeOverride,
                        onSetTvLayout = viewModel::setTvLayout,
                        onSetBuffer = viewModel::setBufferProfile,
                        onSetFineBufferDelay = viewModel::setFineBufferDelay,
                        onSetEngine = viewModel::setPreferredEngine,
                        onSetTimeshift = viewModel::setTimeshiftMode,
                        onSetTvPreview = viewModel::setTvPreviewEnabled,
                        onSetOpenLastChannel = viewModel::setOpenLastChannel,
                        onSetColoredRemoteAction = viewModel::setColoredRemoteAction,
                        onSwitchProfile = viewModel::switchProfile,
                        onCreateProfile = viewModel::createProfile,
                        onSignOutProfile = {
                            activeRoute = ActiveModalRoute.NONE
                            viewModel.signOutToProfileGate()
                        },
                        onConfigureParental = viewModel::configureParental,
                        onSetHideAdultEnabled = viewModel::setHideAdultEnabled,
                        onToggleParentalLockedCategory = viewModel::toggleParentalLockedCategory,
                        onClearParentalLockedCategories = viewModel::clearParentalLockedCategories,
                        onRefreshAllPlaylists = {
                            ensureNotificationPermissionIfNeeded()
                            viewModel.refreshAllPlaylists()
                        },
                        onCancelRefreshAll = viewModel::cancelRefreshAll,
                        onSetAutoRefresh = viewModel::setAutoRefresh,
                        onSetAutoRefreshMinutes = viewModel::setAutoRefreshMinutes,
                        onSetHomeShortcutsEnabled = viewModel::setHomeShortcutsEnabled,
                        onRefreshOrphanedCount = viewModel::refreshOrphanedCount,
                        onCleanOrphanedCatalogItems = viewModel::cleanOrphanedCatalogItems,
                        onExportBackup = viewModel::exportEncryptedBackup,
                        onRestoreBackup = { text, pass, sel -> viewModel.restoreEncryptedBackup(text, pass, sel) },
                        onDriveAuthorized = viewModel::onDriveAuthorized,
                        onRefreshDriveBackups = viewModel::refreshDriveBackups,
                        onUploadBackupToDrive = viewModel::uploadEncryptedBackupToDrive,
                        onRestoreBackupFromDrive = viewModel::restoreBackupFromDrive,
                        onExportDiagnosticsMarkdown = { viewModel.flightRecorder.exportMarkdown() },
                        onClearDiagnostics = { viewModel.flightRecorder.clear() },
                        onShowMessage = viewModel::showToast,
                        onOpenPlaylistSelect = { activeRoute = ActiveModalRoute.PLAYLIST_SELECT },
                        onOpenRecordings = {
                            viewModel.loadRecordings()
                            activeRoute = ActiveModalRoute.RECORDINGS
                        },
                        onOpenDownloads = { activeRoute = ActiveModalRoute.DOWNLOADS },
                        onOpenHiddenManager = { activeRoute = ActiveModalRoute.HIDDEN_MANAGER },
                        onOpenStats = { activeRoute = ActiveModalRoute.STATS },
                        onOpenProfileSelect = { activeRoute = ActiveModalRoute.PROFILE_SELECT },
                        onOpenProxyAndHealth = { activeRoute = ActiveModalRoute.PROXY_HEALTH },
                        onOpenMultiView = { activeRoute = ActiveModalRoute.MULTI_VIEW },
                        onOpenCatchupArchive = { openCatchupFor(null) },
                        onOpenWelcomeWizard = { activeRoute = ActiveModalRoute.WELCOME_WIZARD },
                        onOpenTransferHub = { activeRoute = ActiveModalRoute.PLAYLIST_TRANSFER },
                        onSetBulkAccountAddEnabled = viewModel::setBulkAccountAddEnabled,
                        onSetFirebaseCodeSourceUrl = viewModel::setFirebaseCodeSourceUrl,
                        onSetBackgroundPlayback = { enabled ->
                            if (enabled) ensureNotificationPermissionIfNeeded()
                            viewModel.setBackgroundPlaybackEnabled(enabled)
                        },
                        onDriveAuthFailed = viewModel::reportDriveAuthFailure
                    )
                }
                ActiveModalRoute.PLAYLIST_TRANSFER -> {
                    PlaylistTransferScreen(
                        playlists = playlists,
                        driveConnected = catalogState.driveConnected,
                        driveTransferFiles = catalogState.driveTransferFiles,
                        isDriveBusy = catalogState.isDriveBusy,
                        onClose = { activeRoute = ActiveModalRoute.NONE },
                        onImportTransferredItems = viewModel::importTransferredPlaylists,
                        onDriveAuthorized = viewModel::onDriveAuthorized,
                        onRefreshDriveInbox = viewModel::refreshDriveTransferInbox,
                        onSendToDriveInbox = viewModel::sendPlaylistsToDriveInbox,
                        onReceiveFromDriveInbox = viewModel::receivePlaylistsFromDriveInbox,
                        onShowMessage = viewModel::showToast,
                        onDriveAuthFailed = viewModel::reportDriveAuthFailure
                    )
                }
                ActiveModalRoute.WELCOME_WIZARD, ActiveModalRoute.NONE -> Unit
            }

            // Movie / Series Detail Screen
            catalogState.detailItem?.let { detailItem ->
                MediaDetailScreen(
                    item = detailItem,
                    seriesDetail = catalogState.seriesDetail,
                    vodDetail = catalogState.vodDetail,
                    isLoading = catalogState.isLoadingDetail,
                    onClose = viewModel::closeMediaDetail,
                    onPlayMovie = viewModel::playMediaItem,
                    onPlayEpisode = viewModel::playSeriesEpisode,
                    onToggleFavorite = viewModel::toggleFavorite,
                    onDownloadMovie = viewModel::downloadMovie,
                    onDownloadEpisode = viewModel::downloadEpisode,
                    onLaunchExternal = viewModel::launchExternalPlayerForItem
                )
            }

            // Global Search Overlay (isolated from TV channel list to prevent focus traps)
            if (catalogState.isSearchOpen) {
                GlobalSearchOverlay(
                    query = catalogState.searchQuery,
                    results = catalogState.searchResults,
                    onQueryChange = viewModel::updateSearchQuery,
                    onSelect = { item ->
                        viewModel.closeSearch()
                        viewModel.playMediaItem(item)
                    },
                    onDismiss = viewModel::closeSearch
                )
            }

            // Persistent Fullscreen Player Overlay
            if (isPlayerOpen) {
                PlayerOverlay(
                    coordinator = viewModel.playbackCoordinator,
                    liveChannels = catalogState.items.filter { it.kind == "live" },
                    onClose = viewModel::closePlayer,
                    onZapNext = { viewModel.zapChannel(1) },
                    onZapPrev = { viewModel.zapChannel(-1) },
                    onSetAspectMode = viewModel::setAspectRatio,
                    onSetSleepTimer = viewModel::setSleepTimer,
                    onEnterPiP = onEnterPiP,
                    onLaunchExternalPlayer = viewModel::launchExternalPlayerForCurrent,
                    onPinChannelShortcut = viewModel::pinCurrentChannelShortcut
                )
            }

            // Numeric Channel Jump OSD Pill (0-9 remote digits)
            if (catalogState.digitBuffer.isNotEmpty()) {
                Surface(
                    color = palette.primary,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(24.dp)
                ) {
                    Text(
                        text = "CH ${catalogState.digitBuffer}",
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                }
            }

            // Long-press Channel Action Sheet Dialog
            actionSheetItem?.let { item ->
                val isFav = favorites.any {
                    it.playlistId == item.playlistId && it.kind == item.kind && it.itemId == item.itemId
                }
                val memberCount = customGroupMemberships.count {
                    it.playlistId == item.playlistId && it.kind == item.kind && it.itemId == item.itemId
                }
                ChannelActionSheetDialog(
                    item = item,
                    isFavorite = isFav,
                    memberGroupCount = memberCount,
                    onDismiss = { actionSheetItem = null },
                    onPlay = { viewModel.playMediaItem(item) },
                    onOpenEpg = {
                        viewModel.loadEpgTimeline(item)
                        activeRoute = ActiveModalRoute.EPG
                    },
                    onOpenCatchup = { openCatchupFor(item) },
                    onToggleFavorite = { viewModel.toggleFavorite(item) },
                    onOpenGroups = { groupDialogItem = item },
                    onRename = { newName -> viewModel.renameMediaItem(item, newName) },
                    onPinShortcut = { viewModel.pinChannelShortcut(item) },
                    onLaunchExternal = { viewModel.launchExternalPlayerForItem(item) },
                    onHideItem = { viewModel.hideMediaItem(item) }
                )
            }

            // Custom Groups ("Gruplarım") Dialog
            groupDialogItem?.let { item ->
                val memberGroupIds = customGroupMemberships
                    .filter { it.playlistId == item.playlistId && it.kind == item.kind && it.itemId == item.itemId }
                    .map { it.groupId }
                    .toSet()
                CustomGroupDialog(
                    itemName = item.name,
                    allGroups = customGroups,
                    memberGroupIds = memberGroupIds,
                    onToggleGroup = { groupName -> viewModel.toggleItemInCustomGroup(item, groupName) },
                    onDeleteGroup = viewModel::deleteCustomGroup,
                    onDismiss = { groupDialogItem = null }
                )
            }

            // Parental PIN Gate
            if (catalogState.pendingPinAction != null) {
                ParentalPinModal(
                    onVerify = viewModel::verifyParentalPin,
                    onDismiss = viewModel::dismissPinDialog
                )
            }

            // One-time 10-digit Profile Recovery Code Warning Modal
            oneTimeRecoveryCodeNotice?.let { (profName, resetCode) ->
                com.example.ui.screens.OneTimeRecoveryCodeDialog(
                    profileName = profName,
                    recoveryCode = resetCode,
                    onDismissConfirmed = viewModel::dismissOneTimeRecoveryCodeNotice
                )
            }

            // Duplicate Account on Add Dialog (same account with different DNS)
            catalogState.pendingDuplicateAdd?.let { dup ->
                AlertDialog(
                    onDismissRequest = viewModel::dismissPendingDuplicateAdd,
                    containerColor = palette.surface,
                    title = {
                        Text(
                            "Bu Hesap Zaten Kayıtlı",
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "\"${dup.existingPlaylist.name}\" listesi aynı hesap bilgisiyle zaten kayıtlı. Yeni adres (${dup.newHost}) mevcut hesaba yedek DNS olarak eklensin mi?",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textPrimary
                            )
                            Text(
                                "Yedek DNS olarak eklerseniz mevcut favorileriniz, izleme geçmişiniz ve özel sıralamanız korunur.",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary
                            )
                        }
                    },
                    confirmButton = {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    viewModel.dismissPendingDuplicateAdd()
                                    dup.onAppendBackupDns()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                                modifier = Modifier.fillMaxWidth().testTag("duplicate_add_as_backup_dns_btn")
                            ) {
                                Text("Mevcut Hesaba Yedek DNS Olarak Ekle")
                            }
                            OutlinedButton(
                                onClick = {
                                    viewModel.dismissPendingDuplicateAdd()
                                    dup.onAddSeparately()
                                },
                                modifier = Modifier.fillMaxWidth().testTag("duplicate_add_separately_btn")
                            ) {
                                Text("Yine de Ayrı Liste Olarak Ekle")
                            }
                            TextButton(
                                onClick = viewModel::dismissPendingDuplicateAdd,
                                modifier = Modifier.align(Alignment.End).testTag("duplicate_add_cancel_btn")
                            ) {
                                Text("İptal")
                            }
                        }
                    }
                )
            }

            // H3: Non-destructive DB Migration Error Overlay (never wipes user database)
            catalogState.dbMigrationError?.let { errMsg ->
                Surface(
                    color = palette.background,
                    modifier = Modifier.fillMaxSize().testTag("db_migration_error_overlay")
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(28.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "Veritabanı Sürüm Uyuşmazlığı",
                            style = MaterialTheme.typography.headlineMedium,
                            color = palette.danger,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Kayıtlı listeleriniz, favorileriniz ve profilleriniz güvende tutulmak için veritabanı otomatik olarak silinmedi.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.textPrimary
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            errMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                        Spacer(Modifier.height(20.dp))
                        Button(
                            onClick = {
                                scope.launch {
                                    val report = runCatching { viewModel.flightRecorder.exportMarkdown() }
                                        .getOrElse { "DB Migration Error: $errMsg" }
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "KIZILKAN Player DB Hata Raporu")
                                        putExtra(Intent.EXTRA_TEXT, report)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Tanılama Raporunu Paylaş"))
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                            modifier = Modifier.testTag("db_migration_export_btn")
                        ) {
                            Text("Tanılama Kaydını Dışa Aktar")
                        }
                    }
                }
            }

            // S1: Branded Splash overlay on real devices until initial settings/profile gate settles
            val showSplash = !isRobolectric && (!splashMinElapsed || (!startupReady && !splashMaxElapsed))
            if (showSplash) {
                KizilkanSplashScreen()
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(16.dp)
            )
        }
    }
    }
}
