package com.example.data.db

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class DatabaseGateState {
    data object Checking : DatabaseGateState()
    data object Ready : DatabaseGateState()
    data class Failed(
        val title: String,
        val detail: String,
        val dbPath: String
    ) : DatabaseGateState()
}

/**
 * Pre-flight Room database verifier and non-destructive recovery coordinator (H3).
 * Verifies the database can open and migrate cleanly BEFORE ViewModel/DAOs access it.
 * Never deletes user data unless an explicit backup copy has been written and verified first.
 */
object DatabaseGate {
    private const val TAG = "KizilkanDBGate"

    fun verifySync(context: Context): DatabaseGateState {
        val appCtx = context.applicationContext
        val dbFile = appCtx.getDatabasePath(AppDatabase.DB_NAME)
        return try {
            val db = AppDatabase.getInstance(appCtx)
            // Force Room to open, run migrations, and validate schema identity hash
            db.openHelper.writableDatabase.query("SELECT 1").use { cursor ->
                cursor.moveToFirst()
            }
            DatabaseGateState.Ready
        } catch (t: Throwable) {
            Log.e(TAG, "DB_GATE_OPEN_FAILED: ${t.message}", t)
            AppDatabase.closeAndClearInstance()
            DatabaseGateState.Failed(
                title = "Veritabanı Açılamadı",
                detail = t.message?.takeIf { it.isNotBlank() }
                    ?: "Veritabanı sürüm uyuşmazlığı veya dosya hasarı algılandı.",
                dbPath = dbFile.absolutePath
            )
        }
    }

    suspend fun verify(context: Context): DatabaseGateState = withContext(Dispatchers.IO) {
        verifySync(context)
    }

    /**
     * Copies the SQLite database file (plus -wal and -shm companions if present) into a timestamped
     * backup folder and verifies the copied bytes exist before reporting success.
     */
    suspend fun backupDatabaseFiles(context: Context): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val appCtx = context.applicationContext
            val mainDb = appCtx.getDatabasePath(AppDatabase.DB_NAME)
            if (!mainDb.exists() || mainDb.length() <= 0L) {
                throw IOException("Yedeklenecek veritabanı dosyası bulunamadı.")
            }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val rootDir = appCtx.getExternalFilesDir(null) ?: appCtx.filesDir
            val backupDir = File(rootDir, "db_backups/kizilkan_db_$stamp").apply {
                if (!exists() && !mkdirs()) {
                    throw IOException("Yedek klasörü oluşturulamadı.")
                }
            }
            val suffixes = listOf("", "-wal", "-shm")
            var copiedMain: File? = null
            for (suffix in suffixes) {
                val src = File(mainDb.absolutePath + suffix)
                if (src.exists() && src.isFile) {
                    val dst = File(backupDir, src.name)
                    src.copyTo(dst, overwrite = true)
                    if (suffix.isEmpty()) {
                        if (!dst.exists() || dst.length() != src.length() || dst.length() <= 0L) {
                            throw IOException("Yedek dosyası doğrulanamadı.")
                        }
                        copiedMain = dst
                    }
                }
            }
            copiedMain ?: throw IOException("Ana veritabanı yedeği doğrulanamadı.")
            backupDir
        }
    }

    /**
     * H3 strict rule: First creates and verifies a backup copy of the existing database.
     * If backup fails for any reason, NOTHING is deleted and the failure is returned.
     * Only after backup succeeds are the database files cleared and freshly re-verified.
     */
    suspend fun backupAndReset(context: Context): Result<File> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        AppDatabase.closeAndClearInstance()
        val backupRes = backupDatabaseFiles(appCtx)
        if (backupRes.isFailure) {
            Log.e(TAG, "DB_RESET_ABORTED_NO_BACKUP: ${backupRes.exceptionOrNull()?.message}")
            return@withContext backupRes
        }
        val backupDir = backupRes.getOrThrow()
        runCatching {
            val mainDb = appCtx.getDatabasePath(AppDatabase.DB_NAME)
            listOf("", "-wal", "-shm", "-journal").forEach { suffix ->
                val f = File(mainDb.absolutePath + suffix)
                if (f.exists()) f.delete()
            }
            when (val check = verify(appCtx)) {
                is DatabaseGateState.Ready -> backupDir
                is DatabaseGateState.Failed -> throw IOException("Sıfırlama sonrası veritabanı açılamadı: ${check.detail}")
                DatabaseGateState.Checking -> backupDir
            }
        }
    }
}
