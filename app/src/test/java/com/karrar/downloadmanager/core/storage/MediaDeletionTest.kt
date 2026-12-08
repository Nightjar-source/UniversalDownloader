package com.karrar.downloadmanager.core.storage

import android.content.ContextWrapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MediaDeletionTest {
    private val context = ContextWrapper(null)

    @Test
    fun `file proven missing is already gone`() {
        val missing = File.createTempFile("missing", ".tmp")
        assertTrue(missing.delete())
        val result = MediaDeletion.delete(context, missing.absolutePath) { FileExistence.MISSING }
        assertEquals(DeletionResult.AlreadyGone, result)
    }

    @Test
    fun `existing plain file is deleted`() {
        val file = File.createTempFile("delete", ".tmp")
        file.writeText("payload")
        val result = MediaDeletion.delete(context, file.absolutePath) { FileExistence.PRESENT }
        assertEquals(DeletionResult.Deleted, result)
        assertFalse(file.exists())
    }

    @Test
    fun `file URI is deleted`() {
        val file = File.createTempFile("delete-uri", ".tmp")
        file.writeText("payload")
        val result = MediaDeletion.delete(context, file.toURI().toString()) { FileExistence.PRESENT }
        assertEquals(DeletionResult.Deleted, result)
        assertFalse(file.exists())
    }

    @Test
    fun `unprovable absence keeps the record`() {
        val path = File("unprovable-${System.nanoTime()}.tmp").absolutePath
        val result = MediaDeletion.delete(context, path) { FileExistence.UNKNOWN }
        assertTrue(result is DeletionResult.Failed)
    }

    @Test
    fun `file that stays present after delete keeps the record`() {
        val path = File("stuck-${System.nanoTime()}.tmp").absolutePath
        val result = MediaDeletion.delete(context, path) { FileExistence.PRESENT }
        assertTrue(result is DeletionResult.Failed)
    }

    @Test
    fun `blank path is never treated as deleted`() {
        assertTrue(MediaDeletion.delete(context, "") is DeletionResult.Failed)
        assertTrue(MediaDeletion.delete(context, null) is DeletionResult.Failed)
        assertTrue(MediaDeletion.delete(context, "   ") is DeletionResult.Failed)
    }
}
