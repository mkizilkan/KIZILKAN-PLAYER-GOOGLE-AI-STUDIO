package com.example.util

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R

/**
 * Pins favorite IPTV channels or VOD items as Android home screen shortcuts
 * that launch directly into playback via deep-link Intent extras.
 */
object ShortcutHelper {
    const val EXTRA_SHORTCUT_PLAYLIST_ID = "kizilkan_shortcut_playlist_id"
    const val EXTRA_SHORTCUT_KIND = "kizilkan_shortcut_kind"
    const val EXTRA_SHORTCUT_ITEM_ID = "kizilkan_shortcut_item_id"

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
}
