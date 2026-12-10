package com.example.ui.tv

import androidx.compose.runtime.Composable
import com.example.data.prefs.TvLayoutMode

/**
 * Clean 6-way TV Box layout router so switching between any of the 6 TV interfaces
 * happens instantaneously over the exact same ViewModel state with zero data reload.
 */
@Composable
fun TvLayoutHost(
    layoutMode: TvLayoutMode,
    bundle: TvHomeBundle
) {
    when (layoutMode) {
        TvLayoutMode.COLUMNS -> TvHomeScreen(
            state = bundle.state,
            playlists = bundle.playlists,
            favorites = bundle.favorites,
            recent = bundle.recent,
            customGroups = bundle.customGroups,
            previewEnabled = bundle.previewEnabled,
            isFullscreenPlayerOpen = bundle.isFullscreenPlayerOpen,
            posterGridDensity = bundle.posterGridDensity,
            onSetPosterGridDensity = bundle.onSetPosterGridDensity,
            onSelectSection = bundle.onSelectSection,
            onSelectPlaylist = bundle.onSelectPlaylist,
            onSelectCategory = bundle.onSelectCategory,
            onPlayItem = bundle.onPlayItem,
            onLongClickItem = bundle.onLongClickItem,
            onPlayLibraryItem = bundle.onPlayLibraryItem,
            onToggleFavorite = bundle.onToggleFavorite,
            onOpenSearch = bundle.onOpenSearch,
            onOpenAddPlaylist = bundle.onOpenAddPlaylist,
            onRefreshPlaylist = bundle.onRefreshPlaylist,
            onOpenSettings = bundle.onOpenSettings,
            onOpenEpgScreen = bundle.onOpenEpgScreen,
            onOpenLocalMedia = bundle.onOpenLocalMedia,
            onOpenMultiView = bundle.onOpenMultiView,
            onOpenCatchupArchive = bundle.onOpenCatchupArchive,
            onOpenTransferHub = bundle.onOpenTransferHub
        )
        TvLayoutMode.CLASSIC -> TvClassicHomeScreen(bundle)
        TvLayoutMode.CINEMATIC -> TvCinematicHomeScreen(bundle)
        TvLayoutMode.EPG_GUIDE -> TvEpgGuideHomeScreen(bundle)
        TvLayoutMode.MINIMAL_PANEL -> TvMinimalPanelHomeScreen(bundle)
        TvLayoutMode.VU_DASHBOARD -> TvVuDashboardHomeScreen(bundle)
    }
}
