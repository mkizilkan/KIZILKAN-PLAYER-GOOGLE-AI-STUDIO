package com.example.data.iptv

/**
 * Snapshot difference produced when refreshing an existing playlist.
 */
data class RefreshDiffReport(
    val playlistId: String,
    val playlistName: String,
    val previousCount: Int,
    val currentCount: Int,
    val addedCount: Int,
    val removedCount: Int,
    val addedKeys: Set<String> = emptySet(),
    val refreshedAtMs: Long = System.currentTimeMillis()
) {
    fun summaryText(): String = when {
        addedCount > 0 && removedCount > 0 -> "+$addedCount yeni, -$removedCount kaldırılan ($currentCount toplam)"
        addedCount > 0 -> "+$addedCount yeni içerik eklendi ($currentCount toplam)"
        removedCount > 0 -> "-$removedCount içerik kaldırıldı ($currentCount toplam)"
        else -> "Değişiklik yok ($currentCount toplam)"
    }

    companion object {
        const val NEW_BADGE_WINDOW_MS = 72L * 60L * 60L * 1000L // 72 hours

        fun compute(
            playlistId: String,
            playlistName: String,
            previousKeys: Set<String>,
            currentKeys: Set<String>,
            nowMs: Long = System.currentTimeMillis()
        ): RefreshDiffReport {
            val added = currentKeys - previousKeys
            val removed = previousKeys - currentKeys
            return RefreshDiffReport(
                playlistId = playlistId,
                playlistName = playlistName,
                previousCount = previousKeys.size,
                currentCount = currentKeys.size,
                addedCount = added.size,
                removedCount = removed.size,
                addedKeys = added,
                refreshedAtMs = nowMs
            )
        }

        fun isNewItem(addedAtMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean {
            return addedAtMs > 0L && (nowMs - addedAtMs) in 0L..NEW_BADGE_WINDOW_MS
        }
    }
}
