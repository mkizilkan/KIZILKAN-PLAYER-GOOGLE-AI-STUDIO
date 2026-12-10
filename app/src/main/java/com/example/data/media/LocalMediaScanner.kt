package com.example.data.media

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.core.net.toUri
import com.example.data.iptv.SimpleJson
import com.example.ui.viewmodel.LocalMediaEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

data class LocalMediaFolder(
    val treeUri: Uri,
    val displayName: String,
    val itemCount: Int = 0,
    val lastScannedAtMs: Long = System.currentTimeMillis()
)

data class LocalAudioQueueState(
    val tracks: List<LocalMediaEntry> = emptyList(),
    val currentIndex: Int = -1,
    val shuffle: Boolean = false,
    val repeatAll: Boolean = true
) {
    val currentTrack: LocalMediaEntry?
        get() = tracks.getOrNull(currentIndex)

    fun nextIndex(randomSeed: Int = 0): Int {
        if (tracks.isEmpty()) return -1
        if (tracks.size == 1) return if (repeatAll) 0 else -1
        if (shuffle) {
            val candidate = Math.floorMod(currentIndex + 1 + (randomSeed and 0x7FFF), tracks.size)
            return if (candidate == currentIndex) (currentIndex + 1) % tracks.size else candidate
        }
        val next = currentIndex + 1
        return when {
            next < tracks.size -> next
            repeatAll -> 0
            else -> -1
        }
    }

    fun previousIndex(): Int {
        if (tracks.isEmpty()) return -1
        if (tracks.size == 1) return 0
        val prev = currentIndex - 1
        return if (prev >= 0) prev else if (repeatAll) tracks.lastIndex else 0
    }
}

/**
 * Zero-permission SAF folder scanner, metadata resolver, and bounded LRU video thumbnail cache.
 * Uses only Android SDK DocumentsContract + OpenableColumns + MediaMetadataRetriever
 * (100% Google Play compliant — requires zero READ_EXTERNAL_STORAGE / READ_MEDIA_* permissions).
 */
object LocalMediaScanner {

    private val videoExtensions = setOf("mp4", "mkv", "avi", "mov", "webm", "ts", "m4v", "3gp", "flv", "wmv")
    private val audioExtensions = setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "wma")
    private val photoExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")

    private val thumbCache = object : LruCache<String, Bitmap>(28) {}

    fun classifyMimeType(rawMime: String?, fileName: String): String? {
        val cleanMime = rawMime?.lowercase(Locale.US)?.substringBefore(';')?.trim().orEmpty()
        if (cleanMime.startsWith("video/") || cleanMime.startsWith("audio/") || cleanMime.startsWith("image/")) {
            return cleanMime
        }
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        return when (ext) {
            in videoExtensions -> when (ext) {
                "mkv" -> "video/x-matroska"
                "webm" -> "video/webm"
                "ts" -> "video/mp2t"
                else -> "video/mp4"
            }
            in audioExtensions -> when (ext) {
                "mp3" -> "audio/mpeg"
                "flac" -> "audio/flac"
                "wav" -> "audio/wav"
                "ogg", "opus" -> "audio/ogg"
                else -> "audio/mp4"
            }
            in photoExtensions -> when (ext) {
                "png" -> "image/png"
                "webp" -> "image/webp"
                "gif" -> "image/gif"
                else -> "image/jpeg"
            }
            else -> null
        }
    }

    fun queryMeta(contentResolver: ContentResolver, uri: Uri, fallbackMime: String): LocalMediaEntry {
        var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "Yerel Dosya"
        var sizeBytes = -1L
        runCatching {
            contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx).ifBlank { displayName }
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        val resolvedMime = classifyMimeType(contentResolver.getType(uri), displayName) ?: fallbackMime
        return LocalMediaEntry(
            uri = uri,
            name = displayName,
            mimeType = resolvedMime,
            sizeBytes = sizeBytes
        )
    }

    fun resolveTreeDisplayName(contentResolver: ContentResolver, treeUri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
        runCatching {
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) {
                    val name = c.getString(0)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return docId.substringAfterLast(':').substringAfterLast('/').ifBlank { "Yerel Klasör" }
    }

    /**
     * Scans a SAF directory tree (up to 3 levels deep, max 500 items) on Dispatchers.IO.
     */
    suspend fun scanFolderTree(
        contentResolver: ContentResolver,
        treeUri: Uri,
        maxDepth: Int = 3,
        maxItems: Int = 500
    ): List<LocalMediaEntry> = withContext(Dispatchers.IO) {
        val results = mutableListOf<LocalMediaEntry>()
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return@withContext results
        val folderKey = treeUri.toString()

        fun walk(parentDocId: String, depth: Int) {
            if (depth > maxDepth || results.size >= maxItems) return
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
            )
            runCatching {
                contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    while (cursor.moveToNext() && results.size < maxItems) {
                        val docId = cursor.getString(0) ?: continue
                        val name = cursor.getString(1) ?: "Dosya"
                        val rawMime = cursor.getString(2)
                        val size = if (!cursor.isNull(3)) cursor.getLong(3) else -1L
                        if (rawMime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            walk(docId, depth + 1)
                        } else {
                            val classified = classifyMimeType(rawMime, name) ?: continue
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            results.add(
                                LocalMediaEntry(
                                    uri = docUri,
                                    name = name,
                                    mimeType = classified,
                                    sizeBytes = size,
                                    folderUri = folderKey
                                )
                            )
                        }
                    }
                }
            }
        }

        walk(rootDocId, 0)
        results.sortedBy { it.name.lowercase(Locale.getDefault()) }
    }

    suspend fun loadVideoThumbnail(context: Context, uri: Uri): Bitmap? {
        val key = uri.toString()
        thumbCache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    val frame = retriever.getFrameAtTime(1_500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.getFrameAtTime(0L)
                    if (frame != null) {
                        val scaled = if (frame.width > 420) {
                            val ratio = 420f / frame.width.toFloat()
                            val h = (frame.height * ratio).toInt().coerceAtLeast(120)
                            Bitmap.createScaledBitmap(frame, 420, h, true).also {
                                if (it !== frame) frame.recycle()
                            }
                        } else {
                            frame
                        }
                        thumbCache.put(key, scaled)
                        scaled
                    } else null
                } finally {
                    runCatching { retriever.release() }
                }
            }.getOrNull()
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.1f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            else -> String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
        }
    }

    fun encodeFolders(folders: List<LocalMediaFolder>): String {
        val sb = StringBuilder("[")
        folders.forEachIndexed { idx, f ->
            if (idx > 0) sb.append(',')
            sb.append("{\"uri\":").append(SimpleJson.quote(f.treeUri.toString()))
                .append(",\"name\":").append(SimpleJson.quote(f.displayName))
                .append(",\"count\":").append(f.itemCount)
                .append(",\"ts\":").append(f.lastScannedAtMs).append('}')
        }
        sb.append(']')
        return sb.toString()
    }

    fun decodeFolders(raw: String?): List<LocalMediaFolder> {
        val trimmed = raw?.trim().orEmpty()
        if (!trimmed.startsWith("[")) return emptyList()
        val arr = SimpleJson.parse(trimmed) as? List<*> ?: return emptyList()
        return arr.mapNotNull { obj ->
            val m = obj as? Map<*, *> ?: return@mapNotNull null
            val uriStr = (m["uri"] as? String)?.trim().orEmpty()
            if (uriStr.isBlank()) return@mapNotNull null
            LocalMediaFolder(
                treeUri = uriStr.toUri(),
                displayName = (m["name"] as? String)?.ifBlank { "Yerel Klasör" } ?: "Yerel Klasör",
                itemCount = (m["count"] as? Number)?.toInt() ?: 0,
                lastScannedAtMs = (m["ts"] as? Number)?.toLong() ?: 0L
            )
        }
    }
}
