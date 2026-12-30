package com.goodeesh.fetchdeck.data

import androidx.room.Entity
import androidx.room.PrimaryKey

object DownloadKind {
    const val HTTP = "HTTP"
    const val HLS = "HLS"
    const val TORRENT = "TORRENT"
    const val YTDLP = "YTDLP"
}

object DownloadStatus {
    const val QUEUED = "QUEUED"
    const val PROBING = "PROBING"
    const val RUNNING = "RUNNING"
    const val PAUSED = "PAUSED"
    const val WAITING_NETWORK = "WAITING_NETWORK"
    const val MERGING = "MERGING"
    const val COMPLETED = "COMPLETED"
    const val FAILED = "FAILED"
    const val CANCELLED = "CANCELLED"
}

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val id: String,
    val url: String,
    val finalUrl: String? = null,
    val kind: String,
    val status: String,
    val fileName: String,
    val mimeType: String? = null,
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val etag: String? = null,
    val lastModified: String? = null,
    val headersJson: String? = null,
    val maxConnections: Int = 8,
    val destinationUri: String? = null,
    val stagingDir: String,
    val outputUri: String? = null,
    val wifiOnly: Boolean = false,
    val errorMessage: String? = null,
    val resumeDataPath: String? = null,
    val selectedIndicesJson: String? = null,
    val checksumExpected: String? = null,
    val acceptRanges: Boolean = false,
    val infoHash: String? = null,
    val formatSelector: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)
