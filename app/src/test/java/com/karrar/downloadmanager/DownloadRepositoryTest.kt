package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.database.DownloadDao
import com.karrar.downloadmanager.core.database.DownloadEntity
import com.karrar.downloadmanager.core.database.DownloadRepository
import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.DownloadItem
import com.karrar.downloadmanager.core.model.DownloadState
import com.karrar.downloadmanager.core.model.MediaKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadRepositoryTest {

    private class FakeDao : DownloadDao {
        val store = MutableStateFlow<List<DownloadEntity>>(emptyList())
        private var nextId = 1L

        override fun observeAll(): Flow<List<DownloadEntity>> = store

        override suspend fun findById(id: Long) = store.value.firstOrNull { it.id == id }

        override suspend fun findInterrupted() = store.value.filter {
            it.state in setOf("RESOLVING", "DOWNLOADING", "MERGING")
        }

        override suspend fun findDuplicate(url: String, formatId: String) =
            store.value.firstOrNull { it.sourceUrl == url && it.formatId == formatId }

        override suspend fun insert(item: DownloadEntity): Long {
            val id = if (item.id == 0L) nextId++ else item.id
            store.value = store.value + item.copy(id = id)
            return id
        }

        override suspend fun update(item: DownloadEntity) {
            store.value = store.value.map { if (it.id == item.id) item else it }
        }

        override suspend fun delete(item: DownloadEntity) {
            store.value = store.value.filterNot { it.id == item.id }
        }

        override suspend fun deleteById(id: Long) {
            store.value = store.value.filterNot { it.id == id }
        }

        override suspend fun clear() {
            store.value = emptyList()
        }

        override suspend fun setState(id: Long, state: String, error: String?) {
            store.value = store.value.map {
                if (it.id == id) it.copy(state = state, errorCode = error) else it
            }
        }
    }

    private fun item(
        url: String = "https://cdn.example.com/a.mp4",
        format: String = "direct",
        state: DownloadState = DownloadState.QUEUED,
        totalBytes: Long? = 100L,
    ) = DownloadItem(
        sourceUrl = url,
        directUrl = url,
        title = "a.mp4",
        formatId = format,
        mimeType = "video/mp4",
        kind = MediaKind.VIDEO,
        state = state,
        totalBytes = totalBytes,
        createdAt = 1L,
        updatedAt = 1L,
    )

    @Test
    fun `duplicate detection matches url and format`() = runBlocking {
        val repo = DownloadRepository(FakeDao())
        repo.insert(item())
        assertNotNull(repo.findDuplicate("https://cdn.example.com/a.mp4", "direct"))
        assertNull(repo.findDuplicate("https://cdn.example.com/a.mp4", "720p"))
        assertNull(repo.findDuplicate("https://cdn.example.com/b.mp4", "direct"))
    }

    @Test
    fun `entity and model round trip preserves state and error`() = runBlocking {
        val dao = FakeDao()
        val repo = DownloadRepository(dao)
        val id = repo.insert(item(state = DownloadState.FAILED))
        dao.setState(id, DownloadState.FAILED.name, "network")
        val result = repo.get(id)!!
        assertEquals(DownloadState.FAILED, result.state)
        assertEquals(AppError.Network, result.error)
    }

    @Test
    fun `recovery marks interrupted items failed but keeps paused`() = runBlocking {
        val repo = DownloadRepository(FakeDao())
        val downloading = repo.insert(item(state = DownloadState.DOWNLOADING))
        val paused = repo.insert(
            item(url = "https://cdn.example.com/b.mp4", state = DownloadState.PAUSED)
        )

        repo.recoverInterrupted()

        assertEquals(DownloadState.FAILED, repo.get(downloading)!!.state)
        assertEquals(AppError.Interrupted, repo.get(downloading)!!.error)
        assertEquals(DownloadState.PAUSED, repo.get(paused)!!.state)
    }

    @Test
    fun `progress is null when total unknown`() = runBlocking {
        val repo = DownloadRepository(FakeDao())
        val id = repo.insert(item(totalBytes = null))
        assertNull(repo.get(id)!!.progress)
    }
}
