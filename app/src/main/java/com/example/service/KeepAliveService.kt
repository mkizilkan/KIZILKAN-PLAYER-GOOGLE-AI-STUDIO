package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import java.util.concurrent.atomic.AtomicInteger

/**
 * Reference-counted foreground service helper (H5a) keeping long-running catalog imports,
 * MAG/Xtream refreshes, EPG updates, Drive backups, and downloads alive when the app
 * temporarily moves to the background.
 */
object KeepAlive {
    private val refCount = AtomicInteger(0)
    @Volatile var onTimeoutHook: ((Int) -> Unit)? = null

    fun activeCount(): Int = refCount.get()

    fun acquire(context: Context, label: String) {
        val count = refCount.incrementAndGet()
        val appCtx = context.applicationContext
        val intent = Intent(appCtx, KeepAliveService::class.java).apply {
            action = KeepAliveService.ACTION_START_OR_UPDATE
            putExtra(KeepAliveService.EXTRA_LABEL, label)
            putExtra(KeepAliveService.EXTRA_COUNT, count)
        }
        runCatching {
            ContextCompat.startForegroundService(appCtx, intent)
        }
    }

    fun update(context: Context, label: String) {
        val count = refCount.get()
        if (count <= 0) return
        val appCtx = context.applicationContext
        val intent = Intent(appCtx, KeepAliveService::class.java).apply {
            action = KeepAliveService.ACTION_START_OR_UPDATE
            putExtra(KeepAliveService.EXTRA_LABEL, label)
            putExtra(KeepAliveService.EXTRA_COUNT, count)
        }
        runCatching {
            appCtx.startService(intent)
        }
    }

    fun release(context: Context) {
        val remaining = refCount.updateAndGet { cur -> (cur - 1).coerceAtLeast(0) }
        val appCtx = context.applicationContext
        if (remaining == 0) {
            runCatching {
                appCtx.stopService(Intent(appCtx, KeepAliveService::class.java))
            }
        }
    }
}

/**
 * Foreground service of type `dataSync` (H5a) with Android 15 (API 35) `onTimeout` compliance.
 */
class KeepAliveService : Service() {

    companion object {
        const val CHANNEL_ID = "kizilkan_keepalive"
        const val NOTIF_ID = 4101
        const val ACTION_START_OR_UPDATE = "com.example.service.KEEPALIVE_START_OR_UPDATE"
        const val EXTRA_LABEL = "extra_label"
        const val EXTRA_COUNT = "extra_count"
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val label = intent?.getStringExtra(EXTRA_LABEL)?.takeIf { it.isNotBlank() }
            ?: "Katalog ve senkronizasyon görevi sürüyor…"
        val count = intent?.getIntExtra(EXTRA_COUNT, 1) ?: 1
        val notif = buildNotification(label, count)
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(this, NOTIF_ID, notif, fgsType)
        }.onFailure {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        runCatching { KeepAlive.onTimeoutHook?.invoke(fgsType) }
        stopSelf()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "KIZILKAN Arka Plan Görevleri",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Liste yükleme, yenileme, EPG ve indirme işlemleri sırasında bağlantıyı canlı tutar."
                    setShowBadge(false)
                }
                nm.createNotificationChannel(ch)
            }
        }
    }

    private fun buildNotification(label: String, activeCount: Int): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(this, 0, launchIntent, piFlags)

        val title = if (activeCount > 1) {
            "KIZILKAN Player · $activeCount aktif işlem"
        } else {
            "KIZILKAN Player"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(label)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(pendingIntent)
            .build()
    }
}
