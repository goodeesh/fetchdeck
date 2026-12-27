package com.goodeesh.fetchdeck.engine

import android.content.Context
import com.goodeesh.fetchdeck.data.DownloadDao
import com.goodeesh.fetchdeck.data.DownloadEntity
import com.goodeesh.fetchdeck.data.DownloadStatus
import com.goodeesh.fetchdeck.data.SegmentEntity
import com.goodeesh.fetchdeck.data.SegmentState
import com.goodeesh.fetchdeck.storage.OutputExporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-Kotlin HLS (.m3u8) downloader:
 * - Concurrent segment fetching bounded by maxConnections
 * - Clear AES-128 segment decryption
 * - Resumable via Room SegmentEntity rows (done segments skipped on restart)
 * - MPEG-TS concatenation (.ts) or fMP4 init+fragments stitch (.mp4) — zero FFmpeg bloat
 */
class HlsEngine(
    private val context: Context,
    private val client: OkHttpClient,
    private val dao: DownloadDao,
    private val rateLimiter: RateLimiter,
) {
    companion object {
        private val RETRY_DELAYS_MS = longArrayOf(2_000L, 5_000L, 10_000L)
    }

    suspend fun run(
        initialEntity: DownloadEntity,
        onProgress: (HttpMultiSegmentEngine.LiveProgress) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val headers = HttpProbe.parseHeadersJson(initialEntity.headersJson)
        val targetUrl = initialEntity.finalUrl ?: initialEntity.url
        var playlist = HlsPlaylistParser.parse(targetUrl, fetchText(targetUrl, headers))

        if (playlist.isMaster) {
            val best = playlist.variants.firstOrNull()
                ?: throw IllegalStateException("HLS master playlist has no variants.")
            playlist = HlsPlaylistParser.parse(best.url, fetchText(best.url, headers))
        }

        val stagingDir = File(initialEntity.stagingDir).apply { mkdirs() }
        val ext = if (playlist.isFmp4) ".mp4" else ".ts"
        val resolvedName = if (initialEntity.fileName.endsWith(ext, ignoreCase = true)) {
            initialEntity.fileName
        } else {
            OutputExporter.sanitizeFileName(
                initialEntity.fileName.substringBeforeLast('.') + ext,
                "stream$ext",
            )
        }

        val updated = initialEntity.copy(
            fileName = resolvedName,
            mimeType = if (playlist.isFmp4) "video/mp4" else "video/mp2t",
            status = DownloadStatus.RUNNING,
            errorMessage = null,
            updatedAt = System.currentTimeMillis(),
        )
        dao.upsert(updated)

        val initFile = if (playlist.initMapUrl != null) {
            val f = File(stagingDir, "init.mp4")
            if (!f.exists() || f.length() == 0L) {
                f.writeBytes(fetchBytes(playlist.initMapUrl!!, headers))
            }
            f
        } else {
            null
        }

        val keyCache = ConcurrentHashMap<String, ByteArray>()
        val existing = dao.getSegments(updated.id).associateBy { it.index }
        val segmentsCount = playlist.segments.size
        val segStateMap = ConcurrentHashMap<Int, SegmentEntity>()
        val downloadedBytes = AtomicLong(0L)
        val completedCount = AtomicInteger(0)

        for (seg in playlist.segments) {
            val segFile = File(stagingDir, "seg_${seg.index}.bin")
            val prev = existing[seg.index]
            if (prev?.state == SegmentState.DONE && segFile.exists() && segFile.length() > 0L) {
                downloadedBytes.addAndGet(segFile.length())
                completedCount.incrementAndGet()
                segStateMap[seg.index] = prev
            } else {
                segStateMap[seg.index] = SegmentEntity(
                    downloadId = updated.id,
                    index = seg.index,
                    startByte = seg.index.toLong(),
                    endByte = seg.index.toLong() + 1L,
                    currentByte = seg.index.toLong(),
                    state = SegmentState.PENDING,
                    metaUrl = seg.url,
                )
            }
        }
        dao.upsertSegments(segStateMap.values.toList())

        val semaphore = Semaphore(updated.maxConnections.coerceIn(1, 16))
        val activeConns = AtomicInteger(0)
        val lastEmit = AtomicLong(0L)

        fun emit(force: Boolean = false) {
            val now = System.currentTimeMillis()
            if (!force && now - lastEmit.get() < 250L) return
            lastEmit.set(now)
            val bytes = downloadedBytes.get()
            val done = completedCount.get().coerceAtLeast(1)
            val estimatedTotal = if (completedCount.get() == 0) {
                -1L
            } else {
                (bytes.toDouble() / done.toDouble() * segmentsCount.toDouble()).toLong().coerceAtLeast(bytes)
            }
            onProgress(
                HttpMultiSegmentEngine.LiveProgress(
                    downloadedBytes = bytes,
                    totalBytes = estimatedTotal,
                    activeConnections = activeConns.get(),
                    segments = segStateMap.values.sortedBy { it.index },
                )
            )
        }

        coroutineScope {
            val pending = playlist.segments.filter { seg ->
                segStateMap[seg.index]?.state != SegmentState.DONE
            }

            pending.map { seg ->
                async {
                    semaphore.withPermit {
                        if (!isActive) throw CancellationException()
                        activeConns.incrementAndGet()
                        segStateMap[seg.index] = segStateMap[seg.index]!!.copy(state = SegmentState.RUNNING)
                        try {
                            val segFile = File(stagingDir, "seg_${seg.index}.bin")
                            val raw = fetchBytesWithRetry(seg.url, headers)
                            rateLimiter.acquire(raw.size)
                            val data = decryptIfNeeded(raw, seg, keyCache, headers)
                            segFile.writeBytes(data)

                            val doneRow = segStateMap[seg.index]!!.copy(
                                currentByte = seg.index.toLong() + 1L,
                                state = SegmentState.DONE,
                            )
                            segStateMap[seg.index] = doneRow
                            dao.upsertSegment(doneRow)
                            downloadedBytes.addAndGet(data.size.toLong())
                            completedCount.incrementAndGet()
                            emit()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            val failRow = segStateMap[seg.index]!!.copy(state = SegmentState.FAILED)
                            segStateMap[seg.index] = failRow
                            dao.upsertSegment(failRow)
                            throw e
                        } finally {
                            activeConns.decrementAndGet()
                        }
                    }
                }
            }.awaitAll()
        }

        emit(force = true)
        dao.updateStatus(updated.id, DownloadStatus.MERGING)

        val mergedFile = File(stagingDir, "merged$ext")
        FileOutputStream(mergedFile, false).use { out ->
            if (initFile != null && initFile.exists()) {
                initFile.inputStream().use { it.copyTo(out, 64 * 1024) }
            }
            for (seg in playlist.segments.sortedBy { it.index }) {
                val segFile = File(stagingDir, "seg_${seg.index}.bin")
                if (!segFile.exists()) throw IOException("Missing HLS segment #${seg.index}")
                segFile.inputStream().use { it.copyTo(out, 64 * 1024) }
            }
        }

        val outputUri = OutputExporter.exportFile(
            context = context,
            source = mergedFile,
            desiredName = updated.fileName,
            mimeType = updated.mimeType,
            destinationTreeUri = updated.destinationUri,
        )
        val total = mergedFile.length()
        dao.markCompleted(updated.id, outputUri, total, total)
        stagingDir.deleteRecursively()
        outputUri
    }

    private suspend fun decryptIfNeeded(
        raw: ByteArray,
        seg: ParsedHlsSegment,
        keyCache: ConcurrentHashMap<String, ByteArray>,
        headers: Map<String, String>,
    ): ByteArray {
        val key = seg.key ?: return raw
        if (key.method != "AES-128" || key.uri == null) return raw

        val keyBytes = keyCache[key.uri] ?: fetchBytesWithRetry(key.uri, headers).also {
            if (it.size != 16) throw IOException("Invalid AES-128 key size: ${it.size}")
            keyCache[key.uri] = it
        }
        val ivBytes = if (!key.ivHex.isNullOrBlank()) {
            parseHexIv(key.ivHex)
        } else {
            ByteBuffer.allocate(16).putLong(8, seg.sequence).array()
        }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(ivBytes))
        return cipher.doFinal(raw)
    }

    private fun parseHexIv(raw: String): ByteArray {
        val hex = raw.removePrefix("0x").removePrefix("0X").padStart(32, '0').takeLast(32)
        return ByteArray(16) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }

    private fun fetchText(url: String, headers: Map<String, String>): String {
        val req = buildRequest(url, headers)
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw HttpStatusException(resp.code, "HTTP ${resp.code} fetching HLS playlist")
            return resp.body?.string() ?: ""
        }
    }

    private fun fetchBytes(url: String, headers: Map<String, String>): ByteArray {
        val req = buildRequest(url, headers)
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw HttpStatusException(resp.code, "HTTP ${resp.code} fetching HLS data")
            return resp.body?.bytes() ?: throw IOException("Empty HLS segment body")
        }
    }

    private suspend fun fetchBytesWithRetry(url: String, headers: Map<String, String>): ByteArray {
        var attempt = 0
        while (true) {
            try {
                return fetchBytes(url, headers)
            } catch (e: HttpStatusException) {
                if (e.code in setOf(401, 403, 404, 410) || attempt >= RETRY_DELAYS_MS.size) throw e
                delay(RETRY_DELAYS_MS[attempt++])
            } catch (e: Exception) {
                if (attempt >= RETRY_DELAYS_MS.size) throw e
                delay(RETRY_DELAYS_MS[attempt++])
            }
        }
    }

    private fun buildRequest(url: String, headers: Map<String, String>): Request {
        return Request.Builder().url(url).get().apply {
            headers.forEach { (k, v) -> header(k, v) }
            if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                header("User-Agent", "FetchDeck/0.1.0 (Android)")
            }
        }.build()
    }
}
