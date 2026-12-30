package com.goodeesh.fetchdeck.engine

import android.content.Context
import android.net.Uri
import com.goodeesh.fetchdeck.data.DownloadDao
import com.goodeesh.fetchdeck.data.DownloadEntity
import com.goodeesh.fetchdeck.data.DownloadStatus
import com.goodeesh.fetchdeck.storage.OutputExporter
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class YtDlpFormatPreset(
    val id: String,
    val label: String,
    val selector: String,
    val isAudio: Boolean = false,
    val audioFormat: String? = null,
    val height: Int? = null,
)

data class YtDlpInspection(
    val title: String,
    val uploader: String?,
    val durationSec: Long,
    val thumbnailUrl: String?,
    val webpageUrl: String,
    val presets: List<YtDlpFormatPreset>,
)

data class YtDlpLiveProgress(
    val percent: Float,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBps: Long,
    val etaSeconds: Long,
)

/**
 * Lazy yt-dlp + FFmpeg engine backed by io.github.junkfood02.youtubedl-android.
 * Initializes embedded Python & FFmpeg only on first video-site inspect/download/update,
 * keeping cold start fast for HTTP/HLS/torrent users.
 */
class YtDlpEngine(
    private val context: Context,
    private val dao: DownloadDao,
) {
    private val initLock = Any()
    @Volatile
    private var initialized = false

    @Volatile
    private var autoUpdatedOnce = false

    companion object {
        private val KNOWN_HOSTS = setOf(
            "youtube.com",
            "www.youtube.com",
            "m.youtube.com",
            "music.youtube.com",
            "youtu.be",
            "tiktok.com",
            "www.tiktok.com",
            "vm.tiktok.com",
            "vt.tiktok.com",
            "instagram.com",
            "www.instagram.com",
            "twitter.com",
            "www.twitter.com",
            "x.com",
            "www.x.com",
            "reddit.com",
            "www.reddit.com",
            "v.redd.it",
            "twitch.tv",
            "www.twitch.tv",
            "clips.twitch.tv",
            "vimeo.com",
            "www.vimeo.com",
            "dailymotion.com",
            "www.dailymotion.com",
            "facebook.com",
            "www.facebook.com",
            "fb.watch",
            "soundcloud.com",
            "www.soundcloud.com",
            "bilibili.com",
            "www.bilibili.com",
            "b23.tv",
            "streamable.com",
        )

        private const val PREFIX_AUDIO = "audio:"
        private const val DEFAULT_VIDEO_SELECTOR = "bestvideo[ext=mp4]+bestaudio[ext=m4a]/bestvideo+bestaudio/best"

        fun isSupportedSiteUrl(url: String): Boolean {
            val trimmed = url.trim()
            if (!trimmed.startsWith("http://", true) && !trimmed.startsWith("https://", true)) {
                return false
            }
            val host = runCatching { Uri.parse(trimmed).host?.lowercase() }.getOrNull() ?: return false
            if (host in KNOWN_HOSTS) return true
            return KNOWN_HOSTS.any { host.endsWith(".$it") }
        }

        private val SPEED_REGEX = Regex("""at\s+([0-9.]+)\s*(KiB|MiB|GiB|KB|MB|GB|B)/s""", RegexOption.IGNORE_CASE)
        private val TOTAL_REGEX = Regex("""of\s+~?\s*([0-9.]+)\s*(KiB|MiB|GiB|KB|MB|GB|B)""", RegexOption.IGNORE_CASE)
    }

    private fun ensureInitialized() {
        if (initialized) return
        synchronized(initLock) {
            if (initialized) return
            val appCtx = context.applicationContext
            YoutubeDL.getInstance().init(appCtx)
            FFmpeg.getInstance().init(appCtx)
            initialized = true
        }
    }

    suspend fun getVersion(): String? = withContext(Dispatchers.IO) {
        runCatching {
            ensureInitialized()
            YoutubeDL.getInstance().version(context.applicationContext)
        }.getOrNull()
    }

    suspend fun update(channelName: String = "STABLE"): Pair<String, String?> = withContext(Dispatchers.IO) {
        ensureInitialized()
        val channel = when (channelName.uppercase()) {
            "NIGHTLY" -> YoutubeDL.UpdateChannel.NIGHTLY
            "MASTER" -> YoutubeDL.UpdateChannel.MASTER
            else -> YoutubeDL.UpdateChannel.STABLE
        }
        val status = YoutubeDL.getInstance().updateYoutubeDL(context.applicationContext, channel)
        val version = runCatching { YoutubeDL.getInstance().version(context.applicationContext) }.getOrNull()
        (status?.name ?: "DONE") to version
    }

    suspend fun inspect(url: String, headers: Map<String, String> = emptyMap()): YtDlpInspection =
        withContext(Dispatchers.IO) {
            ensureInitialized()
            val req = YoutubeDLRequest(url.trim()).apply {
                addOption("--no-playlist")
                addOption("--no-warnings")
                headers.forEach { (k, v) -> addOption("--add-header", "$k: $v") }
            }
            val info = YoutubeDL.getInstance().getInfo(req)
            val heights = info.formats
                ?.mapNotNull { it.height.takeIf { h -> h > 0 } }
                ?.distinct()
                ?.sortedDescending()
                .orEmpty()

            val presets = buildList {
                add(
                    YtDlpFormatPreset(
                        id = "best",
                        label = "Best (Auto MP4)",
                        selector = DEFAULT_VIDEO_SELECTOR,
                    )
                )
                val standardTargets = listOf(2160, 1440, 1080, 720, 480, 360)
                for (target in standardTargets) {
                    val hasMatch = heights.isEmpty() || heights.any { it >= target - 40 && it <= target + 40 }
                    if (hasMatch) {
                        val badge = if (target == 2160) "4K (2160p)" else "${target}p"
                        add(
                            YtDlpFormatPreset(
                                id = "v$target",
                                label = badge,
                                selector = "bestvideo[height<=$target][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=$target]+bestaudio/best[height<=$target]/best",
                                height = target,
                            )
                        )
                    }
                }
                add(
                    YtDlpFormatPreset(
                        id = "audio_m4a",
                        label = "Audio (M4A)",
                        selector = "${PREFIX_AUDIO}m4a",
                        isAudio = true,
                        audioFormat = "m4a",
                    )
                )
                add(
                    YtDlpFormatPreset(
                        id = "audio_mp3",
                        label = "Audio (MP3)",
                        selector = "${PREFIX_AUDIO}mp3",
                        isAudio = true,
                        audioFormat = "mp3",
                    )
                )
            }

            YtDlpInspection(
                title = info.title?.takeIf { it.isNotBlank() } ?: "video",
                uploader = info.uploader?.takeIf { it.isNotBlank() },
                durationSec = info.duration.toLong().coerceAtLeast(0L),
                thumbnailUrl = info.thumbnail?.takeIf { it.isNotBlank() },
                webpageUrl = info.webpageUrl?.takeIf { it.isNotBlank() } ?: url.trim(),
                presets = presets,
            )
        }

    suspend fun run(
        entity: DownloadEntity,
        globalSpeedLimitBps: Long,
        onProgress: (YtDlpLiveProgress) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        ensureInitialized()
        val stagingDir = File(entity.stagingDir).apply { mkdirs() }
        val headers = HttpProbe.parseHeadersJson(entity.headersJson)
        val rawSelector = entity.formatSelector?.trim().takeIf { !it.isNullOrEmpty() }
            ?: DEFAULT_VIDEO_SELECTOR

        val isAudio = rawSelector.startsWith(PREFIX_AUDIO)
        val audioFmt = if (isAudio) rawSelector.removePrefix(PREFIX_AUDIO).ifBlank { "m4a" } else null

        val safeBase = OutputExporter.sanitizeFileName(
            entity.fileName.substringBeforeLast('.').ifBlank { entity.fileName },
            "%(title).120s",
        )
        val outTemplate = File(stagingDir, "$safeBase.%(ext)s").absolutePath

        val reqBuilder: (String?) -> YoutubeDLRequest = { playerClient ->
            YoutubeDLRequest(entity.url).apply {
                addOption("-o", outTemplate)
                addOption("--no-playlist")
                addOption("--newline")
                addOption("--no-mtime")
                addOption("--no-warnings")
                addOption("--continue")
                addOption("--retries", "3")
                addOption("--fragment-retries", "3")
                if (!playerClient.isNullOrBlank()) {
                    addOption("--rm-cache-dir")
                    addOption("--extractor-args", "youtube:player_client=$playerClient")
                }
                if (isAudio) {
                    addOption("-f", "bestaudio/best")
                    addOption("-x")
                    addOption("--audio-format", audioFmt ?: "m4a")
                    addOption("--audio-quality", "0")
                    addOption("--embed-metadata")
                } else {
                    addOption("-f", rawSelector)
                    addOption("--merge-output-format", "mp4")
                }
                if (globalSpeedLimitBps > 0L) {
                    val limitKb = (globalSpeedLimitBps / 1024L).coerceAtLeast(1L)
                    addOption("--limit-rate", "${limitKb}K")
                }
                headers.forEach { (k, v) -> addOption("--add-header", "$k: $v") }
            }
        }

        dao.updateStatus(entity.id, DownloadStatus.RUNNING)

        var lastTotal = entity.totalBytes
        fun executeOnce(req: YoutubeDLRequest) {
            YoutubeDL.getInstance().execute(req, entity.id) { progress, etaInSeconds, line ->
                val pct = progress.coerceIn(0f, 100f)
                val parsedTotal = line?.let { parseSizeBytes(TOTAL_REGEX.find(it)) } ?: -1L
                if (parsedTotal > 0L) lastTotal = parsedTotal
                val speed = line?.let { parseSizeBytes(SPEED_REGEX.find(it)) } ?: 0L
                val downloaded = if (lastTotal > 0L) {
                    ((lastTotal * pct) / 100f).toLong().coerceIn(0L, lastTotal)
                } else {
                    0L
                }
                onProgress(
                    YtDlpLiveProgress(
                        percent = pct,
                        downloadedBytes = downloaded,
                        totalBytes = lastTotal,
                        speedBps = speed,
                        etaSeconds = etaInSeconds.coerceAtLeast(-1L),
                    )
                )
            }
        }

        val isYouTube = entity.url.contains("youtube.com", ignoreCase = true) ||
            entity.url.contains("youtu.be", ignoreCase = true)

        try {
            val attempts = if (isYouTube) listOf(null, "android", "web_embedded,tv") else listOf(null)
            var lastError: Exception? = null
            var succeeded = false
            for ((idx, client) in attempts.withIndex()) {
                try {
                    executeOnce(reqBuilder(client))
                    succeeded = true
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val msg = e.message.orEmpty()
                    if (msg.contains("canceled", ignoreCase = true) ||
                        msg.contains("interrupted", ignoreCase = true)
                    ) {
                        throw CancellationException(msg)
                    }
                    lastError = e
                    val is403 = msg.contains("403", ignoreCase = true) ||
                        msg.contains("Forbidden", ignoreCase = true)
                    if (!is403 || idx == attempts.lastIndex) break
                    // Auto-update yt-dlp once on first YouTube 403 before retrying with fallback player_client.
                    if (idx == 0 && !autoUpdatedOnce) {
                        autoUpdatedOnce = true
                        runCatching { update("NIGHTLY") }
                    }
                }
            }
            if (!succeeded) {
                throw IOException(lastError?.message ?: "yt-dlp failed to download this video", lastError)
            }
        } catch (e: CancellationException) {
            destroy(entity.id)
            throw e
        }

        dao.updateStatus(entity.id, DownloadStatus.MERGING)
        val produced = stagingDir.listFiles()
            ?.filter { file ->
                file.isFile &&
                    !file.name.endsWith(".part") &&
                    !file.name.endsWith(".ytdl") &&
                    !file.name.endsWith(".temp")
            }
            ?.maxByOrNull { it.lastModified() }
            ?: throw IOException("No output file was produced by yt-dlp.")

        val finalMime = OutputExporter.guessMimeType(produced.name, if (isAudio) "audio/$audioFmt" else "video/mp4")
        val outputUri = OutputExporter.exportFile(
            context = context,
            source = produced,
            desiredName = produced.name,
            mimeType = finalMime,
            destinationTreeUri = entity.destinationUri,
        )
        val finalSize = produced.length()
        dao.upsert(
            entity.copy(
                fileName = produced.name,
                mimeType = finalMime,
                status = DownloadStatus.COMPLETED,
                outputUri = outputUri,
                downloadedBytes = finalSize,
                totalBytes = finalSize,
                errorMessage = null,
                updatedAt = System.currentTimeMillis(),
            )
        )
        stagingDir.deleteRecursively()
        outputUri
    }

    fun destroy(processId: String) {
        if (!initialized) return
        runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
    }

    private fun parseSizeBytes(match: MatchResult?): Long {
        if (match == null) return -1L
        val num = match.groupValues[1].toDoubleOrNull() ?: return -1L
        val unit = match.groupValues[2].uppercase()
        val mult = when (unit) {
            "GIB" -> 1024.0 * 1024.0 * 1024.0
            "MIB" -> 1024.0 * 1024.0
            "KIB" -> 1024.0
            "GB" -> 1_000_000_000.0
            "MB" -> 1_000_000.0
            "KB" -> 1_000.0
            else -> 1.0
        }
        return (num * mult).toLong()
    }
}
