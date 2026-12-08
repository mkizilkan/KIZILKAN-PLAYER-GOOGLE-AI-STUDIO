package com.example.data.diagnostics

import com.example.data.db.FlightEventDao
import com.example.data.db.FlightEventEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FlightRecorder(private val dao: FlightEventDao) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun observeRecent(limit: Int = 250): Flow<List<FlightEventEntity>> = dao.observeRecent(limit)

    fun log(
        category: String,
        eventName: String,
        message: String = "",
        severity: String = "INFO",
        details: Map<String, Any?> = emptyMap()
    ) {
        scope.launch {
            runCatching {
                val safeMsg = redactSensitive(message)
                val obj = JSONObject()
                details.forEach { (k, v) ->
                    val lk = k.lowercase()
                    val safeVal = if (lk.contains("pass") || lk.contains("token") || lk.contains("pin") || lk.contains("mac") || lk.contains("cookie") || lk.contains("auth")) {
                        "***REDACTED***"
                    } else {
                        redactSensitive(v?.toString().orEmpty())
                    }
                    obj.put(k, safeVal)
                }
                dao.insert(
                    FlightEventEntity(
                        timestampMs = System.currentTimeMillis(),
                        category = category,
                        eventName = eventName,
                        severity = severity,
                        message = safeMsg,
                        detailsJson = obj.toString()
                    )
                )
                dao.trimOld(1500)
            }
        }
    }

    suspend fun clear() = dao.clearAll()

    suspend fun exportMarkdown(): String {
        val events = dao.getRecent(500)
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        val sb = StringBuilder()
        sb.appendLine("# KIZILKAN Player — Flight Recorder Raporu")
        sb.appendLine("- Oluşturma: ${fmt.format(Date())}")
        sb.appendLine("- Veritabanı Sürümü: v${com.example.data.db.AppDatabase.CURRENT_VERSION}")
        sb.appendLine("- Kayıt Sayısı: ${events.size}")
        sb.appendLine("- Gizlilik: Parola, token, MAC, PIN ve çerez bilgileri otomatik maskelenmiştir.")
        sb.appendLine()
        events.forEach { e ->
            sb.appendLine("- `[${fmt.format(Date(e.timestampMs))}]` **${e.severity}** `${e.category}/${e.eventName}` — ${redactSensitive(e.message)} ${if (e.detailsJson != "{}") "`${redactSensitive(e.detailsJson)}`" else ""}")
        }
        return sb.toString()
    }

    suspend fun exportJson(): String {
        val events = dao.getRecent(500)
        val arr = JSONArray()
        events.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("timestampMs", e.timestampMs)
                    put("category", e.category)
                    put("eventName", e.eventName)
                    put("severity", e.severity)
                    put("message", redactSensitive(e.message))
                    put("details", redactSensitive(e.detailsJson))
                }
            )
        }
        return JSONObject().apply {
            put("app", "KIZILKAN Player Native")
            put("dbVersion", com.example.data.db.AppDatabase.CURRENT_VERSION)
            put("exportedAt", System.currentTimeMillis())
            put("events", arr)
        }.toString(2)
    }

    companion object {
        private val querySecretRegex = Regex("""(?i)(password|pass|pwd|token|pin|auth|mac)=([^&\s;]+)""")
        private val xtreamPathSecretRegex = Regex("""(?i)/(live|movie|series|timeshift)/([^/\s]+)/([^/\s]+)/""")
        private val macRegex = Regex("""(?i)\b([0-9a-f]{2}:){5}[0-9a-f]{2}\b""")
        private val bearerRegex = Regex("""(?i)Bearer\s+[A-Za-z0-9._\-]+""")

        fun redactSensitive(raw: String): String {
            if (raw.isBlank()) return raw
            var out = querySecretRegex.replace(raw) { m -> "${m.groupValues[1]}=***" }
            out = xtreamPathSecretRegex.replace(out) { m -> "/${m.groupValues[1]}/***/***/" }
            out = macRegex.replace(out, "**:**:**:**:**:**")
            out = bearerRegex.replace(out, "Bearer ***")
            return out
        }
    }
}
