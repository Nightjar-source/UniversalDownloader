package com.universaldownloader.core.database

import com.universaldownloader.core.model.AppError
import com.universaldownloader.core.model.DownloadItem
import com.universaldownloader.core.model.DownloadState
import com.universaldownloader.core.model.ErrorCodec
import com.universaldownloader.core.model.LibraryItem
import com.universaldownloader.core.model.MediaKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class DownloadRepository(private val dao: DownloadDao) {
    val all: Flow<List<DownloadItem>> = dao.observeAll().map { list -> list.map { it.toModel() } }

    suspend fun get(id: Long): DownloadItem? = dao.findById(id)?.toModel()
    suspend fun findDuplicate(url: String, formatId: String): DownloadItem? =
        dao.findDuplicate(url, formatId)?.toModel()

    suspend fun insert(item: DownloadItem): Long = dao.insert(item.toEntity())
    suspend fun update(item: DownloadItem) = dao.update(item.toEntity())
    suspend fun delete(id: Long) = dao.deleteById(id)
    suspend fun clear() = dao.clear()

    /** On app start, interrupted work is marked FAILED so the user can retry explicitly. */
    suspend fun recoverInterrupted() {
        val active = setOf(
            DownloadState.RESOLVING.name,
            DownloadState.DOWNLOADING.name,
            DownloadState.MERGING.name
        )
        dao.observeAll().map { list ->
            list.filter { it.state in active }
        }.let { flow ->
            kotlinx.coroutines.flow.first(flow)
        }.forEach { entity ->
            dao.setState(
                entity.id,
                DownloadState.FAILED.name,
                ErrorCodec.encode(AppError.Interrupted)
            )
        }
    }
}

class LibraryRepository(private val dao: LibraryDao) {
    val all: Flow<List<LibraryItem>> = dao.observeAll().map { list -> list.map { it.toModel() } }

    suspend fun add(item: LibraryItem): Long = dao.insert(item.toEntity())
    suspend fun delete(id: Long) = dao.deleteById(id)
    suspend fun rename(id: Long, title: String) = dao.rename(id, title)
}

private fun DownloadEntity.toModel() = DownloadItem(
    id = id,
    sourceUrl = sourceUrl,
    directUrl = directUrl,
    title = title,
    formatId = formatId,
    mimeType = mimeType,
    kind = runCatching { MediaKind.valueOf(kind) }.getOrDefault(MediaKind.OTHER),
    state = runCatching { DownloadState.valueOf(state) }.getOrDefault(DownloadState.FAILED),
    bytesDownloaded = bytesDownloaded,
    totalBytes = totalBytes,
    filePath = filePath,
    error = ErrorCodec.decode(errorCode),
    createdAt = createdAt,
    updatedAt = updatedAt,
    attempts = attempts,
)

private fun DownloadItem.toEntity() = DownloadEntity(
    id = id,
    sourceUrl = sourceUrl,
    directUrl = directUrl,
    title = title,
    formatId = formatId,
    mimeType = mimeType,
    kind = kind.name,
    state = state.name,
    bytesDownloaded = bytesDownloaded,
    totalBytes = totalBytes,
    filePath = filePath,
    errorCode = ErrorCodec.encode(error),
    createdAt = createdAt,
    updatedAt = updatedAt,
    attempts = attempts,
)

private fun LibraryEntity.toModel() = LibraryItem(
    id = id,
    title = title,
    filePath = filePath,
    mimeType = mimeType,
    kind = runCatching { MediaKind.valueOf(kind) }.getOrDefault(MediaKind.OTHER),
    sizeBytes = sizeBytes,
    addedAt = addedAt,
    sourceUrl = sourceUrl,
)

private fun LibraryItem.toEntity() = LibraryEntity(
    id = id,
    title = title,
    filePath = filePath,
    mimeType = mimeType,
    kind = kind.name,
    sizeBytes = sizeBytes,
    addedAt = addedAt,
    sourceUrl = sourceUrl,
)
