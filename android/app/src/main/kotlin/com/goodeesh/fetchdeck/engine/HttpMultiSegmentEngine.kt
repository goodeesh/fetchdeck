package com.goodeesh.fetchdeck.engine

import android.content.Context
import android.os.StatFs
import com.goodeesh.fetchdeck.data.DownloadDao
import com.goodeesh.fetchdeck.data.DownloadEntity
import com.goodeesh.fetchdeck.data.DownloadStatus
import com.goodeesh.fetchdeck.data.SegmentEntity
import com.goodeesh.fetchdeck.data.SegmentState
import com.goodeesh.fetchdeck.storage.OutputExporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.ceil
import kotlin.math.min

/**
 * Multi-segment HTTP/HTTPS downloader:
 * - Positional FileChannel writes (thread-safe, no shared seek pointer)
 * - Dynamic work-stealing split when a segment finishes early (>= 1 MiB gap)
 * - ETag / Last-Modified resume validation
 * - Throttled 1s Room persistence flush
 */
class HttpMultiSegmentEngine(
    private val context: Context,
    private val client: OkHttpClient,
    private val dao: DownloadDao,
    private val rateLimiter: RateLimiter,
) {
    companion object {
        private const val MIN_SPLIT_SIZE = 1024L * 1024L // 1 MiB
        private const val MIN_CHUNK_SIZE = 512L * 1024L  // 512 KiB
        private const val SPACE_HEADROOM = 50L * 1024L * 1024L // 50 MiB
        private const val BUFFER_SIZE = 64 * 1024
        private val RETRY_DELAYS_MS = longArrayOf(3_000L, 6_000L, 12_000L, 24_000L, 48_000L)
    }

    data class LiveProgress(
        val downloadedBytes: Long,
        val totalBytes: Long,
        val activeConnections: Int,
        val segments: List<SegmentEntity>,
    )

    suspend fun run(
        initialEntity: DownloadEntity,
        onProgress: (LiveProgress) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val headers = HttpProbe.parseHeadersJson(initialEntity.headersJson)
        val probe = HttpProbe.probe(client, initialEntity.finalUrl ?: initialEntity.url, headers)

        val stagingDir = File(initialEntity.stagingDir).apply { mkdirs() }
        val partFile = File(stagingDir, "data.part")

        var existingSegments = dao.getSegments(initialEntity.id)
        val validatorChanged = existingSegments.isNotEmpty() && (
            (!initialEntity.etag.isNullOrEmpty() && !probe.etag.isNullOrEmpty() && initialEntity.etag != probe.etag) ||
                (!initialEntity.lastModified.isNullOrEmpty() && !probe.lastModified.isNullOrEmpty() && initialEntity.lastModified != probe.lastModified)
            )

        if (validatorChanged) {
            dao.deleteSegments(initialEntity.id)
            if (partFile.exists()) partFile.delete()
            existingSegments = emptyList()
        }

        val totalBytes = probe.totalBytes
        if (totalBytes > 0L && existingSegments.isEmpty()) {
            ensureDiskSpace(stagingDir, totalBytes)
        }

        val updatedEntity = initialEntity.copy(
            finalUrl = probe.finalUrl,
            mimeType = probe.mimeType ?: initialEntity.mimeType,
            totalBytes = totalBytes,
            acceptRanges = probe.acceptRanges,
            etag = probe.etag,
            lastModified = probe.lastModified,
            status = DownloadStatus.RUNNING,
            errorMessage = null,
            updatedAt = System.currentTimeMillis(),
        )
        dao.upsert(updatedEntity)

        if (!probe.acceptRanges || totalBytes < MIN_SPLIT_SIZE || updatedEntity.maxConnections <= 1) {
            downloadSingleStream(updatedEntity, partFile, headers, onProgress)
        } else {
            downloadSegmented(updatedEntity, partFile, existingSegments, headers, onProgress)
        }

        dao.updateStatus(updatedEntity.id, DownloadStatus.MERGING)
        val outputUri = OutputExporter.exportFile(
            context = context,
            source = partFile,
            desiredName = updatedEntity.fileName,
            mimeType = updatedEntity.mimeType,
            destinationTreeUri = updatedEntity.destinationUri,
        )

        val finalSize = partFile.length()
        dao.markCompleted(
            id = updatedEntity.id,
            outputUri = outputUri,
            downloadedBytes = finalSize,
            totalBytes = if (totalBytes > 0L) totalBytes else finalSize,
        )
        stagingDir.deleteRecursively()
        outputUri
    }

    private fun ensureDiskSpace(dir: File, requiredBytes: Long) {
        val stats = StatFs(dir.absolutePath)
        val available = stats.availableBytes
        if (available < requiredBytes + SPACE_HEADROOM) {
            throw IOException("ERROR_NO_SPACE: Not enough storage space on device")
        }
    }

    private suspend fun downloadSingleStream(
        entity: DownloadEntity,
        partFile: File,
        headers: Map<String, String>,
        onProgress: (LiveProgress) -> Unit,
    ) {
        val existingBytes = if (entity.acceptRanges && partFile.exists()) partFile.length() else 0L
        var attempt = 0
        while (true) {
            try {
                val downloaded = AtomicLong(existingBytes)
                val reqBuilder = Request.Builder().url(entity.finalUrl ?: entity.url).get()
                headers.forEach { (k, v) -> reqBuilder.header(k, v) }
                if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                    reqBuilder.header("User-Agent", "FetchDeck/0.1.0 (Android)")
                }
                if (existingBytes > 0L && entity.acceptRanges) {
                    reqBuilder.header("Range", "bytes=$existingBytes-")
                }

                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.code == 416) {
                        partFile.delete()
                        throw IOException("Range mismatch — restarting download")
                    }
                    if (!resp.isSuccessful && resp.code != 206) {
                        throw HttpStatusException(resp.code, "HTTP ${resp.code}")
                    }

                    val append = resp.code == 206 && existingBytes > 0L
                    if (!append) downloaded.set(0L)
                    val total = if (entity.totalBytes > 0L) entity.totalBytes else {
                        val contentLen = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                        if (contentLen > 0L) contentLen + downloaded.get() else -1L
                    }

                    val stream = resp.body?.byteStream() ?: throw IOException("Empty response body")
                    var lastFlush = System.currentTimeMillis()
                    java.io.FileOutputStream(partFile, append).use { out ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = stream.read(buffer)
                            if (read <= 0) break
                            rateLimiter.acquire(read)
                            out.write(buffer, 0, read)
                            val cur = downloaded.addAndGet(read.toLong())
                            val now = System.currentTimeMillis()
                            if (now - lastFlush >= 250L) {
                                lastFlush = now
                                val seg = SegmentEntity(
                                    downloadId = entity.id,
                                    index = 0,
                                    startByte = 0L,
                                    endByte = (total - 1L).coerceAtLeast(cur),
                                    currentByte = cur,
                                    state = SegmentState.RUNNING,
                                )
                                onProgress(LiveProgress(cur, total, 1, listOf(seg)))
                                dao.updateProgress(entity.id, cur, total, now)
                            }
                        }
                    }
                    val finalBytes = downloaded.get()
                    dao.updateProgress(entity.id, finalBytes, if (total > 0L) total else finalBytes)
                    onProgress(
                        LiveProgress(
                            finalBytes,
                            if (total > 0L) total else finalBytes,
                            0,
                            listOf(
                                SegmentEntity(
                                    downloadId = entity.id,
                                    index = 0,
                                    startByte = 0L,
                                    endByte = (finalBytes - 1L).coerceAtLeast(0L),
                                    currentByte = finalBytes,
                                    state = SegmentState.DONE,
                                )
                            ),
                        )
                    )
                    return
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpStatusException) {
                if (e.code in setOf(401, 403, 404, 410)) throw e
                if (attempt >= RETRY_DELAYS_MS.size) throw e
                delay(RETRY_DELAYS_MS[attempt++])
            } catch (e: Exception) {
                if (attempt >= RETRY_DELAYS_MS.size) throw e
                delay(RETRY_DELAYS_MS[attempt++])
            }
        }
    }

    private suspend fun downloadSegmented(
        entity: DownloadEntity,
        partFile: File,
        existingSegments: List<SegmentEntity>,
        headers: Map<String, String>,
        onProgress: (LiveProgress) -> Unit,
    ) = coroutineScope {
        val totalBytes = entity.totalBytes
        if (!partFile.exists() || partFile.length() != totalBytes) {
            RandomAccessFile(partFile, "rw").use { it.setLength(totalBytes) }
        }

        val initial = if (existingSegments.isNotEmpty()) {
            existingSegments
        } else {
            val maxBySize = ceil(totalBytes.toDouble() / MIN_CHUNK_SIZE).toInt().coerceAtLeast(1)
            val count = min(entity.maxConnections.coerceIn(1, 32), maxBySize)
            val chunk = totalBytes / count
            (0 until count).map { i ->
                val start = i * chunk
                val end = if (i == count - 1) totalBytes - 1 else (start + chunk - 1)
                SegmentEntity(
                    downloadId = entity.id,
                    index = i,
                    startByte = start,
                    endByte = end,
                    currentByte = start,
                    state = SegmentState.PENDING,
                )
            }.also { dao.upsertSegments(it) }
        }

        val segmentsMap = ConcurrentHashMap<Int, SegmentEntity>()
        initial.forEach { segmentsMap[it.index] = it }
        val nextIndex = AtomicInteger((initial.maxOfOrNull { it.index } ?: -1) + 1)
        val mutex = Mutex()
        val activeJobs = ConcurrentHashMap<Int, Job>()

        // Open one RandomAccessFile and write via FileChannel.write(buffer, position) which is thread-safe.
        val raf = RandomAccessFile(partFile, "rw")
        val channel = raf.channel

        fun snapshot(): LiveProgress {
            val list = segmentsMap.values.sortedBy { it.index }
            val downloaded = list.sumOf { (it.currentByte - it.startByte).coerceAtLeast(0L) }
            val running = list.count { it.state == SegmentState.RUNNING }
            return LiveProgress(downloaded, totalBytes, running, list)
        }

        // Background flusher persists segment offsets to Room every 1s.
        val flusher = launch {
            while (isActive) {
                delay(1_000L)
                val snap = snapshot()
                onProgress(snap)
                dao.upsertSegments(snap.segments)
                dao.updateProgress(entity.id, snap.downloadedBytes, totalBytes)
            }
        }

        var fatalError: Throwable? = null
        val url = entity.finalUrl ?: entity.url

        suspend fun tryStealWork(): SegmentEntity? = mutex.withLock {
            val candidate = segmentsMap.values
                .filter { it.state == SegmentState.RUNNING || it.state == SegmentState.PENDING }
                .maxByOrNull { it.endByte - it.currentByte }
                ?: return null
            val remaining = candidate.endByte - candidate.currentByte
            if (remaining < MIN_SPLIT_SIZE) return null

            val midpoint = candidate.currentByte + (remaining / 2L)
            val newEnd = candidate.endByte
            val updatedCandidate = candidate.copy(endByte = midpoint)
            segmentsMap[candidate.index] = updatedCandidate

            val stolen = SegmentEntity(
                downloadId = entity.id,
                index = nextIndex.getAndIncrement(),
                startByte = midpoint + 1L,
                endByte = newEnd,
                currentByte = midpoint + 1L,
                state = SegmentState.PENDING,
            )
            segmentsMap[stolen.index] = stolen
            dao.upsertSegment(updatedCandidate)
            dao.upsertSegment(stolen)
            stolen
        }

        fun launchWorker(seg: SegmentEntity) {
            val job = launch {
                var currentSeg = seg
                var attempt = 0
                while (isActive) {
                    val startPos = currentSeg.currentByte
                    val targetEnd = segmentsMap[currentSeg.index]?.endByte ?: currentSeg.endByte
                    if (startPos > targetEnd) {
                        segmentsMap[currentSeg.index] = currentSeg.copy(
                            endByte = targetEnd,
                            currentByte = targetEnd + 1L,
                            state = SegmentState.DONE,
                        )
                        break
                    }

                    segmentsMap[currentSeg.index] = currentSeg.copy(state = SegmentState.RUNNING)
                    try {
                        val reqBuilder = Request.Builder()
                            .url(url)
                            .get()
                            .header("Range", "bytes=$startPos-$targetEnd")
                        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
                        if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                            reqBuilder.header("User-Agent", "FetchDeck/0.1.0 (Android)")
                        }

                        client.newCall(reqBuilder.build()).execute().use { resp ->
                            if (resp.code == 416) {
                                // Already satisfied or server range mismatch.
                                val live = segmentsMap[currentSeg.index]
                                if (live != null && live.currentByte > live.endByte) {
                                    segmentsMap[currentSeg.index] = live.copy(state = SegmentState.DONE)
                                    return@use
                                }
                                throw HttpStatusException(416, "Range not satisfiable")
                            }
                            if (resp.code != 206 && resp.code != 200) {
                                throw HttpStatusException(resp.code, "HTTP ${resp.code}")
                            }

                            val input = resp.body?.byteStream() ?: throw IOException("Empty body")
                            val buffer = ByteArray(BUFFER_SIZE)
                            var pos = startPos
                            var lastUiEmit = 0L

                            while (isActive) {
                                val latestEnd = segmentsMap[currentSeg.index]?.endByte ?: targetEnd
                                val remaining = (latestEnd - pos + 1L)
                                if (remaining <= 0L) break
                                val toRead = min(buffer.size.toLong(), remaining).toInt()
                                val read = input.read(buffer, 0, toRead)
                                if (read <= 0) break

                                rateLimiter.acquire(read)
                                val buf = ByteBuffer.wrap(buffer, 0, read)
                                var writePos = pos
                                while (buf.hasRemaining()) {
                                    writePos += channel.write(buf, writePos)
                                }
                                pos = writePos

                                val cur = segmentsMap[currentSeg.index]
                                if (cur != null) {
                                    segmentsMap[currentSeg.index] = cur.copy(
                                        currentByte = pos,
                                        state = SegmentState.RUNNING,
                                    )
                                }
                                val now = System.currentTimeMillis()
                                if (now - lastUiEmit >= 250L) {
                                    lastUiEmit = now
                                    onProgress(snapshot())
                                }
                            }

                            val finalEnd = segmentsMap[currentSeg.index]?.endByte ?: targetEnd
                            if (pos > finalEnd) {
                                segmentsMap[currentSeg.index] = (segmentsMap[currentSeg.index] ?: currentSeg).copy(
                                    currentByte = finalEnd + 1L,
                                    state = SegmentState.DONE,
                                )
                                break
                            }
                            currentSeg = (segmentsMap[currentSeg.index] ?: currentSeg).copy(currentByte = pos)
                        }
                        if ((segmentsMap[currentSeg.index]?.state) == SegmentState.DONE) break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: HttpStatusException) {
                        if (e.code in setOf(401, 403, 404, 410)) {
                            segmentsMap[currentSeg.index] = (segmentsMap[currentSeg.index] ?: currentSeg).copy(state = SegmentState.FAILED)
                            fatalError = e
                            break
                        }
                        if (attempt >= RETRY_DELAYS_MS.size) {
                            segmentsMap[currentSeg.index] = (segmentsMap[currentSeg.index] ?: currentSeg).copy(state = SegmentState.FAILED)
                            fatalError = e
                            break
                        }
                        delay(RETRY_DELAYS_MS[attempt++])
                    } catch (e: Exception) {
                        if (attempt >= RETRY_DELAYS_MS.size) {
                            segmentsMap[currentSeg.index] = (segmentsMap[currentSeg.index] ?: currentSeg).copy(state = SegmentState.FAILED)
                            fatalError = e
                            break
                        }
                        delay(RETRY_DELAYS_MS[attempt++])
                    }
                }

                // Dynamic work-stealing if this worker succeeded and others still have large gaps.
                if (fatalError == null && isActive && segmentsMap[currentSeg.index]?.state == SegmentState.DONE) {
                    val stolen = tryStealWork()
                    if (stolen != null) {
                        launchWorker(stolen)
                    }
                }
                activeJobs.remove(currentSeg.index)
            }
            activeJobs[seg.index] = job
        }

        try {
            initial.filter { it.state != SegmentState.DONE }.forEach { seg ->
                launchWorker(seg)
            }

            while (activeJobs.isNotEmpty()) {
                val jobs = activeJobs.values.toList()
                jobs.forEach { it.join() }
            }

            val finalSnap = snapshot()
            dao.upsertSegments(finalSnap.segments)
            dao.updateProgress(entity.id, finalSnap.downloadedBytes, totalBytes)
            onProgress(finalSnap)

            fatalError?.let { throw it }

            val allDone = finalSnap.segments.all { it.state == SegmentState.DONE }
            if (!allDone) {
                throw IOException("One or more segments failed to complete")
            }
        } finally {
            flusher.cancel()
            val snap = snapshot()
            dao.upsertSegments(snap.segments)
            dao.updateProgress(entity.id, snap.downloadedBytes, totalBytes)
            runCatching { channel.force(false) }
            runCatching { channel.close() }
            runCatching { raf.close() }
        }
    }
}

class HttpStatusException(val code: Int, message: String) : IOException(message)
