package com.universaldownloader

import com.universaldownloader.core.database.DownloadDao
import com.universaldownloader.core.database.DownloadEntity
import com.universaldownloader.core.database.DownloadRepository
import com.universaldownloader.core.model.AppError
import com.universaldownloader.core.model.DownloadState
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

    private fun entity(
        id: Long = 0L,
        url: String = "https://cdn.example.com/a.mp4",
        format: String = "direct",
        state: DownloadState = DownloadState.QUEUED,
    ) = DownloadEntity(
        id = id, sourceUrl = url, directUrl = url, title = "a.mp4",
        formatId = format, mimeType = "video/mp4", kind = "VIDEO", state = state.name,
        bytesDownloaded = 0L, totalBytes = 100L, filePath = null, errorCode = null,
        createdAt = 1L, updatedAt = 1L, attempts = 0,
    )

    @Test
    fun `duplicate detection matches url and format`() = runBlocking {
        val dao = FakeDao()
        val repo = DownloadRepository(dao)
        repo.insert(entity())
        assertNotNull(repo.findDuplicate("https://cdn.example.com/a.mp4", "direct"))
        assertNull(repo.findDuplicate("https://cdn.example.com/a.mp4", "720p"))
        assertNull(repo.findDuplicate("https://cdn.example.com/b.mp4", "direct"))
    }

    @Test
    fun `entity and model round trip preserves state and error`() = runBlocking {
        val dao = FakeDao()
        val repo = DownloadRepository(dao)
        val id = repo.insert(entity(state = DownloadState.FAILED))
        dao.setState(id, DownloadState.FAILED.name, "network")
        val item = repo.get(id)!!
        assertEquals(DownloadState.FAILED, item.state)
        assertEquals(AppError.Network, item.error)
    }

    @Test
    fun `recovery marks interrupted items failed but keeps paused`() = runBlocking {
        val dao = FakeDao()
        val repo = DownloadRepository(dao)
        val downloading = repo.insert(entity(state = DownloadState.DOWNLOADING))
        val paused = repo.insert(entity(url = "https://cdn.example.com/b.mp4", state = DownloadState.PAUSED))

        repo.recoverInterrupted()

        assertEquals(DownloadState.FAILED, repo.get(downloading)!!.state)
        assertEquals(AppError.Interrupted, repo.get(downloading)!!.error)
        assertEquals(DownloadState.PAUSED, repo.get(paused)!!.state)
    }

    @Test
    fun `progress is null when total unknown`() = runBlocking {
        val dao = FakeDao()
        val repo = DownloadRepository(dao)
        val id = repo.insert(entity().copy(totalBytes = null))
        assertNull(repo.get(id)!!.progress)
    }
}
