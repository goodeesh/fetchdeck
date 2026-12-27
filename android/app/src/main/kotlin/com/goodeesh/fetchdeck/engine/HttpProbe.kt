package com.goodeesh.fetchdeck.engine

import com.goodeesh.fetchdeck.data.DownloadKind
import com.goodeesh.fetchdeck.storage.OutputExporter
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class HlsVariantInfo(
    val label: String,
    val bandwidth: Long,
    val resolution: String?,
    val url: String,
)

data class ProbeResult(
    val kind: String,
    val finalUrl: String,
    val fileName: String,
    val totalBytes: Long,
    val acceptRanges: Boolean,
    val etag: String?,
    val lastModified: String?,
    val mimeType: String?,
    val variants: List<HlsVariantInfo> = emptyList(),
)

object HttpProbe {
    fun parseHeadersJson(headersJson: String?): Map<String, String> {
        if (headersJson.isNullOrBlank()) return emptyMap()
        return try {
            val obj = JSONObject(headersJson)
            val map = linkedMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optString(k, "").trim()
                if (k.isNotBlank() && v.isNotEmpty()) map[k] = v
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun probe(client: OkHttpClient, url: String, headers: Map<String, String> = emptyMap()): ProbeResult {
        val trimmed = url.trim()
        if (trimmed.startsWith("magnet:", ignoreCase = true)) {
            val dn = Regex("[?&]dn=([^&]+)").find(trimmed)?.groupValues?.get(1)
                ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
                ?: "Magnet download"
            return ProbeResult(
                kind = DownloadKind.TORRENT,
                finalUrl = trimmed,
                fileName = OutputExporter.sanitizeFileName(dn, "torrent"),
                totalBytes = -1L,
                acceptRanges = false,
                etag = null,
                lastModified = null,
                mimeType = "application/x-bittorrent",
            )
        }

        // First try HEAD.
        val headResult = runCatching { executeHead(client, trimmed, headers) }.getOrNull()
        val probed = if (
            headResult != null &&
            headResult.totalBytes >= 0L &&
            headResult.mimeType != null
        ) {
            headResult
        } else {
            executeRangeGetFallback(client, trimmed, headers) ?: headResult
                ?: throw IllegalStateException("Could not reach URL: $trimmed")
        }

        // Detect HLS playlist by URL extension or MIME type.
        val lowerUrl = probed.finalUrl.substringBefore('?').substringBefore('#').lowercase()
        val lowerMime = probed.mimeType?.lowercase().orEmpty()
        val looksLikeHls = lowerUrl.endsWith(".m3u8") ||
            lowerMime.contains("mpegurl") ||
            lowerMime.contains("vnd.apple.mpegurl")

        if (looksLikeHls) {
            val body = fetchText(client, probed.finalUrl, headers)
            if (body.contains("#EXTM3U")) {
                val parsed = HlsPlaylistParser.parse(probed.finalUrl, body)
                val baseName = probed.fileName.substringBeforeLast('.').ifBlank { "stream" }
                val ext = if (parsed.isFmp4) ".mp4" else ".ts"
                val variants = parsed.variants.map { v ->
                    HlsVariantInfo(
                        label = v.label,
                        bandwidth = v.bandwidth,
                        resolution = v.resolution,
                        url = v.url,
                    )
                }
                return probed.copy(
                    kind = DownloadKind.HLS,
                    fileName = OutputExporter.sanitizeFileName("$baseName$ext", "stream$ext"),
                    totalBytes = -1L,
                    acceptRanges = false,
                    mimeType = if (parsed.isFmp4) "video/mp4" else "video/mp2t",
                    variants = variants,
                )
            }
        }

        return probed
    }

    private fun executeHead(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String>,
    ): ProbeResult? {
        val req = Request.Builder().url(url).head().apply {
            headers.forEach { (k, v) -> header(k, v) }
            if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                header("User-Agent", "FetchDeck/0.1.0 (Android)")
            }
        }.build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val finalUrl = resp.request.url.toString()
            val length = resp.header("Content-Length")?.toLongOrNull() ?: -1L
            val acceptRanges = resp.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
            val contentDisp = resp.header("Content-Disposition")
            val mime = resp.header("Content-Type")?.substringBefore(';')?.trim()
            val fileName = resolveFileName(finalUrl, contentDisp, mime)
            return ProbeResult(
                kind = DownloadKind.HTTP,
                finalUrl = finalUrl,
                fileName = fileName,
                totalBytes = length,
                acceptRanges = acceptRanges && length > 0L,
                etag = resp.header("ETag"),
                lastModified = resp.header("Last-Modified"),
                mimeType = mime,
            )
        }
    }

    private fun executeRangeGetFallback(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String>,
    ): ProbeResult? {
        val req = Request.Builder().url(url).get().header("Range", "bytes=0-0").apply {
            headers.forEach { (k, v) -> header(k, v) }
            if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                header("User-Agent", "FetchDeck/0.1.0 (Android)")
            }
        }.build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 206) return null
            val finalUrl = resp.request.url.toString()
            val is206 = resp.code == 206
            val contentRangeTotal = resp.header("Content-Range")
                ?.substringAfterLast('/')
                ?.trim()
                ?.takeIf { it != "*" }
                ?.toLongOrNull()
            val length = contentRangeTotal ?: resp.header("Content-Length")?.toLongOrNull() ?: -1L
            val acceptRanges = is206 || resp.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
            val contentDisp = resp.header("Content-Disposition")
            val mime = resp.header("Content-Type")?.substringBefore(';')?.trim()
            val fileName = resolveFileName(finalUrl, contentDisp, mime)
            return ProbeResult(
                kind = DownloadKind.HTTP,
                finalUrl = finalUrl,
                fileName = fileName,
                totalBytes = length,
                acceptRanges = acceptRanges && length > 0L,
                etag = resp.header("ETag"),
                lastModified = resp.header("Last-Modified"),
                mimeType = mime,
            )
        }
    }

    private fun fetchText(client: OkHttpClient, url: String, headers: Map<String, String>): String {
        val req = Request.Builder().url(url).get().apply {
            headers.forEach { (k, v) -> header(k, v) }
            if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                header("User-Agent", "FetchDeck/0.1.0 (Android)")
            }
        }.build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code} fetching playlist")
            return resp.body?.string() ?: ""
        }
    }

    fun resolveFileName(finalUrl: String, contentDisposition: String?, mimeType: String?): String {
        if (!contentDisposition.isNullOrBlank()) {
            // RFC 5987 filename*=UTF-8''...
            val extMatch = Regex("""filename\*\s*=\s*[^']*''([^;\s]+)""", RegexOption.IGNORE_CASE)
                .find(contentDisposition)
            if (extMatch != null) {
                val decoded = runCatching {
                    URLDecoder.decode(extMatch.groupValues[1], StandardCharsets.UTF_8.name())
                }.getOrDefault(extMatch.groupValues[1])
                if (decoded.isNotBlank()) return OutputExporter.sanitizeFileName(decoded)
            }
            val stdMatch = Regex("""filename\s*=\s*"?([^";]+)"?""", RegexOption.IGNORE_CASE)
                .find(contentDisposition)
            if (stdMatch != null && stdMatch.groupValues[1].isNotBlank()) {
                return OutputExporter.sanitizeFileName(stdMatch.groupValues[1])
            }
        }

        // Check query parameters commonly carrying filenames (e.g. S3 signed URLs, CDNs).
        val parsedUri = runCatching { android.net.Uri.parse(finalUrl) }.getOrNull()
        if (parsedUri != null) {
            val rcd = parsedUri.getQueryParameter("response-content-disposition")
            if (!rcd.isNullOrBlank()) {
                val extMatch = Regex("""filename\*\s*=\s*[^']*''([^;\s]+)""", RegexOption.IGNORE_CASE).find(rcd)
                if (extMatch != null) {
                    val decoded = runCatching {
                        URLDecoder.decode(extMatch.groupValues[1], StandardCharsets.UTF_8.name())
                    }.getOrDefault(extMatch.groupValues[1])
                    if (decoded.isNotBlank()) return OutputExporter.sanitizeFileName(decoded)
                }
                val stdMatch = Regex("""filename\s*=\s*"?([^";]+)"?""", RegexOption.IGNORE_CASE).find(rcd)
                if (stdMatch != null && stdMatch.groupValues[1].isNotBlank()) {
                    return OutputExporter.sanitizeFileName(stdMatch.groupValues[1])
                }
            }
            for (key in listOf("filename", "file", "name", "title")) {
                val valStr = parsedUri.getQueryParameter(key)?.trim()
                if (!valStr.isNullOrEmpty()) {
                    return OutputExporter.sanitizeFileName(valStr)
                }
            }
        }

        val pathPart = finalUrl.substringBefore('?').substringBefore('#').substringAfterLast('/')
        val decoded = runCatching {
            URLDecoder.decode(pathPart, StandardCharsets.UTF_8.name())
        }.getOrDefault(pathPart)
        if (decoded.isNotBlank()) {
            return OutputExporter.sanitizeFileName(decoded)
        }

        val ext = mimeType?.let {
            android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(it)
        }
        return if (!ext.isNullOrBlank()) "download.$ext" else "download"
    }
}
