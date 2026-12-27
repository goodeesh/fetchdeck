package com.goodeesh.fetchdeck.engine

import java.net.URI

data class ParsedHlsVariant(
    val label: String,
    val bandwidth: Long,
    val resolution: String?,
    val url: String,
)

data class ParsedHlsKey(
    val method: String,
    val uri: String?,
    val ivHex: String?,
)

data class ParsedHlsSegment(
    val index: Int,
    val url: String,
    val durationSec: Double,
    val sequence: Long,
    val key: ParsedHlsKey?,
)

data class ParsedHlsPlaylist(
    val isMaster: Boolean,
    val variants: List<ParsedHlsVariant> = emptyList(),
    val segments: List<ParsedHlsSegment> = emptyList(),
    val initMapUrl: String? = null,
    val isFmp4: Boolean = false,
)

object HlsPlaylistParser {
    fun parse(playlistUrl: String, content: String): ParsedHlsPlaylist {
        val baseUri = URI(playlistUrl)
        val lines = content.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()

        if (lines.none { it == "#EXTM3U" }) {
            throw IllegalArgumentException("Not a valid HLS playlist (#EXTM3U missing)")
        }

        // Reject DRM session keys early.
        val hasDrm = lines.any { line ->
            (line.startsWith("#EXT-X-SESSION-KEY:") || line.startsWith("#EXT-X-KEY:")) &&
                (line.contains("SAMPLE-AES", ignoreCase = true) ||
                    line.contains("urn:uuid:edef8ba9", ignoreCase = true) ||
                    line.contains("playready", ignoreCase = true) ||
                    line.contains("fairplay", ignoreCase = true))
        }
        if (hasDrm) {
            throw IllegalStateException("DRM-protected HLS streams (SAMPLE-AES / Widevine) are not supported.")
        }

        if (lines.any { it.startsWith("#EXT-X-STREAM-INF:") }) {
            val variants = mutableListOf<ParsedHlsVariant>()
            var i = 0
            while (i < lines.size) {
                val line = lines[i]
                if (line.startsWith("#EXT-X-STREAM-INF:")) {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    val bw = attrs["BANDWIDTH"]?.toLongOrNull() ?: 0L
                    val res = attrs["RESOLUTION"]
                    val nextUrlLine = lines.drop(i + 1).firstOrNull { !it.startsWith("#") }
                    if (nextUrlLine != null) {
                        val label = buildString {
                            if (!res.isNullOrBlank()) {
                                val h = res.substringAfter('x', res)
                                append("${h}p")
                            } else {
                                append("Stream")
                            }
                            if (bw > 0) {
                                append(" · ")
                                append(String.format("%.1f Mbps", bw / 1_000_000.0))
                            }
                        }
                        variants.add(
                            ParsedHlsVariant(
                                label = label,
                                bandwidth = bw,
                                resolution = res,
                                url = resolveUrl(baseUri, nextUrlLine),
                            )
                        )
                    }
                }
                i++
            }
            return ParsedHlsPlaylist(
                isMaster = true,
                variants = variants.sortedByDescending { it.bandwidth },
            )
        }

        // Media playlist
        var mediaSequence = 0L
        var currentKey: ParsedHlsKey? = null
        var initMapUrl: String? = null
        var pendingDuration = 0.0
        val segments = mutableListOf<ParsedHlsSegment>()

        for (line in lines) {
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> {
                    mediaSequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                }
                line.startsWith("#EXT-X-KEY:") -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    val method = attrs["METHOD"]?.uppercase() ?: "NONE"
                    if (method == "NONE") {
                        currentKey = null
                    } else if (method == "AES-128") {
                        val keyUri = attrs["URI"]?.let { resolveUrl(baseUri, it) }
                        currentKey = ParsedHlsKey(method = method, uri = keyUri, ivHex = attrs["IV"])
                    } else {
                        throw IllegalStateException("Unsupported HLS encryption method: $method")
                    }
                }
                line.startsWith("#EXT-X-MAP:") -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    attrs["URI"]?.let { initMapUrl = resolveUrl(baseUri, it) }
                }
                line.startsWith("#EXTINF:") -> {
                    val durStr = line.substringAfter(':').substringBefore(',').trim()
                    pendingDuration = durStr.toDoubleOrNull() ?: 0.0
                }
                !line.startsWith("#") -> {
                    val idx = segments.size
                    segments.add(
                        ParsedHlsSegment(
                            index = idx,
                            url = resolveUrl(baseUri, line),
                            durationSec = pendingDuration,
                            sequence = mediaSequence + idx,
                            key = currentKey,
                        )
                    )
                    pendingDuration = 0.0
                }
            }
        }

        if (segments.isEmpty()) {
            throw IllegalStateException("HLS playlist contains no downloadable segments.")
        }

        return ParsedHlsPlaylist(
            isMaster = false,
            segments = segments,
            initMapUrl = initMapUrl,
            isFmp4 = initMapUrl != null || segments.first().url.substringBefore('?').lowercase().endsWith(".m4s"),
        )
    }

    private fun resolveUrl(base: URI, raw: String): String {
        val trimmed = raw.trim()
        return runCatching { base.resolve(trimmed).toString() }.getOrDefault(trimmed)
    }

    private fun parseAttributes(attrString: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        val regex = Regex("""([A-Z0-9-]+)=("([^"]*)"|[^,]*)""")
        for (match in regex.findAll(attrString)) {
            val key = match.groupValues[1].uppercase()
            val quoted = match.groupValues[3]
            val unquoted = match.groupValues[2]
            result[key] = if (unquoted.startsWith("\"")) quoted else unquoted
        }
        return result
    }
}
