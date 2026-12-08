package com.karrar.downloadmanager.core.storage

import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.BaseColumns
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.annotation.RequiresApi
import androidx.annotation.VisibleForTesting
import java.io.File

/** Outcome of removing app-private, public `File`, `file://`, or owned `content://` media. */
sealed interface DeletionResult {
    /** The physical file or provider row was removed. */
    data object Deleted : DeletionResult

    /** The file or provider row is proven absent. */
    data object AlreadyGone : DeletionResult

    /** Android needs the user to approve removing this provider item. */
    data class PermissionRequired(val intentSender: IntentSender) : DeletionResult

    /** Deletion failed or could not be proven; callers must keep their app-library record. */
    data class Failed(val reason: String) : DeletionResult
}

/** Physical state of a path; [UNKNOWN] means absence could not be proven. */
internal enum class FileExistence { PRESENT, MISSING, UNKNOWN }

object MediaDeletion {

    fun delete(context: Context, rawPath: String?): DeletionResult =
        delete(context, rawPath, ::systemFileExistence)

    @VisibleForTesting
    internal fun delete(
        context: Context,
        rawPath: String?,
        existence: (File) -> FileExistence,
    ): DeletionResult {
        if (rawPath.isNullOrBlank()) return DeletionResult.Failed("no physical file path")
        return try {
            when {
                rawPath.startsWith("content://", ignoreCase = true) ->
                    deleteContent(context, Uri.parse(rawPath))
                rawPath.startsWith("file://", ignoreCase = true) ||
                    rawPath.startsWith("file:", ignoreCase = true) ->
                    deleteFile(File(java.net.URI(rawPath)), existence)
                else -> deleteFile(File(rawPath), existence)
            }
        } catch (_: SecurityException) {
            DeletionResult.Failed("permission denied")
        } catch (e: Exception) {
            DeletionResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun deleteFile(file: File, existence: (File) -> FileExistence): DeletionResult =
        when (existence(file)) {
            FileExistence.MISSING -> DeletionResult.AlreadyGone
            FileExistence.UNKNOWN -> DeletionResult.Failed("cannot prove whether the file exists")
            FileExistence.PRESENT -> {
                val deleted = try {
                    file.delete()
                } catch (_: SecurityException) {
                    return DeletionResult.Failed("permission denied")
                }
                if (deleted) return DeletionResult.Deleted
                when (existence(file)) {
                    // A failed delete followed by proven absence still means the file is gone.
                    FileExistence.MISSING -> DeletionResult.Deleted
                    FileExistence.UNKNOWN -> DeletionResult.Failed("cannot prove whether the file exists")
                    FileExistence.PRESENT -> DeletionResult.Failed("file could not be deleted")
                }
            }
        }

    /**
     * Proves absence with `stat` instead of [File.exists], which also returns false for permission
     * errors and other I/O failures. Only `ENOENT` / `ENOTDIR` are treated as "already gone".
     */
    private fun systemFileExistence(file: File): FileExistence = try {
        Os.stat(file.absolutePath)
        FileExistence.PRESENT
    } catch (e: ErrnoException) {
        if (e.errno == OsConstants.ENOENT || e.errno == OsConstants.ENOTDIR) {
            FileExistence.MISSING
        } else {
            FileExistence.UNKNOWN
        }
    } catch (_: Exception) {
        FileExistence.UNKNOWN
    }

    private fun deleteContent(context: Context, uri: Uri): DeletionResult {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return deleteContentQ(context, uri)
        return deleteContentLegacy(context, uri)
    }

    private fun deleteContentLegacy(context: Context, uri: Uri): DeletionResult {
        if (!contentUriExists(context, uri)) return DeletionResult.AlreadyGone
        val removed = try {
            context.contentResolver.delete(uri, null, null)
        } catch (_: SecurityException) {
            return DeletionResult.Failed("permission denied")
        } catch (e: Exception) {
            return DeletionResult.Failed(e.message ?: e.javaClass.simpleName)
        }
        return when {
            removed > 0 -> DeletionResult.Deleted
            !contentUriExists(context, uri) -> DeletionResult.Deleted
            else -> DeletionResult.Failed("provider did not delete item")
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun deleteContentQ(context: Context, uri: Uri): DeletionResult {
        if (!contentUriExists(context, uri)) return DeletionResult.AlreadyGone
        val removed = try {
            context.contentResolver.delete(uri, null, null)
        } catch (e: android.app.RecoverableSecurityException) {
            return DeletionResult.PermissionRequired(e.userAction.actionIntent.intentSender)
        } catch (_: SecurityException) {
            return DeletionResult.Failed("permission denied")
        } catch (e: Exception) {
            return DeletionResult.Failed(e.message ?: e.javaClass.simpleName)
        }
        return when {
            removed > 0 -> DeletionResult.Deleted
            !contentUriExists(context, uri) -> DeletionResult.Deleted
            else -> DeletionResult.Failed("provider did not delete item")
        }
    }

    private fun contentUriExists(context: Context, uri: Uri): Boolean = try {
        context.contentResolver.query(
            uri,
            arrayOf(BaseColumns._ID),
            null,
            null,
            null,
        )?.use { it.moveToFirst() } ?: true
    } catch (_: SecurityException) {
        // We cannot prove it is gone; attempt deletion and let Android report permission needs.
        true
    } catch (_: Exception) {
        true
    }
}
