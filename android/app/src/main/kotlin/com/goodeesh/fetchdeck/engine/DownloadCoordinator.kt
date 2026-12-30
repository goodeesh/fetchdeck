package com.goodeesh.fetchdeck.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.util.Log
import com.goodeesh.fetchdeck.data.AppDatabase
import com.goodeesh.fetchdeck.data.DownloadEntity
import com.goodeesh.fetchdeck.data.DownloadKind
import com.goodeesh.fetchdeck.data.DownloadStatus
import com.goodeesh.fetchdeck.data.SegmentEntity
import com.goodeesh.fetchdeck.scheduler.NotificationHelper
import com.goodeesh.fetchdeck.scheduler.TransferScheduler
import com.goodeesh.fetchdeck.storage.OutputExporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import org.json.JSONArray
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class CoordinatorSettings(
    val maxConcurrent: Int = 3,
    val defaultConnections: Int = 8,
    val globalSpeedLimitBps: Long = 0L,
    val wifiOnlyDefault: Boolean = false,
    val dhtEnabled: Boolean = true,
    val maxUploadBps: Long = 0L,
    val seedAfterComplete: Boolean = false,
)

class DownloadCoordinator private constructor(private val context: Context) {
    private val appContext = context.applicationContext
    private val dao = AppDatabase.get(appContext).downloadDao()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(32, 2, TimeUnit.MINUTES))
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    private val rateLimiter = RateLimiter(0L)
    private val httpEngine = HttpMultiSegmentEngine(appContext, okHttpClient, dao, rateLimiter)
    private val hlsEngine = HlsEngine(appContext, okHttpClient, dao, rateLimiter)
    val torrentEngine = TorrentEngine(appContext, dao)
    val ytDlpEngine = YtDlpEngine(appContext, dao)

    @Volatile
    var settings: CoordinatorSettings = CoordinatorSettings()
        private set

    private data class LiveMeta(
        var downloadedBytes: Long = 0L,
        var totalBytes: Long = -1L,
        var speedBps: Long = 0L,
        var uploadSpeedBps: Long = 0L,
        var etaOverrideSeconds: Long = -1L,
        var connectionsActive: Int = 0,
        var peers: Int? = null,
        var seeds: Int? = null,
        var segments: List<SegmentEntity> = emptyList(),
        var lastBytesSample: Long = 0L,
        var lastSampleTimeMs: Long = System.currentTimeMillis(),
    )

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val liveMetaMap = ConcurrentHashMap<String, LiveMeta>()
    private val _snapshots = MutableStateFlow<Map<String, Any?>>(emptyMap())
    val snapshots: StateFlow<Map<String, Any?>> = _snapshots

    private val idleCallbacks = mutableListOf<() -> Unit>()
    private val queueMutex = kotlinx.coroutines.sync.Mutex()
    private val networkCallbackRegistered = java.util.concurrent.atomic.AtomicBoolean(false)

    init {
        scope.launch {
            recoverInterruptedTasks()
            emitSnapshot()
        }
        scope.launch {
            while (isActive) {
                if (activeJobs.isNotEmpty()) {
                    emitSnapshot()
                    updateNotification()
                }
                delay(250L)
            }
        }
        registerNetworkCallback()
    }

    private suspend fun recoverInterruptedTasks() {
        val stuck = dao.getByStatuses(listOf(DownloadStatus.RUNNING, DownloadStatus.PROBING, DownloadStatus.MERGING))
        for (entity in stuck) {
            dao.updateStatus(entity.id, DownloadStatus.PAUSED, "Interrupted when app closed")
        }
    }

    private fun registerNetworkCallback() {
        if (!networkCallbackRegistered.compareAndSet(false, true)) return
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching {
            cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    scope.launch { tryResumeWaitingTasks() }
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                        scope.launch { tryResumeWaitingTasks() }
                    }
                }
            })
        }
    }

    private fun hasNetwork(wifiOnly: Boolean): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        if (wifiOnly) {
            return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        }
        return true
    }

    fun updateSettings(next: CoordinatorSettings) {
        settings = next
        rateLimiter.bytesPerSecond = next.globalSpeedLimitBps.coerceAtLeast(0L)
        torrentEngine.applySettings(
            dhtEnabled = next.dhtEnabled,
            maxDownloadBps = next.globalSpeedLimitBps.coerceAtLeast(0L),
            maxUploadBps = next.maxUploadBps.coerceAtLeast(0L),
            seedAfterComplete = next.seedAfterComplete,
        )
        scope.launch { dispatchQueue() }
    }

    suspend fun probeUrl(url: String, headersJson: String?): ProbeResult {
        val headers = HttpProbe.parseHeadersJson(headersJson)
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            HttpProbe.probe(okHttpClient, url, headers)
        }
    }

    suspend fun inspectTorrent(sourcePathOrMagnet: String): TorrentInspection {
        return torrentEngine.inspect(sourcePathOrMagnet)
    }

    suspend fun inspectYtDlp(url: String, headersJson: String?): YtDlpInspection {
        return ytDlpEngine.inspect(url, HttpProbe.parseHeadersJson(headersJson))
    }

    suspend fun updateYtDlp(channel: String): Pair<String, String?> = ytDlpEngine.update(channel)

    suspend fun getYtDlpVersion(): String? = ytDlpEngine.getVersion()

    suspend fun enqueue(
        url: String,
        kind: String,
        fileName: String,
        headersJson: String?,
        maxConnections: Int,
        destinationUri: String?,
        wifiOnly: Boolean,
        selectedFileIndices: List<Int>?,
        checksumExpected: String?,
        mimeType: String? = null,
        formatSelector: String? = null,
    ): String {
        val id = UUID.randomUUID().toString()
        val stagingRoot = appContext.getExternalFilesDir("staging") ?: File(appContext.filesDir, "staging")
        val stagingDir = File(stagingRoot, id).apply { mkdirs() }
        val safeName = OutputExporter.sanitizeFileName(fileName, "download")
        val indicesJson = selectedFileIndices?.takeIf { it.isNotEmpty() }?.let { JSONArray(it).toString() }

        val entity = DownloadEntity(
            id = id,
            url = url.trim(),
            kind = kind.uppercase(),
            status = DownloadStatus.QUEUED,
            fileName = safeName,
            mimeType = mimeType,
            headersJson = headersJson,
            maxConnections = maxConnections.coerceIn(1, 32),
            destinationUri = destinationUri,
            stagingDir = stagingDir.absolutePath,
            wifiOnly = wifiOnly,
            selectedIndicesJson = indicesJson,
            checksumExpected = checksumExpected?.trim()?.takeIf { it.isNotEmpty() },
            formatSelector = formatSelector?.trim()?.takeIf { it.isNotEmpty() },
        )
        dao.upsert(entity)
        emitSnapshot()
        dispatchQueue()
        return id
    }

    fun pause(id: String) {
        scope.launch {
            ytDlpEngine.destroy(id)
            activeJobs.remove(id)?.cancel()
            liveMetaMap.remove(id)
            dao.updateStatus(id, DownloadStatus.PAUSED)
            emitSnapshot()
            dispatchQueue()
        }
    }

    fun resume(id: String) {
        scope.launch {
            val entity = dao.getById(id) ?: return@launch
            if (entity.status == DownloadStatus.COMPLETED) return@launch
            dao.updateStatus(id, DownloadStatus.QUEUED, null)
            emitSnapshot()
            dispatchQueue()
        }
    }

    fun retry(id: String) = resume(id)

    fun updateSourceUrl(id: String, newUrl: String) {
        scope.launch {
            dao.updateSourceUrl(id, newUrl.trim(), DownloadStatus.PAUSED)
            emitSnapshot()
        }
    }

    fun cancel(id: String, deleteFile: Boolean) {
        scope.launch {
            ytDlpEngine.destroy(id)
            activeJobs.remove(id)?.cancel()
            liveMetaMap.remove(id)
            val entity = dao.getById(id)
            if (entity != null) {
                if (entity.kind == DownloadKind.TORRENT) {
                    torrentEngine.removeHandle(id, deleteFiles = true)
                }
                File(entity.stagingDir).deleteRecursively()
                if (deleteFile && !entity.outputUri.isNullOrBlank()) {
                    runCatching {
                        appContext.contentResolver.delete(Uri.parse(entity.outputUri), null, null)
                    }
                }
                dao.deleteById(id)
            }
            emitSnapshot()
            dispatchQueue()
        }
    }

    fun pauseAll() {
        scope.launch {
            val runningIds = activeJobs.keys.toList()
            for (id in runningIds) {
                ytDlpEngine.destroy(id)
                activeJobs.remove(id)?.cancel()
                liveMetaMap.remove(id)
                dao.updateStatus(id, DownloadStatus.PAUSED)
            }
            val queued = dao.getByStatuses(listOf(DownloadStatus.QUEUED, DownloadStatus.WAITING_NETWORK))
            for (entity in queued) {
                dao.updateStatus(entity.id, DownloadStatus.PAUSED)
            }
            emitSnapshot()
            notifyIfIdle()
        }
    }

    fun resumeAll() {
        scope.launch {
            val paused = dao.getByStatuses(listOf(DownloadStatus.PAUSED, DownloadStatus.WAITING_NETWORK))
            for (entity in paused) {
                dao.updateStatus(entity.id, DownloadStatus.QUEUED, null)
            }
            emitSnapshot()
            dispatchQueue()
        }
    }

    suspend fun verifyChecksum(id: String, algorithm: String): String {
        val entity = dao.getById(id) ?: throw IllegalStateException("Download not found")
        val uri = entity.outputUri ?: throw IllegalStateException("Download is not completed yet")
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            ChecksumUtil.digestUri(appContext, uri, algorithm)
        }
    }

    fun pauseAllForSystemStop() {
        torrentEngine.saveAllResumeData()
        val ids = activeJobs.keys.toList()
        ids.forEach { id ->
            ytDlpEngine.destroy(id)
            activeJobs.remove(id)?.cancel()
            liveMetaMap.remove(id)
        }
        scope.launch {
            ids.forEach { id ->
                dao.updateStatus(id, DownloadStatus.PAUSED, "Paused by system")
            }
            emitSnapshot()
        }
    }

    fun hasActiveWork(): Boolean = activeJobs.isNotEmpty()

    fun addOnIdleListener(cb: () -> Unit) {
        synchronized(idleCallbacks) { idleCallbacks.add(cb) }
    }

    private fun notifyIfIdle() {
        if (activeJobs.isNotEmpty()) return
        val callbacks = synchronized(idleCallbacks) {
            val copy = idleCallbacks.toList()
            idleCallbacks.clear()
            copy
        }
        callbacks.forEach { runCatching { it() } }
        TransferScheduler.stop(appContext)
    }

    private suspend fun tryResumeWaitingTasks() {
        val waiting = dao.getByStatuses(listOf(DownloadStatus.WAITING_NETWORK))
        var changed = false
        for (item in waiting) {
            if (hasNetwork(item.wifiOnly)) {
                dao.updateStatus(item.id, DownloadStatus.QUEUED, null)
                changed = true
            }
        }
        if (changed) {
            emitSnapshot()
            dispatchQueue()
        }
    }

    private fun dispatchQueue() {
        scope.launch {
            queueMutex.withLock {
                val maxConc = settings.maxConcurrent.coerceIn(1, 8)
                val slots = maxConc - activeJobs.size
                if (slots <= 0) {
                    if (activeJobs.isNotEmpty()) TransferScheduler.ensureRunning(appContext)
                    return@withLock
                }
                val queued = dao.getByStatuses(listOf(DownloadStatus.QUEUED))
                for (entity in queued) {
                    if (activeJobs.size >= maxConc) break
                    if (activeJobs.containsKey(entity.id)) continue
                    if (!hasNetwork(entity.wifiOnly)) {
                        dao.updateStatus(entity.id, DownloadStatus.WAITING_NETWORK, "Waiting for network")
                        continue
                    }
                    startTask(entity)
                }
                if (activeJobs.isNotEmpty()) {
                    TransferScheduler.ensureRunning(appContext)
                } else {
                    notifyIfIdle()
                }
                emitSnapshot()
            }
        }
    }

    private fun startTask(entity: DownloadEntity) {
        val meta = LiveMeta(
            downloadedBytes = entity.downloadedBytes,
            totalBytes = entity.totalBytes,
            lastBytesSample = entity.downloadedBytes,
            lastSampleTimeMs = System.currentTimeMillis(),
        )
        liveMetaMap[entity.id] = meta

        val job = scope.launch {
            try {
                dao.updateStatus(entity.id, DownloadStatus.RUNNING)
                emitSnapshot()

                when (entity.kind) {
                    DownloadKind.HTTP -> httpEngine.run(entity) { p ->
                        updateSpeed(meta, p.downloadedBytes)
                        meta.downloadedBytes = p.downloadedBytes
                        meta.totalBytes = p.totalBytes
                        meta.connectionsActive = p.activeConnections
                        meta.segments = p.segments
                    }
                    DownloadKind.HLS -> hlsEngine.run(entity) { p ->
                        updateSpeed(meta, p.downloadedBytes)
                        meta.downloadedBytes = p.downloadedBytes
                        meta.totalBytes = p.totalBytes
                        meta.connectionsActive = p.activeConnections
                        meta.segments = p.segments
                    }
                    DownloadKind.TORRENT -> torrentEngine.run(entity) { p ->
                        meta.downloadedBytes = p.downloadedBytes
                        meta.totalBytes = p.totalBytes
                        meta.speedBps = p.speedBps
                        meta.uploadSpeedBps = p.uploadSpeedBps
                        meta.peers = p.peers
                        meta.seeds = p.seeds
                        meta.connectionsActive = p.peers
                    }
                    DownloadKind.YTDLP -> ytDlpEngine.run(entity, settings.globalSpeedLimitBps) { p ->
                        meta.downloadedBytes = if (p.totalBytes > 0L) p.downloadedBytes else (p.percent * 100f).toLong()
                        meta.totalBytes = if (p.totalBytes > 0L) p.totalBytes else 10_000L
                        meta.speedBps = p.speedBps
                        meta.etaOverrideSeconds = p.etaSeconds
                        meta.connectionsActive = 1
                    }
                    else -> throw IllegalArgumentException("Unknown download kind: ${entity.kind}")
                }

                NotificationHelper.postCompleted(appContext, entity.fileName, entity.id)
            } catch (_: CancellationException) {
                // Status already updated by pause/cancel/system-stop.
            } catch (e: Exception) {
                Log.e("FetchDeck", "Download ${entity.id} failed", e)
                val status = if (!hasNetwork(entity.wifiOnly)) {
                    DownloadStatus.WAITING_NETWORK
                } else {
                    DownloadStatus.FAILED
                }
                dao.updateStatus(entity.id, status, e.message ?: "Download failed")
                if (status == DownloadStatus.FAILED) {
                    NotificationHelper.postFailed(appContext, entity.fileName, e.message ?: "Failed", entity.id)
                }
            } finally {
                activeJobs.remove(entity.id)
                liveMetaMap.remove(entity.id)
                emitSnapshot()
                if (activeJobs.isEmpty()) {
                    notifyIfIdle()
                } else {
                    dispatchQueue()
                }
            }
        }
        activeJobs[entity.id] = job
    }

    private fun updateSpeed(meta: LiveMeta, newDownloaded: Long) {
        val now = System.currentTimeMillis()
        val dtMs = now - meta.lastSampleTimeMs
        if (dtMs >= 400L) {
            val delta = (newDownloaded - meta.lastBytesSample).coerceAtLeast(0L)
            val instant = (delta * 1000L) / dtMs
            meta.speedBps = if (meta.speedBps == 0L) instant else ((meta.speedBps * 6 + instant * 4) / 10)
            meta.lastBytesSample = newDownloaded
            meta.lastSampleTimeMs = now
        }
    }

    suspend fun getAllAsMaps(): List<Map<String, Any?>> {
        val rows = dao.getAll()
        return rows.map { entity ->
            val live = liveMetaMap[entity.id]
            val segs = live?.segments ?: dao.getSegments(entity.id)
            val downloaded = live?.downloadedBytes ?: entity.downloadedBytes
            val total = live?.totalBytes ?: entity.totalBytes
            val speed = live?.speedBps ?: 0L
            val eta = if (live != null && live.etaOverrideSeconds >= 0L) {
                live.etaOverrideSeconds
            } else if (speed > 0L && total > downloaded) {
                (total - downloaded) / speed
            } else {
                -1L
            }
            mapOf(
                "id" to entity.id,
                "url" to entity.url,
                "finalUrl" to entity.finalUrl,
                "kind" to entity.kind,
                "status" to entity.status,
                "fileName" to entity.fileName,
                "mimeType" to entity.mimeType,
                "totalBytes" to total,
                "downloadedBytes" to downloaded,
                "speedBps" to speed,
                "uploadSpeedBps" to (live?.uploadSpeedBps ?: 0L),
                "etaSeconds" to eta,
                "connectionsActive" to (live?.connectionsActive ?: 0),
                "maxConnections" to entity.maxConnections,
                "acceptRanges" to entity.acceptRanges,
                "wifiOnly" to entity.wifiOnly,
                "destinationUri" to entity.destinationUri,
                "outputUri" to entity.outputUri,
                "infoHash" to entity.infoHash,
                "peers" to live?.peers,
                "seeds" to live?.seeds,
                "errorMessage" to entity.errorMessage,
                "checksumExpected" to entity.checksumExpected,
                "createdAt" to entity.createdAt,
                "updatedAt" to entity.updatedAt,
                "segments" to segs.take(64).map { s ->
                    mapOf(
                        "index" to s.index,
                        "start" to s.startByte,
                        "end" to s.endByte,
                        "current" to s.currentByte,
                        "state" to s.state,
                    )
                },
            )
        }
    }

    suspend fun emitSnapshot() {
        val items = getAllAsMaps()
        val aggregateSpeed = liveMetaMap.values.sumOf { it.speedBps }
        _snapshots.value = mapOf(
            "type" to "snapshot",
            "aggregateSpeedBps" to aggregateSpeed,
            "activeCount" to activeJobs.size,
            "items" to items,
        )
    }

    fun buildCurrentNotificationSummary(): Pair<String, Int> {
        val activeCount = activeJobs.size
        val speed = liveMetaMap.values.sumOf { it.speedBps }
        val total = liveMetaMap.values.filter { it.totalBytes > 0L }.sumOf { it.totalBytes }
        val done = liveMetaMap.values.filter { it.totalBytes > 0L }.sumOf { it.downloadedBytes }
        val percent = if (total > 0L) ((done * 100L) / total).toInt().coerceIn(0, 100) else -1
        val title = if (activeCount <= 1) {
            "Downloading (${formatSpeed(speed)})"
        } else {
            "$activeCount active · ${formatSpeed(speed)}"
        }
        return title to percent
    }

    private fun updateNotification() {
        val (title, progress) = buildCurrentNotificationSummary()
        NotificationHelper.updateActive(appContext, title, progress)
    }

    private fun formatSpeed(bps: Long): String {
        return when {
            bps >= 1024L * 1024L -> String.format("%.1f MB/s", bps / (1024.0 * 1024.0))
            bps >= 1024L -> String.format("%.0f KB/s", bps / 1024.0)
            else -> "$bps B/s"
        }
    }

    companion object {
        @Volatile
        private var instance: DownloadCoordinator? = null

        fun get(context: Context): DownloadCoordinator {
            return instance ?: synchronized(this) {
                instance ?: DownloadCoordinator(context).also { instance = it }
            }
        }
    }
}
