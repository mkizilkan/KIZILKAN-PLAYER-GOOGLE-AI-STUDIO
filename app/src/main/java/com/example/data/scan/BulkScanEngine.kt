package com.example.data.scan

import android.content.Context
import com.example.data.db.ScanSessionDao
import com.example.data.db.ScanSessionEntity
import com.example.data.iptv.DirectoryPanel
import com.example.data.iptv.MagAccountStatus
import com.example.data.iptv.MagBudgetProfile
import com.example.data.iptv.MagCandidateKind
import com.example.data.iptv.MagDiscoveryCandidate
import com.example.data.iptv.MagDiscoveryScope
import com.example.data.iptv.MagHostFailover
import com.example.data.iptv.MagHostRateGate
import com.example.data.iptv.MagPortalDiscovery
import com.example.data.iptv.MagResponseFingerprinter
import com.example.data.iptv.StalkerClient
import com.example.data.iptv.XtreamClient
import com.example.data.net.HttpClients
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class BulkMagPhase(val label: String) {
    IDLE("Hazır"),
    DISCOVERY("Faz 1: Port & Yol Keşfi"),
    SELECTION("Faz 2: Portal Seçimi"),
    ACCOUNTS("Faz 3: MAC Doğrulama"),
    COMPLETED("Tamamlandı")
}

data class MagBulkResultItem(
    val id: String,
    val inputPortal: String,
    val endpoint: String,
    val mac: String,
    val profile: String,
    val status: MagAccountStatus,
    val expDate: String = "",
    val liveCategories: Int = 0,
    val vodCategories: Int = 0,
    val seriesCategories: Int = 0,
    val detail: String = "",
    val latencyMs: Long = 0L,
    val frameVerified: Boolean? = null,
    val frameReason: String = ""
)

data class MagBulkUiState(
    val sessionId: String = "",
    val phase: BulkMagPhase = BulkMagPhase.IDLE,
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val statusMessage: String = "",
    val discoveredCandidates: List<MagDiscoveryCandidate> = emptyList(),
    val selectedCandidateIds: Set<String> = emptySet(),
    val pendingMacs: List<String> = emptyList(),
    val pendingExplicitPairs: List<Pair<String, String>> = emptyList(),
    val totalJobs: Int = 0,
    val processedJobs: Int = 0,
    val results: List<MagBulkResultItem> = emptyList(),
    val selectedResultIds: Set<String> = emptySet(),
    val concurrency: Int = 10,
    val useProxyPool: Boolean = false,
    val verifyFirstFrame: Boolean = false,
    val manualSelectionMode: Boolean = false,
    val preferredProfile: String = "MAG254"
) {
    val uncertainCount: Int
        get() = results.count {
            it.status == MagAccountStatus.UNVERIFIED ||
                it.status == MagAccountStatus.PROBABLE ||
                it.status == MagAccountStatus.PROTECTED ||
                it.status == MagAccountStatus.ERROR
        }
}

enum class XtreamAccountScanStatus(val key: String, val label: String) {
    ACTIVE("active", "Aktif"),
    EXPIRED("expired", "Süresi Doldu"),
    PROTECTED("protected", "Korumalı / 429"),
    FAILED("failed", "Başarısız")
}

data class XtreamBulkResultItem(
    val id: String,
    val displayName: String,
    val resolvedHost: String,
    val username: String,
    val password: String,
    val panelName: String = "",
    val panelCode: String = "",
    val status: XtreamAccountScanStatus,
    val expDate: String = "",
    val maxConnections: Int = 1,
    val activeConnections: Int = 0,
    val detail: String = "",
    val latencyMs: Long = 0L,
    val frameVerified: Boolean? = null,
    val frameReason: String = ""
)

data class XtreamBulkUiState(
    val sessionId: String = "",
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val statusMessage: String = "",
    val totalJobs: Int = 0,
    val processedJobs: Int = 0,
    val results: List<XtreamBulkResultItem> = emptyList(),
    val selectedResultIds: Set<String> = emptySet(),
    val concurrency: Int = 12,
    val useProxyPool: Boolean = false,
    val verifyFirstFrame: Boolean = false
) {
    val retryableCount: Int
        get() = results.count {
            it.status == XtreamAccountScanStatus.PROTECTED || it.status == XtreamAccountScanStatus.FAILED
        }
}

/**
 * Resumable Bulk MAG (3-phase) & Bulk Xtream scan orchestrator with:
 * - MAC-independent host discovery (55+ ports, 14+ paths, version.js/xpcom, DoH failover)
 * - Automatic or Manual ("Ben seçeceğim") candidate selection
 * - Per-host 429 exponential backoff & WAF protection gate
 * - ProxyPoolManager rotation
 * - Optional Media3 FrameProbe first-frame verification
 * - Atomic Room ScanSessionEntity checkpointing & crash/pause recovery
 * - Retry Uncertain second pass
 */
class BulkScanEngine(
    private val context: Context,
    private val scanSessionDao: ScanSessionDao,
    private val proxyPoolManager: ProxyPoolManager
) {
    private val _magState = MutableStateFlow(MagBulkUiState())
    val magState: StateFlow<MagBulkUiState> = _magState.asStateFlow()

    private val _xtreamState = MutableStateFlow(XtreamBulkUiState())
    val xtreamState: StateFlow<XtreamBulkUiState> = _xtreamState.asStateFlow()

    private val magRateGate = MagHostRateGate()
    private val xtreamRateGate = MagHostRateGate()

    fun toggleMagPause() {
        _magState.update { it.copy(isPaused = !it.isPaused) }
    }

    fun toggleXtreamPause() {
        _xtreamState.update { it.copy(isPaused = !it.isPaused) }
    }

    fun toggleMagCandidateSelection(candidateId: String) {
        _magState.update { st ->
            val next = if (candidateId in st.selectedCandidateIds) {
                st.selectedCandidateIds - candidateId
            } else {
                st.selectedCandidateIds + candidateId
            }
            st.copy(selectedCandidateIds = next)
        }
    }

    fun toggleMagResultSelection(resultId: String) {
        _magState.update { st ->
            val next = if (resultId in st.selectedResultIds) st.selectedResultIds - resultId else st.selectedResultIds + resultId
            st.copy(selectedResultIds = next)
        }
    }

    fun selectAllAddableMagResults() {
        _magState.update { st ->
            val ids = st.results
                .filter { it.status == MagAccountStatus.VALID || it.status == MagAccountStatus.PROBABLE }
                .map { it.id }
                .toSet()
            st.copy(selectedResultIds = ids)
        }
    }

    fun toggleXtreamResultSelection(resultId: String) {
        _xtreamState.update { st ->
            val next = if (resultId in st.selectedResultIds) st.selectedResultIds - resultId else st.selectedResultIds + resultId
            st.copy(selectedResultIds = next)
        }
    }

    fun selectAllActiveXtreamResults() {
        _xtreamState.update { st ->
            val ids = st.results.filter { it.status == XtreamAccountScanStatus.ACTIVE }.map { it.id }.toSet()
            st.copy(selectedResultIds = ids)
        }
    }

    /**
     * Phase 1 of Bulk MAG scan: MAC-independent host deduplication + portal discovery.
     * In automatic mode proceeds straight to Phase 3 (MAC verification);
     * in manual mode pauses in Phase 2 (SELECTION) for user to pick candidates.
     */
    suspend fun startBulkMagScan(
        portalsInput: List<String>,
        macsInput: List<String>,
        explicitPairs: List<Pair<String, String>> = emptyList(),
        scope: MagDiscoveryScope = MagDiscoveryScope.FALLBACK,
        budgetProfile: MagBudgetProfile = MagBudgetProfile.BALANCED,
        concurrency: Int = 10,
        manualSelectionMode: Boolean = false,
        useProxyPool: Boolean = false,
        verifyFirstFrame: Boolean = false,
        preferredProfile: String = "MAG254"
    ) = withContext(Dispatchers.IO) {
        magRateGate.clear()
        val sessionId = "mag_${UUID.randomUUID().toString().take(8)}"
        val uniquePortals = (portalsInput + explicitPairs.map { it.first })
            .map { HttpClients.normalizeBaseUrl(it) }
            .filter { it.isNotBlank() }
            .distinct()
        val uniqueMacs = (macsInput + explicitPairs.map { it.second })
            .mapNotNull { MacRangeGenerator.normalizeMac(it) }
            .distinct()

        if (uniquePortals.isEmpty() || uniqueMacs.isEmpty()) {
            _magState.update { it.copy(statusMessage = "En az bir portal adresi ve bir MAC adresi girin.", isRunning = false) }
            return@withContext
        }

        val safeConcurrency = concurrency.coerceIn(1, 100)
        _magState.value = MagBulkUiState(
            sessionId = sessionId,
            phase = BulkMagPhase.DISCOVERY,
            isRunning = true,
            isPaused = false,
            statusMessage = "${uniquePortals.size} benzersiz hostta MAC-bağımsız port ve yol keşfi başlıyor…",
            pendingMacs = uniqueMacs,
            pendingExplicitPairs = explicitPairs,
            concurrency = safeConcurrency,
            useProxyPool = useProxyPool,
            verifyFirstFrame = verifyFirstFrame,
            manualSelectionMode = manualSelectionMode,
            preferredProfile = preferredProfile
        )

        val discovered = mutableListOf<MagDiscoveryCandidate>()
        try {
            for ((idx, portal) in uniquePortals.withIndex()) {
                currentCoroutineContext().ensureActive()
                waitWhileMagPaused()
                val client = pickClient(useProxyPool, timeoutSec = 7L)
                val report = MagPortalDiscovery.discoverHost(
                    rawPortalInput = portal,
                    scope = scope,
                    budgetProfile = budgetProfile,
                    client = client,
                    rateGate = magRateGate,
                    onCandidate = { cand ->
                        synchronized(discovered) {
                            if (discovered.none { it.endpoint == cand.endpoint }) {
                                discovered.add(cand)
                                _magState.update { st ->
                                    val autoSel = if (cand.kind != MagCandidateKind.PROTECTED) {
                                        st.selectedCandidateIds + cand.id
                                    } else st.selectedCandidateIds
                                    st.copy(
                                        discoveredCandidates = discovered.toList(),
                                        selectedCandidateIds = autoSel
                                    )
                                }
                            }
                        }
                    },
                    onProgress = { prog ->
                        _magState.update {
                            it.copy(statusMessage = "[${idx + 1}/${uniquePortals.size}] ${prog.host}: ${prog.stage}")
                        }
                    }
                )
                // If passive discovery found nothing, provide a handshake-fallback candidate on entered host
                if (report.candidates.isEmpty()) {
                    val fallbackEp = "${portal.trimEnd('/').removeSuffix("/c")}/portal.php"
                    val fb = MagDiscoveryCandidate(
                        id = "fb_${portal.hashCode()}",
                        inputUrl = portal,
                        endpoint = fallbackEp,
                        origin = portal,
                        port = 80,
                        kind = MagCandidateKind.FINGERPRINT,
                        confidence = com.example.data.iptv.MagPortalConfidence.WEAK,
                        family = com.example.data.iptv.MagPortalFamily.CLASSIC,
                        resolvedBy = "handshake-fallback",
                        evidence = emptyList()
                    )
                    discovered.add(fb)
                    _magState.update { st ->
                        st.copy(
                            discoveredCandidates = discovered.toList(),
                            selectedCandidateIds = st.selectedCandidateIds + fb.id
                        )
                    }
                }
            }

            if (manualSelectionMode) {
                _magState.update {
                    it.copy(
                        phase = BulkMagPhase.SELECTION,
                        isRunning = false,
                        statusMessage = "${discovered.size} portal adayı bulundu. Doğrulamak istediklerinizi seçip devam edin."
                    )
                }
                return@withContext
            }

            val autoSelected = discovered
                .filter { it.kind != MagCandidateKind.PROTECTED }
                .ifEmpty { discovered }
            executeMagAccountPhase(
                sessionId = sessionId,
                endpoints = autoSelected.map { it.inputUrl to it.endpoint },
                macs = uniqueMacs,
                explicitPairs = explicitPairs,
                concurrency = safeConcurrency,
                useProxyPool = useProxyPool,
                verifyFirstFrame = verifyFirstFrame,
                preferredProfile = preferredProfile,
                existingResults = emptyList(),
                startIndex = 0
            )
        } catch (ce: CancellationException) {
            _magState.update { it.copy(isRunning = false, statusMessage = "MAG taraması durduruldu.") }
            throw ce
        }
    }

    /** Phase 2 -> Phase 3 trigger when user confirms candidate selection in manual mode. */
    suspend fun proceedWithSelectedMagCandidates() = withContext(Dispatchers.IO) {
        val st = _magState.value
        val chosen = st.discoveredCandidates.filter { it.id in st.selectedCandidateIds }
        if (chosen.isEmpty()) {
            _magState.update { it.copy(statusMessage = "Lütfen en az bir portal adayı seçin.") }
            return@withContext
        }
        executeMagAccountPhase(
            sessionId = st.sessionId.ifBlank { "mag_${UUID.randomUUID().toString().take(8)}" },
            endpoints = chosen.map { it.inputUrl to it.endpoint },
            macs = st.pendingMacs,
            explicitPairs = st.pendingExplicitPairs,
            concurrency = st.concurrency,
            useProxyPool = st.useProxyPool,
            verifyFirstFrame = st.verifyFirstFrame,
            preferredProfile = st.preferredProfile,
            existingResults = emptyList(),
            startIndex = 0
        )
    }

    /** Retry Pass: re-tests only UNVERIFIED / PROBABLE / PROTECTED / ERROR items with generous timeout. */
    suspend fun retryUncertainMagResults() = withContext(Dispatchers.IO) {
        val st = _magState.value
        val toRetry = st.results.filter {
            it.status == MagAccountStatus.UNVERIFIED ||
                it.status == MagAccountStatus.PROBABLE ||
                it.status == MagAccountStatus.PROTECTED ||
                it.status == MagAccountStatus.ERROR
        }
        if (toRetry.isEmpty()) return@withContext
        magRateGate.clear()
        val kept = st.results.filterNot { r -> toRetry.any { it.id == r.id } }
        val retryJobs = toRetry.map { Triple(it.inputPortal, it.endpoint, it.mac) }
        runMagJobsLoop(
            sessionId = st.sessionId.ifBlank { "mag_retry_${UUID.randomUUID().toString().take(6)}" },
            jobs = retryJobs,
            concurrency = st.concurrency.coerceAtMost(6),
            timeoutSec = 12L,
            useProxyPool = st.useProxyPool,
            verifyFirstFrame = st.verifyFirstFrame,
            preferredProfile = st.preferredProfile,
            initialResults = kept,
            startIndex = 0
        )
    }

    private suspend fun executeMagAccountPhase(
        sessionId: String,
        endpoints: List<Pair<String, String>>,
        macs: List<String>,
        explicitPairs: List<Pair<String, String>>,
        concurrency: Int,
        useProxyPool: Boolean,
        verifyFirstFrame: Boolean,
        preferredProfile: String,
        existingResults: List<MagBulkResultItem>,
        startIndex: Int
    ) {
        val jobs = linkedSetOf<Triple<String, String, String>>()
        val epByInput = endpoints.groupBy { HttpClients.normalizeBaseUrl(it.first) }
        explicitPairs.forEach { (inPortal, mac) ->
            val normP = HttpClients.normalizeBaseUrl(inPortal)
            val normM = MacRangeGenerator.normalizeMac(mac) ?: return@forEach
            val resolvedList = epByInput[normP].orEmpty()
            if (resolvedList.isNotEmpty()) {
                resolvedList.forEach { (inp, ep) ->
                    if (jobs.size < MacRangeGenerator.MAX_BULK_MAG_JOBS) jobs.add(Triple(inp, ep, normM))
                }
            }
        }
        outer@ for ((inp, ep) in endpoints) {
            for (mac in macs) {
                if (jobs.size >= MacRangeGenerator.MAX_BULK_MAG_JOBS) break@outer
                jobs.add(Triple(inp, ep, mac))
            }
        }
        runMagJobsLoop(
            sessionId = sessionId,
            jobs = jobs.toList(),
            concurrency = concurrency,
            timeoutSec = 8L,
            useProxyPool = useProxyPool,
            verifyFirstFrame = verifyFirstFrame,
            preferredProfile = preferredProfile,
            initialResults = existingResults,
            startIndex = startIndex
        )
    }

    private suspend fun runMagJobsLoop(
        sessionId: String,
        jobs: List<Triple<String, String, String>>,
        concurrency: Int,
        timeoutSec: Long,
        useProxyPool: Boolean,
        verifyFirstFrame: Boolean,
        preferredProfile: String,
        initialResults: List<MagBulkResultItem>,
        startIndex: Int
    ) {
        val accumulated = initialResults.toMutableList()
        _magState.update {
            it.copy(
                sessionId = sessionId,
                phase = BulkMagPhase.ACCOUNTS,
                isRunning = true,
                isPaused = false,
                totalJobs = jobs.size,
                processedJobs = startIndex,
                results = accumulated.toList(),
                statusMessage = "MAC doğrulaması sürüyor ($startIndex/${jobs.size})…"
            )
        }
        saveMagCheckpoint(sessionId, jobs, startIndex, accumulated, "RUNNING", concurrency, useProxyPool, verifyFirstFrame)

        val batchSize = concurrency.coerceIn(1, 24)
        var cursor = startIndex
        try {
            while (cursor < jobs.size) {
                currentCoroutineContext().ensureActive()
                waitWhileMagPaused(
                    onPaused = {
                        saveMagCheckpoint(sessionId, jobs, cursor, accumulated, "PAUSED", concurrency, useProxyPool, verifyFirstFrame)
                    }
                )
                val end = (cursor + batchSize).coerceAtMost(jobs.size)
                val slice = jobs.subList(cursor, end)
                val sem = Semaphore(concurrency.coerceIn(1, 100))
                val batchResults = coroutineScope {
                    slice.mapIndexed { offset, (inputPortal, endpoint, mac) ->
                        async {
                            sem.withPermit {
                                val t0 = System.currentTimeMillis()
                                val client = pickClient(useProxyPool, timeoutSec)
                                val outcome = StalkerClient.verifyAccountRich(
                                    endpoint = endpoint,
                                    macInput = mac,
                                    preferredProfile = preferredProfile,
                                    client = client,
                                    rateGate = magRateGate,
                                    fetchCategoryPreview = true,
                                    resolveSampleLiveUrl = verifyFirstFrame
                                )
                                var frameOk: Boolean? = null
                                var frameReason = ""
                                if (verifyFirstFrame && outcome.status == MagAccountStatus.VALID && outcome.sampleLiveUrl.isNotBlank()) {
                                    val probe = FrameProbe.probe(context, outcome.sampleLiveUrl, outcome.sampleHeaders)
                                    frameOk = probe.hasFrame
                                    frameReason = probe.reason
                                }
                                MagBulkResultItem(
                                    id = "mr_${cursor + offset}_${mac.hashCode()}",
                                    inputPortal = inputPortal,
                                    endpoint = outcome.endpoint,
                                    mac = outcome.mac,
                                    profile = outcome.profile,
                                    status = outcome.status,
                                    expDate = outcome.expDate,
                                    liveCategories = outcome.liveCategories,
                                    vodCategories = outcome.vodCategories,
                                    seriesCategories = outcome.seriesCategories,
                                    detail = outcome.detail,
                                    latencyMs = System.currentTimeMillis() - t0,
                                    frameVerified = frameOk,
                                    frameReason = frameReason
                                )
                            }
                        }
                    }.awaitAll()
                }
                accumulated.addAll(batchResults)
                cursor = end
                _magState.update { st ->
                    val autoSel = st.selectedResultIds + batchResults
                        .filter { it.status == MagAccountStatus.VALID }
                        .map { it.id }
                    st.copy(
                        processedJobs = cursor,
                        results = accumulated.toList(),
                        selectedResultIds = autoSel,
                        statusMessage = "MAC doğrulaması: $cursor/${jobs.size} • Geçerli: ${accumulated.count { r -> r.status == MagAccountStatus.VALID }}"
                    )
                }
                saveMagCheckpoint(sessionId, jobs, cursor, accumulated, "RUNNING", concurrency, useProxyPool, verifyFirstFrame)
            }

            saveMagCheckpoint(sessionId, jobs, jobs.size, accumulated, "COMPLETED", concurrency, useProxyPool, verifyFirstFrame)
            _magState.update {
                it.copy(
                    phase = BulkMagPhase.COMPLETED,
                    isRunning = false,
                    isPaused = false,
                    statusMessage = "Tamamlandı: ${accumulated.count { r -> r.status == MagAccountStatus.VALID }} geçerli, ${accumulated.count { r -> r.status == MagAccountStatus.PROBABLE }} muhtemel"
                )
            }
        } catch (ce: CancellationException) {
            saveMagCheckpoint(sessionId, jobs, cursor, accumulated, "PAUSED", concurrency, useProxyPool, verifyFirstFrame)
            _magState.update { it.copy(isRunning = false, statusMessage = "Durduruldu ($cursor/${jobs.size} kaydedildi).") }
            throw ce
        }
    }

    /**
     * Bulk Xtream scan with Firebase DNS resolution for server-less combos / panel codes,
     * host 429/WAF protection gate, ProxyPoolManager routing, optional FrameProbe,
     * Pause/Resume/Cancel, and atomic Room checkpointing.
     */
    suspend fun startBulkXtreamScan(
        candidates: List<XtreamBulkCandidate>,
        firebaseDirectory: List<DirectoryPanel>,
        selectedDirectoryHosts: List<String> = emptyList(),
        concurrency: Int = 12,
        timeoutSec: Long = 8L,
        useProxyPool: Boolean = false,
        verifyFirstFrame: Boolean = false
    ) = withContext(Dispatchers.IO) {
        xtreamRateGate.clear()
        val expandedJobs = expandXtreamJobsWithFirebase(candidates, firebaseDirectory, selectedDirectoryHosts)
        if (expandedJobs.isEmpty()) {
            _xtreamState.update {
                it.copy(
                    isRunning = false,
                    statusMessage = "Taranacak geçerli Xtream hesabı bulunamadı (sunucusuz satırlar için Firebase paneli seçin)."
                )
            }
            return@withContext
        }
        val sessionId = "xt_${UUID.randomUUID().toString().take(8)}"
        runXtreamJobsLoop(
            sessionId = sessionId,
            jobs = expandedJobs,
            concurrency = concurrency.coerceIn(1, 100),
            timeoutSec = timeoutSec.coerceIn(4L, 25L),
            useProxyPool = useProxyPool,
            verifyFirstFrame = verifyFirstFrame,
            initialResults = emptyList(),
            startIndex = 0
        )
    }

    suspend fun retryFailedXtreamResults() = withContext(Dispatchers.IO) {
        val st = _xtreamState.value
        val toRetry = st.results.filter {
            it.status == XtreamAccountScanStatus.PROTECTED || it.status == XtreamAccountScanStatus.FAILED
        }
        if (toRetry.isEmpty()) return@withContext
        xtreamRateGate.clear()
        val kept = st.results.filterNot { r -> toRetry.any { it.id == r.id } }
        val jobs = toRetry.map {
            XtreamBulkCandidate(
                id = it.id,
                displayName = it.displayName,
                host = it.resolvedHost,
                username = it.username,
                password = it.password,
                panelCodeOrName = it.panelName
            )
        }
        runXtreamJobsLoop(
            sessionId = st.sessionId.ifBlank { "xt_retry_${UUID.randomUUID().toString().take(6)}" },
            jobs = jobs,
            concurrency = st.concurrency.coerceAtMost(8),
            timeoutSec = 14L,
            useProxyPool = st.useProxyPool,
            verifyFirstFrame = st.verifyFirstFrame,
            initialResults = kept,
            startIndex = 0
        )
    }

    suspend fun resumeCheckpoint(session: ScanSessionEntity) = withContext(Dispatchers.IO) {
        if (session.scanType == "mag_bulk") {
            val jobs = decodeMagJobs(session.candidatesJson)
            val hits = decodeMagResults(session.hitsJson)
            if (jobs.isEmpty()) return@withContext
            runMagJobsLoop(
                sessionId = session.id,
                jobs = jobs,
                concurrency = session.concurrency,
                timeoutSec = 8L,
                useProxyPool = session.useProxyPool,
                verifyFirstFrame = session.verifyFirstFrame,
                preferredProfile = "MAG254",
                initialResults = hits,
                startIndex = session.processedCount.coerceIn(0, jobs.size)
            )
        } else {
            val jobs = decodeXtreamJobs(session.candidatesJson)
            val hits = decodeXtreamResults(session.hitsJson)
            if (jobs.isEmpty()) return@withContext
            runXtreamJobsLoop(
                sessionId = session.id,
                jobs = jobs,
                concurrency = session.concurrency,
                timeoutSec = 8L,
                useProxyPool = session.useProxyPool,
                verifyFirstFrame = session.verifyFirstFrame,
                initialResults = hits,
                startIndex = session.processedCount.coerceIn(0, jobs.size)
            )
        }
    }

    private suspend fun runXtreamJobsLoop(
        sessionId: String,
        jobs: List<XtreamBulkCandidate>,
        concurrency: Int,
        timeoutSec: Long,
        useProxyPool: Boolean,
        verifyFirstFrame: Boolean,
        initialResults: List<XtreamBulkResultItem>,
        startIndex: Int
    ) {
        val accumulated = initialResults.toMutableList()
        _xtreamState.value = XtreamBulkUiState(
            sessionId = sessionId,
            isRunning = true,
            isPaused = false,
            statusMessage = "Xtream taraması başlıyor ($startIndex/${jobs.size})…",
            totalJobs = jobs.size,
            processedJobs = startIndex,
            results = accumulated.toList(),
            selectedResultIds = accumulated.filter { it.status == XtreamAccountScanStatus.ACTIVE }.map { it.id }.toSet(),
            concurrency = concurrency,
            useProxyPool = useProxyPool,
            verifyFirstFrame = verifyFirstFrame
        )
        saveXtreamCheckpoint(sessionId, jobs, startIndex, accumulated, "RUNNING", concurrency, useProxyPool, verifyFirstFrame)

        val batchSize = concurrency.coerceIn(1, 24)
        var cursor = startIndex
        try {
            while (cursor < jobs.size) {
                currentCoroutineContext().ensureActive()
                waitWhileXtreamPaused(
                    onPaused = {
                        saveXtreamCheckpoint(sessionId, jobs, cursor, accumulated, "PAUSED", concurrency, useProxyPool, verifyFirstFrame)
                    }
                )
                val end = (cursor + batchSize).coerceAtMost(jobs.size)
                val slice = jobs.subList(cursor, end)
                val sem = Semaphore(concurrency.coerceIn(1, 100))
                val batchResults = coroutineScope {
                    slice.mapIndexed { offset, job ->
                        async {
                            sem.withPermit {
                                verifySingleXtream(
                                    index = cursor + offset,
                                    job = job,
                                    timeoutSec = timeoutSec,
                                    useProxyPool = useProxyPool,
                                    verifyFirstFrame = verifyFirstFrame
                                )
                            }
                        }
                    }.awaitAll()
                }
                accumulated.addAll(batchResults)
                cursor = end
                _xtreamState.update { st ->
                    val autoSel = st.selectedResultIds + batchResults
                        .filter { it.status == XtreamAccountScanStatus.ACTIVE }
                        .map { it.id }
                    st.copy(
                        processedJobs = cursor,
                        results = accumulated.toList(),
                        selectedResultIds = autoSel,
                        statusMessage = "İlerleme: $cursor/${jobs.size} • Aktif: ${accumulated.count { r -> r.status == XtreamAccountScanStatus.ACTIVE }}"
                    )
                }
                saveXtreamCheckpoint(sessionId, jobs, cursor, accumulated, "RUNNING", concurrency, useProxyPool, verifyFirstFrame)
            }
            saveXtreamCheckpoint(sessionId, jobs, jobs.size, accumulated, "COMPLETED", concurrency, useProxyPool, verifyFirstFrame)
            _xtreamState.update {
                it.copy(
                    isRunning = false,
                    isPaused = false,
                    statusMessage = "Tamamlandı: ${accumulated.count { r -> r.status == XtreamAccountScanStatus.ACTIVE }} aktif hesap"
                )
            }
        } catch (ce: CancellationException) {
            saveXtreamCheckpoint(sessionId, jobs, cursor, accumulated, "PAUSED", concurrency, useProxyPool, verifyFirstFrame)
            _xtreamState.update { it.copy(isRunning = false, statusMessage = "Durduruldu ($cursor/${jobs.size} kaydedildi).") }
            throw ce
        }
    }

    private suspend fun verifySingleXtream(
        index: Int,
        job: XtreamBulkCandidate,
        timeoutSec: Long,
        useProxyPool: Boolean,
        verifyFirstFrame: Boolean
    ): XtreamBulkResultItem {
        val started = System.currentTimeMillis()
        val baseHost = HttpClients.normalizeBaseUrl(job.host)
        xtreamRateGate.protectionFor(baseHost)?.let { prot ->
            return XtreamBulkResultItem(
                id = "xr_${index}_${job.username.hashCode()}",
                displayName = job.displayName,
                resolvedHost = baseHost,
                username = job.username,
                password = job.password,
                panelName = job.panelCodeOrName,
                status = XtreamAccountScanStatus.PROTECTED,
                detail = prot.detail,
                latencyMs = System.currentTimeMillis() - started
            )
        }
        xtreamRateGate.awaitPermit(baseHost)
        val client = pickClient(useProxyPool, timeoutSec)
        val authUrl = "$baseHost/player_api.php?username=${java.net.URLEncoder.encode(job.username, "UTF-8")}&password=${java.net.URLEncoder.encode(job.password, "UTF-8")}"
        return try {
            val req = Request.Builder()
                .url(authUrl)
                .header("User-Agent", HttpClients.DEFAULT_UA)
                .build()
            client.newCall(req).execute().use { resp ->
                val headers = linkedMapOf<String, String>()
                resp.headers.names().forEach { n -> resp.header(n)?.let { headers[n] = it } }
                val body = resp.body?.string().orEmpty()
                val prot = MagResponseFingerprinter.observeProtection(resp.code, headers, body)
                if (prot != null) {
                    xtreamRateGate.recordProtection(baseHost, prot)
                    return@use XtreamBulkResultItem(
                        id = "xr_${index}_${job.username.hashCode()}",
                        displayName = job.displayName,
                        resolvedHost = baseHost,
                        username = job.username,
                        password = job.password,
                        panelName = job.panelCodeOrName,
                        status = XtreamAccountScanStatus.PROTECTED,
                        detail = prot.detail,
                        latencyMs = System.currentTimeMillis() - started
                    )
                }
                if (!resp.isSuccessful || body.isBlank()) {
                    return@use XtreamBulkResultItem(
                        id = "xr_${index}_${job.username.hashCode()}",
                        displayName = job.displayName,
                        resolvedHost = baseHost,
                        username = job.username,
                        password = job.password,
                        panelName = job.panelCodeOrName,
                        status = XtreamAccountScanStatus.FAILED,
                        detail = "HTTP ${resp.code}",
                        latencyMs = System.currentTimeMillis() - started
                    )
                }
                xtreamRateGate.recordSuccess(baseHost)
                val root = JSONObject(body)
                val ui = root.optJSONObject("user_info")
                val authOk = ui?.optInt("auth", 0) == 1 || ui?.optString("auth", "") == "1"
                val statusStr = ui?.optString("status", "").orEmpty()
                val expRaw = ui?.optString("exp_date", "").orEmpty()
                val maxConn = ui?.optString("max_connections", "1")?.toIntOrNull() ?: 1
                val activeConn = ui?.optString("active_cons", "0")?.toIntOrNull() ?: 0
                val expFormatted = formatEpoch(expRaw)

                val status = when {
                    authOk && statusStr.equals("Active", true) -> XtreamAccountScanStatus.ACTIVE
                    statusStr.equals("Expired", true) || statusStr.equals("Disabled", true) -> XtreamAccountScanStatus.EXPIRED
                    else -> XtreamAccountScanStatus.FAILED
                }

                var frameVerified: Boolean? = null
                var frameReason = ""
                if (verifyFirstFrame && status == XtreamAccountScanStatus.ACTIVE) {
                    val sampleUrl = fetchSampleXtreamLiveUrl(baseHost, job.username, job.password, client)
                    if (sampleUrl.isNotBlank()) {
                        val fp = FrameProbe.probe(context, sampleUrl, mapOf("User-Agent" to HttpClients.DEFAULT_UA))
                        frameVerified = fp.hasFrame
                        frameReason = fp.reason
                    }
                }

                XtreamBulkResultItem(
                    id = "xr_${index}_${job.username.hashCode()}",
                    displayName = job.displayName,
                    resolvedHost = baseHost,
                    username = job.username,
                    password = job.password,
                    panelName = job.panelCodeOrName,
                    status = status,
                    expDate = expFormatted,
                    maxConnections = maxConn,
                    activeConnections = activeConn,
                    detail = statusStr.ifBlank { if (authOk) "Active" else "Kimlik reddedildi" },
                    latencyMs = System.currentTimeMillis() - started,
                    frameVerified = frameVerified,
                    frameReason = frameReason
                )
            }
        } catch (t: Throwable) {
            XtreamBulkResultItem(
                id = "xr_${index}_${job.username.hashCode()}",
                displayName = job.displayName,
                resolvedHost = baseHost,
                username = job.username,
                password = job.password,
                panelName = job.panelCodeOrName,
                status = XtreamAccountScanStatus.FAILED,
                detail = t.message.orEmpty().take(100),
                latencyMs = System.currentTimeMillis() - started
            )
        }
    }

    private fun fetchSampleXtreamLiveUrl(host: String, user: String, pass: String, client: OkHttpClient): String {
        return runCatching {
            val url = "$host/player_api.php?username=${java.net.URLEncoder.encode(user, "UTF-8")}&password=${java.net.URLEncoder.encode(pass, "UTF-8")}&action=get_live_streams"
            val req = Request.Builder().url(url).header("User-Agent", HttpClients.DEFAULT_UA).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use ""
                val arr = JSONArray(resp.body?.string().orEmpty())
                val first = arr.optJSONObject(0) ?: return@use ""
                val streamId = first.optString("stream_id").ifBlank { first.optInt("stream_id", 0).toString() }
                if (streamId.isBlank() || streamId == "0") ""
                else "$host/live/$user/$pass/$streamId.ts"
            }
        }.getOrDefault("")
    }

    internal fun expandXtreamJobsWithFirebase(
        candidates: List<XtreamBulkCandidate>,
        directory: List<DirectoryPanel>,
        selectedDirectoryHosts: List<String>
    ): List<XtreamBulkCandidate> {
        val maxJobs = 25_000
        val normalizedSelected = selectedDirectoryHosts
            .map { HttpClients.normalizeBaseUrl(it) }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }

        val hostToPanelName = HashMap<String, String>(directory.size * 2)
        for (p in directory) {
            val title = p.effectiveTitle()
            for (h in p.hosts) {
                val norm = HttpClients.normalizeBaseUrl(h).lowercase()
                if (norm.isNotBlank() && !hostToPanelName.containsKey(norm)) {
                    hostToPanelName[norm] = title
                }
            }
        }

        val allDirectoryHosts by lazy {
            directory.flatMap { it.hosts }
                .map { HttpClients.normalizeBaseUrl(it) }
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase() }
        }

        val out = ArrayList<XtreamBulkCandidate>()
        val seenKeys = HashSet<String>()
        for (c in candidates) {
            if (out.size >= maxJobs) break
            if (!c.needsFirebaseLookup) {
                val normHost = HttpClients.normalizeBaseUrl(c.host)
                val key = "${normHost.lowercase()}|${c.username}|${c.password}"
                if (seenKeys.add(key)) {
                    out.add(c.copy(host = normHost))
                }
                continue
            }
            val matchedPanel = if (c.panelCodeOrName.isNotBlank()) {
                val needle = c.panelCodeOrName.trim()
                directory.firstOrNull { p ->
                    p.code.equals(needle, true) ||
                        p.codes.any { it.equals(needle, true) } ||
                        p.panelName.equals(needle, true) ||
                        p.displayName.equals(needle, true) ||
                        p.panelName.contains(needle, true)
                }
            } else null

            val targetHosts = when {
                matchedPanel != null -> matchedPanel.hosts
                    .map { HttpClients.normalizeBaseUrl(it) }
                    .filter { it.isNotBlank() }
                    .distinctBy { it.lowercase() }
                normalizedSelected.isNotEmpty() -> normalizedSelected
                else -> allDirectoryHosts
            }
            for ((idx, normHost) in targetHosts.withIndex()) {
                if (out.size >= maxJobs) break
                val key = "${normHost.lowercase()}|${c.username}|${c.password}"
                if (!seenKeys.add(key)) continue
                val resolvedPanelName = matchedPanel?.effectiveTitle()
                    ?: hostToPanelName[normHost.lowercase()]
                    ?: c.panelCodeOrName
                out.add(
                    c.copy(
                        id = "${c.id}_fb_$idx",
                        host = normHost,
                        panelCodeOrName = resolvedPanelName
                    )
                )
            }
        }
        return out
    }

    private suspend fun pickClient(useProxyPool: Boolean, timeoutSec: Long): OkHttpClient {
        val proxy = if (useProxyPool) proxyPoolManager.nextWorkingProxy() else null
        return if (proxy != null) {
            proxyPoolManager.buildClientForProxy(proxy, timeoutSec)
        } else {
            HttpClients.probeClient.newBuilder()
                .connectTimeout(timeoutSec, TimeUnit.SECONDS)
                .readTimeout(timeoutSec, TimeUnit.SECONDS)
                .build()
        }
    }

    private suspend fun waitWhileMagPaused(onPaused: (suspend () -> Unit)? = null) {
        var notified = false
        while (_magState.value.isPaused) {
            if (!notified) {
                notified = true
                onPaused?.invoke()
            }
            currentCoroutineContext().ensureActive()
            delay(250L)
        }
    }

    private suspend fun waitWhileXtreamPaused(onPaused: (suspend () -> Unit)? = null) {
        var notified = false
        while (_xtreamState.value.isPaused) {
            if (!notified) {
                notified = true
                onPaused?.invoke()
            }
            currentCoroutineContext().ensureActive()
            delay(250L)
        }
    }

    private suspend fun saveMagCheckpoint(
        sessionId: String,
        jobs: List<Triple<String, String, String>>,
        processed: Int,
        results: List<MagBulkResultItem>,
        status: String,
        concurrency: Int,
        useProxyPool: Boolean,
        verifyFirstFrame: Boolean
    ) {
        val candArr = JSONArray()
        jobs.forEach { (inp, ep, mac) ->
            candArr.put(JSONObject().put("i", inp).put("e", ep).put("m", mac))
        }
        val hitArr = JSONArray()
        results.forEach { r ->
            hitArr.put(JSONObject().apply {
                put("id", r.id); put("i", r.inputPortal); put("e", r.endpoint); put("m", r.mac)
                put("p", r.profile); put("s", r.status.key); put("exp", r.expDate)
                put("lc", r.liveCategories); put("vc", r.vodCategories); put("sc", r.seriesCategories)
                put("d", r.detail); put("ms", r.latencyMs)
            })
        }
        scanSessionDao.upsert(
            ScanSessionEntity(
                id = sessionId,
                name = "Çoklu MAG ($processed/${jobs.size})",
                scanType = "mag_bulk",
                totalCount = jobs.size,
                processedCount = processed,
                hitCount = results.count { it.status == MagAccountStatus.VALID },
                status = status,
                candidatesJson = candArr.toString(),
                hitsJson = hitArr.toString(),
                concurrency = concurrency,
                useProxyPool = useProxyPool,
                verifyFirstFrame = verifyFirstFrame,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    private suspend fun saveXtreamCheckpoint(
        sessionId: String,
        jobs: List<XtreamBulkCandidate>,
        processed: Int,
        results: List<XtreamBulkResultItem>,
        status: String,
        concurrency: Int,
        useProxyPool: Boolean,
        verifyFirstFrame: Boolean
    ) {
        val candArr = JSONArray()
        jobs.forEach { j ->
            candArr.put(JSONObject().put("id", j.id).put("n", j.displayName).put("h", j.host).put("u", j.username).put("p", j.password).put("c", j.panelCodeOrName))
        }
        val hitArr = JSONArray()
        results.forEach { r ->
            hitArr.put(JSONObject().apply {
                put("id", r.id); put("n", r.displayName); put("h", r.resolvedHost)
                put("u", r.username); put("p", r.password); put("pn", r.panelName)
                put("s", r.status.key); put("exp", r.expDate); put("mc", r.maxConnections)
                put("d", r.detail); put("ms", r.latencyMs)
            })
        }
        scanSessionDao.upsert(
            ScanSessionEntity(
                id = sessionId,
                name = "Çoklu Xtream ($processed/${jobs.size})",
                scanType = "panel_combo",
                totalCount = jobs.size,
                processedCount = processed,
                hitCount = results.count { it.status == XtreamAccountScanStatus.ACTIVE },
                status = status,
                candidatesJson = candArr.toString(),
                hitsJson = hitArr.toString(),
                concurrency = concurrency,
                useProxyPool = useProxyPool,
                verifyFirstFrame = verifyFirstFrame,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    private fun decodeMagJobs(json: String): List<Triple<String, String, String>> = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).mapNotNull { idx ->
            val o = arr.optJSONObject(idx) ?: return@mapNotNull null
            Triple(o.optString("i"), o.optString("e"), o.optString("m"))
        }
    }.getOrDefault(emptyList())

    private fun decodeMagResults(json: String): List<MagBulkResultItem> = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).mapNotNull { idx ->
            val o = arr.optJSONObject(idx) ?: return@mapNotNull null
            val st = MagAccountStatus.entries.firstOrNull { it.key == o.optString("s") } ?: MagAccountStatus.ERROR
            MagBulkResultItem(
                id = o.optString("id", "mr_$idx"),
                inputPortal = o.optString("i"),
                endpoint = o.optString("e"),
                mac = o.optString("m"),
                profile = o.optString("p", "MAG254"),
                status = st,
                expDate = o.optString("exp"),
                liveCategories = o.optInt("lc"),
                vodCategories = o.optInt("vc"),
                seriesCategories = o.optInt("sc"),
                detail = o.optString("d"),
                latencyMs = o.optLong("ms")
            )
        }
    }.getOrDefault(emptyList())

    private fun decodeXtreamJobs(json: String): List<XtreamBulkCandidate> = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).mapNotNull { idx ->
            val o = arr.optJSONObject(idx) ?: return@mapNotNull null
            XtreamBulkCandidate(
                id = o.optString("id", "xt_$idx"),
                displayName = o.optString("n"),
                host = o.optString("h"),
                username = o.optString("u"),
                password = o.optString("p"),
                panelCodeOrName = o.optString("c")
            )
        }
    }.getOrDefault(emptyList())

    private fun decodeXtreamResults(json: String): List<XtreamBulkResultItem> = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).mapNotNull { idx ->
            val o = arr.optJSONObject(idx) ?: return@mapNotNull null
            val st = XtreamAccountScanStatus.entries.firstOrNull { it.key == o.optString("s") } ?: XtreamAccountScanStatus.FAILED
            XtreamBulkResultItem(
                id = o.optString("id", "xr_$idx"),
                displayName = o.optString("n"),
                resolvedHost = o.optString("h"),
                username = o.optString("u"),
                password = o.optString("p"),
                panelName = o.optString("pn"),
                status = st,
                expDate = o.optString("exp"),
                maxConnections = o.optInt("mc", 1),
                detail = o.optString("d"),
                latencyMs = o.optLong("ms")
            )
        }
    }.getOrDefault(emptyList())

    private fun formatEpoch(raw: String): String {
        val sec = raw.trim().toLongOrNull() ?: return raw
        if (sec <= 0L) return ""
        return java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            .format(java.util.Date(sec * 1000L))
    }
}
