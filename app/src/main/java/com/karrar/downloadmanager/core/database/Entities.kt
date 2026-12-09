package com.karrar.downloadmanager.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sourceUrl: String,
    val directUrl: String,
    val title: String,
    val formatId: String,
    val mimeType: String,
    val kind: String,
    val state: String,
    val bytesDownloaded: Long,
    val totalBytes: Long?,
    val filePath: String?,
    val errorCode: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val attempts: Int,
    val thumbnailUrl: String? = null,
    /** The chosen format is video-only and an audio track must be merged in. */
    val needsAudioMerge: Boolean = false,
    /** Public per-format request headers, JSON encoded; no cookies/credentials. */
    val requestHeaders: String? = null,
    /** Real pixel size of the chosen format (null for audio/images). */
    val width: Int? = null,
    val height: Int? = null,
)

@Entity(tableName = "library")
data class LibraryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val filePath: String,
    val mimeType: String,
    val kind: String,
    val sizeBytes: Long,
    val addedAt: Long,
    val sourceUrl: String?,
    val thumbnailUrl: String? = null,
)
