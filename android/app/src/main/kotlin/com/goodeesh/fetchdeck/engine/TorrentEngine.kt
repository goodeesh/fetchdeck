package com.goodeesh.fetchdeck.engine

import android.content.Context
import com.goodeesh.fetchdeck.data.DownloadDao
import com.goodeesh.fetchdeck.data.DownloadEntity
import com.goodeesh.fetchdeck.data.DownloadStatus
import com.goodeesh.fetchdeck.storage.OutputExporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.libtorrent4j.AlertListener
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.alerts.Alert
import org.libtorrent4j.alerts.AlertType
import org.libtorrent4j.alerts.SaveResumeDataAlert
import org.libtorrent4j.swig.settings_pack
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

data class TorrentFileEntry(
    val index: Int,
    val path: String,
    val sizeBytes: Long,
)

data class TorrentInspection(
    val name: String,
    val infoHash: String,
    val totalBytes: Long,
    val files: List<TorrentFileEntry>,
)

/**
 * Lazy BitTorrent / Magnet engine backed by libtorrent4j.
 * The SessionManager starts only when a torrent is inspected or downloaded,
 * keeping cold start and RAM minimal for HTTP/HLS-only users.
 */
class TorrentEngine(
    private val context: Context,
    private val dao: DownloadDao,
) {
    data class TorrentLiveProgress(
        val downloadedBytes: Long,
        val totalBytes: Long,
        val speedBps: Long,
        val uploadSpeedBps: Long,
        val peers: Int,
        val seeds: Int,
        val infoHash: String?,
        val fileName: String?,
    )

    private val sessionLock = Any()
    @Volatile
    private var session: SessionManager? = null
    private val activeHandles = ConcurrentHashMap<String, TorrentHandle>()

    @Volatile
    var dhtEnabled: Boolean = true
    @Volatile
    var maxDownloadBps: Long = 0L
    @Volatile
    var maxUploadBps: Long = 0L
    @Volatile
    var seedAfterComplete: Boolean = false

    private val resumeDir: File
        get() = File(context.filesDir, "torrents").apply { mkdirs() }

    private fun ensureSession(): SessionManager {
        session?.let { return it }
        synchronized(sessionLock) {
            session?.let { return it }
            val pack = SettingsPack()
                .downloadRateLimit(maxDownloadBps.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                .uploadRateLimit(maxUploadBps.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            pack.setEnableDht(dhtEnabled)
            pack.setInteger(settings_pack.int_types.connections_limit.swigValue(), 120)
            val sm = SessionManager()
            sm.addListener(object : AlertListener {
                override fun types(): IntArray = intArrayOf(AlertType.SAVE_RESUME_DATA.swig())
                override fun alert(alert: Alert<*>) {
                    if (alert is SaveResumeDataAlert) {
                        val ih = alert.handle().infoHash()?.toHex() ?: return
                        runCatching {
                            val data = org.libtorrent4j.AddTorrentParams.writeResumeDataBuf(alert.params())
                            if (data != null && data.isNotEmpty()) {
                                File(resumeDir, "$ih.resume").writeBytes(data)
                            }
                        }
                    }
                }
            })
            sm.start(SessionParams(pack))
            session = sm
            return sm
        }
    }

    fun applySettings(
        dhtEnabled: Boolean,
        maxDownloadBps: Long,
        maxUploadBps: Long,
        seedAfterComplete: Boolean,
    ) {
        this.dhtEnabled = dhtEnabled
        this.maxDownloadBps = maxDownloadBps
        this.maxUploadBps = maxUploadBps
        this.seedAfterComplete = seedAfterComplete
        session?.let { sm ->
            runCatching {
                val pack = SettingsPack()
                    .downloadRateLimit(maxDownloadBps.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                    .uploadRateLimit(maxUploadBps.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                pack.setEnableDht(dhtEnabled)
                sm.applySettings(pack)
            }
        }
    }

    suspend fun inspect(sourcePathOrMagnet: String): TorrentInspection = withContext(Dispatchers.IO) {
        val sm = ensureSession()
        val info = if (sourcePathOrMagnet.startsWith("magnet:", ignoreCase = true)) {
            val bytes = sm.fetchMagnet(sourcePathOrMagnet, 30, resumeDir)
                ?: throw IOException("Timed out fetching torrent metadata from magnet link.")
            TorrentInfo.bdecode(bytes)
        } else {
            val file = File(sourcePathOrMagnet)
            if (!file.exists()) throw IOException("Torrent file not found: $sourcePathOrMagnet")
            TorrentInfo(file)
        }
        val storage = info.files()
        val files = (0 until storage.numFiles()).map { idx ->
            TorrentFileEntry(
                index = idx,
                path = storage.filePath(idx),
                sizeBytes = storage.fileSize(idx),
            )
        }
        TorrentInspection(
            name = info.name(),
            infoHash = info.infoHash().toHex(),
            totalBytes = info.totalSize(),
            files = files,
        )
    }

    suspend fun run(
        initialEntity: DownloadEntity,
        onProgress: (TorrentLiveProgress) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val sm = ensureSession()
        val saveDir = File(initialEntity.stagingDir).apply { mkdirs() }
        val selectedIndices = parseSelectedIndices(initialEntity.selectedIndicesJson)
        val priorResume = initialEntity.infoHash?.let { File(resumeDir, "$it.resume") }
            ?.takeIf { it.exists() }

        val ti: TorrentInfo = if (initialEntity.url.startsWith("magnet:", ignoreCase = true)) {
            dao.updateStatus(initialEntity.id, DownloadStatus.PROBING)
            val cachedTorrent = File(saveDir, "meta.torrent")
            if (cachedTorrent.exists() && cachedTorrent.length() > 0L) {
                TorrentInfo(cachedTorrent)
            } else {
                val bytes = sm.fetchMagnet(initialEntity.url, 60, resumeDir)
                    ?: throw IOException("Could not resolve magnet metadata (no peers responded).")
                cachedTorrent.writeBytes(bytes)
                TorrentInfo.bdecode(bytes)
            }
        } else {
            val f = File(initialEntity.url)
            if (!f.exists()) throw IOException("Torrent file missing: ${initialEntity.url}")
            TorrentInfo(f)
        }

        val infoHash = ti.infoHash().toHex()
        val fileName = OutputExporter.sanitizeFileName(ti.name().ifBlank { initialEntity.fileName })
        val resumeFile = priorResume ?: File(resumeDir, "$infoHash.resume")

        val totalFiles = ti.files().numFiles()
        val priorities = Array(totalFiles) { idx ->
            if (selectedIndices == null || idx in selectedIndices) Priority.DEFAULT else Priority.IGNORE
        }

        val selectedTotal = (0 until totalFiles)
            .filter { priorities[it] != Priority.IGNORE }
            .sumOf { ti.files().fileSize(it) }

        val updated = initialEntity.copy(
            fileName = fileName,
            infoHash = infoHash,
            totalBytes = selectedTotal,
            resumeDataPath = resumeFile.absolutePath,
            status = DownloadStatus.RUNNING,
            errorMessage = null,
            updatedAt = System.currentTimeMillis(),
        )
        dao.upsert(updated)

        val existingHandle = sm.find(ti.infoHash())
        if (existingHandle != null && existingHandle.isValid) {
            existingHandle.resume()
        } else {
            sm.download(
                ti,
                saveDir,
                if (resumeFile.exists()) resumeFile else null,
                priorities,
                null,
                TorrentFlags.AUTO_MANAGED,
            )
        }

        // Wait for handle to register.
        var handle: TorrentHandle? = null
        repeat(20) {
            handle = sm.find(ti.infoHash())
            if (handle != null && handle!!.isValid) return@repeat
            delay(150L)
        }
        val torrent = handle ?: throw IOException("Failed to initialize torrent handle.")
        activeHandles[updated.id] = torrent
        torrent.prioritizeFiles(priorities)
        torrent.resume()

        var lastSaveResume = System.currentTimeMillis()
        var lastDbFlush = System.currentTimeMillis()
        try {
            while (isActive) {
                val st = torrent.status()
                val done = st.totalWantedDone()
                val wanted = st.totalWanted().coerceAtLeast(selectedTotal)
                val speed = st.downloadPayloadRate().toLong()
                val upSpeed = st.uploadPayloadRate().toLong()
                val peers = st.numPeers()
                val seeds = st.numSeeds()

                onProgress(
                    TorrentLiveProgress(
                        downloadedBytes = done,
                        totalBytes = wanted,
                        speedBps = speed,
                        uploadSpeedBps = upSpeed,
                        peers = peers,
                        seeds = seeds,
                        infoHash = infoHash,
                        fileName = fileName,
                    )
                )

                val now = System.currentTimeMillis()
                if (now - lastDbFlush >= 1_500L) {
                    lastDbFlush = now
                    dao.updateProgress(updated.id, done, wanted, now)
                }
                if (now - lastSaveResume >= 60_000L) {
                    lastSaveResume = now
                    runCatching { torrent.saveResumeData() }
                }

                if (st.isFinished || (wanted > 0L && done >= wanted)) {
                    runCatching { torrent.saveResumeData() }
                    if (!seedAfterComplete) {
                        torrent.pause()
                    }
                    break
                }
                delay(500L)
            }

            if (!isActive) {
                runCatching {
                    torrent.saveResumeData()
                    torrent.pause()
                }
                throw CancellationException()
            }

            dao.updateStatus(updated.id, DownloadStatus.MERGING)
            val onlyPaths = if (selectedIndices != null) {
                selectedIndices.mapNotNull { idx ->
                    if (idx in 0 until totalFiles) ti.files().filePath(idx).replace('\\', '/') else null
                }.toSet()
            } else null

            val outputUri = if (totalFiles == 1) {
                val singleFile = File(saveDir, ti.files().filePath(0))
                OutputExporter.exportFile(
                    context = context,
                    source = singleFile,
                    desiredName = singleFile.name,
                    mimeType = null,
                    destinationTreeUri = updated.destinationUri,
                )
            } else {
                OutputExporter.exportDirectory(
                    context = context,
                    rootDir = saveDir,
                    folderName = fileName,
                    destinationTreeUri = updated.destinationUri,
                    onlyRelativePaths = onlyPaths,
                )
            }

            dao.markCompleted(updated.id, outputUri, selectedTotal, selectedTotal)
            if (!seedAfterComplete) {
                runCatching { sm.remove(torrent) }
                activeHandles.remove(updated.id)
                saveDir.deleteRecursively()
            }
            outputUri
        } catch (e: CancellationException) {
            runCatching {
                torrent.saveResumeData()
                torrent.pause()
            }
            activeHandles.remove(updated.id)
            throw e
        }
    }

    fun saveAllResumeData() {
        activeHandles.values.forEach { h ->
            runCatching {
                if (h.isValid) h.saveResumeData()
            }
        }
    }

    fun removeHandle(downloadId: String, deleteFiles: Boolean) {
        val handle = activeHandles.remove(downloadId) ?: return
        session?.let { sm ->
            runCatching {
                if (handle.isValid) {
                    if (deleteFiles) {
                        sm.remove(handle, org.libtorrent4j.SessionHandle.DELETE_FILES)
                    } else {
                        sm.remove(handle)
                    }
                }
            }
        }
    }

    fun shutdown() {
        saveAllResumeData()
        session?.let { sm ->
            runCatching { sm.stop() }
        }
        session = null
    }

    private fun parseSelectedIndices(json: String?): Set<Int>? {
        if (json.isNullOrBlank()) return null
        return runCatching {
            val arr = JSONArray(json)
            if (arr.length() == 0) return null
            (0 until arr.length()).map { arr.getInt(it) }.toSet()
        }.getOrNull()
    }
}
