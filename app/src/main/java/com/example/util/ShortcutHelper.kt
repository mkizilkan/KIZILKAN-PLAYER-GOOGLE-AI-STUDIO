package com.example.util

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R

/**
 * Manages both:
 * 1. Pinned home screen channel shortcuts (deep-link playback)
 * 2. Dynamic app-icon long-press shortcuts (4b: Ara / Favoriler / EPG), each with its
 *    own distinct Intent action so Android delivers them cleanly to an already-running singleTask activity.
 */
object ShortcutHelper {
    const val EXTRA_SHORTCUT_PLAYLIST_ID = "kizilkan_shortcut_playlist_id"
    const val EXTRA_SHORTCUT_KIND = "kizilkan_shortcut_kind"
    const val EXTRA_SHORTCUT_ITEM_ID = "kizilkan_shortcut_item_id"

    const val ACTION_SHORTCUT_SEARCH = "com.example.action.SHORTCUT_SEARCH"
    const val ACTION_SHORTCUT_FAVORITES = "com.example.action.SHORTCUT_FAVORITES"
    const val ACTION_SHORTCUT_EPG = "com.example.action.SHORTCUT_EPG"

    const val ID_SEARCH = "kizilkan_sc_search"
    const val ID_FAVORITES = "kizilkan_sc_favorites"
    const val ID_EPG = "kizilkan_sc_epg"

    fun syncDynamicLauncherShortcuts(context: Context, enabled: Boolean) {
        runCatching {
            if (!enabled) {
                ShortcutManagerCompat.removeDynamicShortcuts(context, listOf(ID_SEARCH, ID_FAVORITES, ID_EPG))
                return
            }
            val searchShortcut = ShortcutInfoCompat.Builder(context, ID_SEARCH)
                .setShortLabel("Ara")
                .setLongLabel("Kanallarda ve İçeriklerde Ara")
                .setIcon(IconCompat.createWithResource(context, android.R.drawable.ic_menu_search))
                .setIntent(
                    Intent(context, MainActivity::class.java).apply {
                        action = ACTION_SHORTCUT_SEARCH
                        addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                )
                .build()

            val favShortcut = ShortcutInfoCompat.Builder(context, ID_FAVORITES)
                .setShortLabel("Favoriler")
                .setLongLabel("Favori Kanallar ve İçerikler")
                .setIcon(IconCompat.createWithResource(context, android.R.drawable.btn_star_big_on))
                .setIntent(
                    Intent(context, MainActivity::class.java).apply {
                        action = ACTION_SHORTCUT_FAVORITES
                        addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                )
                .build()

            val epgShortcut = ShortcutInfoCompat.Builder(context, ID_EPG)
                .setShortLabel("EPG Rehberi")
                .setLongLabel("TV Yayın Akışı (EPG)")
                .setIcon(IconCompat.createWithResource(context, android.R.drawable.ic_menu_my_calendar))
                .setIntent(
                    Intent(context, MainActivity::class.java).apply {
                        action = ACTION_SHORTCUT_EPG
                        addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                )
                .build()

            ShortcutManagerCompat.setDynamicShortcuts(
                context,
                listOf(searchShortcut, favShortcut, epgShortcut)
            )
        }
    }

    fun pinChannelShortcut(
        context: Context,
        playlistId: String,
        kind: String,
        itemId: String,
        label: String
    ): Boolean {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            return false
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(EXTRA_SHORTCUT_PLAYLIST_ID, playlistId)
            putExtra(EXTRA_SHORTCUT_KIND, kind)
            putExtra(EXTRA_SHORTCUT_ITEM_ID, itemId)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val shortcutId = "ch_${playlistId}_${kind}_${itemId}".take(60)
        val info = ShortcutInfoCompat.Builder(context, shortcutId)
            .setShortLabel(label.take(24).ifBlank { "KIZILKAN Kanal" })
            .setLongLabel(label.ifBlank { "KIZILKAN Kanal" })
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(intent)
            .build()

        return ShortcutManagerCompat.requestPinShortcut(context, info, null)
    }

    fun reportShortcutUsed(context: Context, shortcutId: String) {
        if (shortcutId.isBlank()) return
        runCatching {
            ShortcutManagerCompat.reportShortcutUsed(context, shortcutId)
        }
    }
}
