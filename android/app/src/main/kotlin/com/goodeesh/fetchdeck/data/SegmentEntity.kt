package com.goodeesh.fetchdeck.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

object SegmentState {
    const val PENDING = "PENDING"
    const val RUNNING = "RUNNING"
    const val DONE = "DONE"
    const val FAILED = "FAILED"
}

@Entity(
    tableName = "segments",
    primaryKeys = ["downloadId", "index"],
    foreignKeys = [
        ForeignKey(
            entity = DownloadEntity::class,
            parentColumns = ["id"],
            childColumns = ["downloadId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("downloadId")],
)
data class SegmentEntity(
    val downloadId: String,
    val index: Int,
    val startByte: Long,
    val endByte: Long,
    val currentByte: Long,
    val state: String,
    val metaUrl: String? = null,
)
