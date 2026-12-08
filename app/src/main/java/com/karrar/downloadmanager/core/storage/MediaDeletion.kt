package com.karrar.downloadmanager.core.storage

import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.BaseColumns
import androidx.annotation.RequiresApi
import java.io.File

/** Outcome of removing app-private, public `File`, `file://`, or owned `content://` media. */
sealed interface DeletionResult {
    /** The physical file or provider row was removed. */
    data object Deleted : DeletionResult

    /** The file or provider row is already absent. */
    data object AlreadyGone : DeletionResult

    /** Android needs the user to approve removing this provider item. */
    data class PermissionRequired(val intentSender: IntentSender) : DeletionResult

    /** Deletion failed; callers must keep their app-library record. */
    data class Failed(val reason: String) : DeletionResult
}

object MediaDeletion {

    fun delete(context: Context, rawPath: String?): DeletionResult {
        if (rawPath.isNullOrBlank()) return DeletionResult.AlreadyGone
        return try {
            when {
                rawPath.startsWith("content://", ignoreCase = true) -> deleteContent(context, Uri.parse(rawPath))
                rawPath.startsWith("file://", ignoreCase = true) ||
                    rawPath.startsWith("file:", ignoreCase = true) -> {
                    val file = Uri.parse(rawPath).path?.let(::File)
                        ?: return DeletionResult.Failed("invalid file URI")
                    deleteFile(file)
                }
                else -> deleteFile(File(rawPath))
            }
        } catch (_: SecurityException) {
            DeletionResult.Failed("permission denied")
        } catch (e: Exception) {
            DeletionResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun deleteFile(file: File): DeletionResult {
        if (!file.exists()) return DeletionResult.AlreadyGone
        if (file.delete()) return DeletionResult.Deleted
        if (!file.exists()) return DeletionResult.AlreadyGone
        return DeletionResult.Failed("file could not be deleted")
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
