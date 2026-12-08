package com.example.player

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri

/**
 * Launches external video players (VLC, MX Player, Nova, Just Player, etc.)
 * passing stream URI, title, and HTTP headers via standard Android extras.
 */
object ExternalPlayerLauncher {

    fun launch(
        context: Context,
        streamUrl: String,
        title: String,
        headers: Map<String, String> = emptyMap()
    ): Boolean {
        if (streamUrl.isBlank()) return false
        return runCatching {
            val uri = streamUrl.toUri()
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "video/*")
                putExtra("title", title)
                putExtra("secure_uri", true)
                if (headers.isNotEmpty()) {
                    val flatHeaders = headers.entries.flatMap { listOf(it.key, it.value) }.toTypedArray()
                    putExtra("headers", flatHeaders)
                    headers["User-Agent"]?.let { putExtra("user_agent", it) }
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Harici Oynatıcı Seç").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }
}
