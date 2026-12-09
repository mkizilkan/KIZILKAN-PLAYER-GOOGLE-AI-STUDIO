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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Reference-counted foreground service coordinator (H5a):
 * - Each active job holds a unique token mapped to its Turkish status label.
 * - Starts KeepAliveService ONLY on empty -> non-empty transition.
 * - NEVER calls external stopService() (which crashes Android if startForeground() hasn't run yet).
 * - Instead, KeepAliveService observes [labels] and cleanly stops ITSELF once empty.
 */
object KeepAlive {
    private val holders = ConcurrentHashMap<String, String>()
    private val _labels = MutableStateFlow<List<String>>(emptyList())
    val labels: StateFlow<List<String>> = _labels.asStateFlow()

    @Volatile var lastStartError: String? = null
    @Volatile var onTimeoutHook: ((Int) -> Unit)? = null

    fun activeCount(): Int = holders.size

    fun acquire(context: Context?, token: String, label: String) {
        val wasEmpty = holders.isEmpty()
        holders[token] = label
        _labels.value = holders.values.toList()
        if (wasEmpty && context != null) {
            val appCtx = context.applicationContext
            runCatching {
                ContextCompat.startForegroundService(
                    appCtx,
                    Intent(appCtx, KeepAliveService::class.java)
                )
            }.onFailure { err ->
                lastStartError = "${err::class.java.simpleName}: ${err.message}"
            }
        }
    }

    /** Convenience overload generating a token automatically and returning it for release. */
    fun acquire(context: Context, label: String): String {
        val token = "ka_${UUID.randomUUID()}"
        acquire(context, token, label)
        return token
    }

    fun update(token: String, label: String) {
        if (holders.containsKey(token)) {
            holders[token] = label
            _labels.value = holders.values.toList()
        }
    }

    fun release(token: String) {
        holders.remove(token)
        _labels.value = holders.values.toList()
    }

    /** Test-only reset helper. */
    fun clearAllForTest() {
        holders.clear()
        _labels.value = emptyList()
        lastStartError = null
    }
}

/**
 * Foreground service of type `dataSync` (H5a) with strict 5-second startForeground compliance
 * and Android 15 (API 35) `onTimeout` self-termination.
 */
class KeepAliveService : Service() {

    companion object {
        const val CHANNEL_ID = "kizilkan_keepalive"
        const val NOTIF_ID = 4101
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watchJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        // CRITICAL (H5a): Always call startForeground IMMEDIATELY even if labels is already empty,
        // avoiding ForegroundServiceDidNotStartInTimeException.
        val currentLabels = KeepAlive.labels.value
        val notif = buildNotification(currentLabels)
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        val started = runCatching {
            ServiceCompat.startForeground(this, NOTIF_ID, notif, fgsType)
            true
        }.getOrDefault(false)

        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (currentLabels.isEmpty()) {
            stopGracefully()
            return START_NOT_STICKY
        }

        startWatchingLabels()
        return START_NOT_STICKY
    }

    private fun startWatchingLabels() {
        if (watchJob?.isActive == true) return
        watchJob = serviceScope.launch {
            KeepAlive.labels.collect { activeLabels ->
                if (activeLabels.isEmpty()) {
                    stopGracefully()
                } else {
                    val nm = getSystemService(NotificationManager::class.java)
                    nm?.notify(NOTIF_ID, buildNotification(activeLabels))
                }
            }
        }
    }

    private fun stopGracefully() {
        watchJob?.cancel()
        watchJob = null
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        runCatching { KeepAlive.onTimeoutHook?.invoke(fgsType) }
        stopGracefully()
    }

    override fun onDestroy() {
        watchJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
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

    private fun buildNotification(labels: List<String>): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(this, 0, launchIntent, piFlags)

        val count = labels.size
        val title = if (count > 1) {
            "KIZILKAN Player · $count aktif işlem"
        } else {
            "KIZILKAN Player"
        }
        val text = when {
            labels.isEmpty() -> "Arka plan görevi tamamlanıyor…"
            labels.size == 1 -> labels.first()
            else -> labels.take(2).joinToString(" • ")
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(pendingIntent)
            .build()
    }
}
