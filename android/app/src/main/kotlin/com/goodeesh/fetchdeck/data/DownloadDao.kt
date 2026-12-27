package com.goodeesh.fetchdeck.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    suspend fun getAll(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE status IN (:statuses) ORDER BY createdAt ASC")
    suspend fun getByStatuses(statuses: List<String>): List<DownloadEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DownloadEntity)

    @Update
    suspend fun update(entity: DownloadEntity)

    @Query("UPDATE downloads SET status = :status, errorMessage = :errorMessage, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(
        id: String,
        status: String,
        errorMessage: String? = null,
        updatedAt: Long = System.currentTimeMillis(),
    )

    @Query("UPDATE downloads SET downloadedBytes = :downloadedBytes, totalBytes = :totalBytes, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateProgress(
        id: String,
        downloadedBytes: Long,
        totalBytes: Long,
        updatedAt: Long = System.currentTimeMillis(),
    )

    @Query("UPDATE downloads SET status = :status, outputUri = :outputUri, downloadedBytes = :downloadedBytes, totalBytes = :totalBytes, errorMessage = NULL, updatedAt = :updatedAt WHERE id = :id")
    suspend fun markCompleted(
        id: String,
        outputUri: String,
        downloadedBytes: Long,
        totalBytes: Long,
        status: String = DownloadStatus.COMPLETED,
        updatedAt: Long = System.currentTimeMillis(),
    )

    @Query("UPDATE downloads SET url = :url, finalUrl = NULL, status = :status, errorMessage = NULL, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateSourceUrl(
        id: String,
        url: String,
        status: String = DownloadStatus.PAUSED,
        updatedAt: Long = System.currentTimeMillis(),
    )

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM segments WHERE downloadId = :downloadId ORDER BY `index` ASC")
    suspend fun getSegments(downloadId: String): List<SegmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSegments(segments: List<SegmentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSegment(segment: SegmentEntity)

    @Query("UPDATE segments SET currentByte = :currentByte, endByte = :endByte, state = :state WHERE downloadId = :downloadId AND `index` = :index")
    suspend fun updateSegment(
        downloadId: String,
        index: Int,
        currentByte: Long,
        endByte: Long,
        state: String,
    )

    @Query("DELETE FROM segments WHERE downloadId = :downloadId")
    suspend fun deleteSegments(downloadId: String)
}
