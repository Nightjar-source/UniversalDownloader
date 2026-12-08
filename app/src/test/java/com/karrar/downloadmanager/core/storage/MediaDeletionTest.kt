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
    fun `missing plain file is already gone`() {
        val missing = File.createTempFile("missing", ".tmp")
        assertTrue(missing.delete())
        assertEquals(DeletionResult.AlreadyGone, MediaDeletion.delete(context, missing.absolutePath))
    }

    @Test
    fun `existing plain file is deleted`() {
        val file = File.createTempFile("delete", ".tmp")
        file.writeText("payload")
        assertEquals(DeletionResult.Deleted, MediaDeletion.delete(context, file.absolutePath))
        assertFalse(file.exists())
    }

    @Test
    fun `file URI is deleted`() {
        val file = File.createTempFile("delete-uri", ".tmp")
        file.writeText("payload")
        assertEquals(DeletionResult.Deleted, MediaDeletion.delete(context, file.toURI().toString()))
        assertFalse(file.exists())
    }

    @Test
    fun `blank path is safe no-op`() {
        assertEquals(DeletionResult.AlreadyGone, MediaDeletion.delete(context, ""))
        assertEquals(DeletionResult.AlreadyGone, MediaDeletion.delete(context, null))
    }
}
