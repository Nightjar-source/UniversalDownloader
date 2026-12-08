package com.karrar.downloadmanager.core.storage

import android.content.Context
import android.net.Uri
import java.io.File

/** Delete app-private files, public `File` paths, `file://`, and owned `content://` media. */
object MediaDeletion {

    fun delete(context: Context, rawPath: String?): Boolean {
        if (rawPath.isNullOrBlank()) return false
        return try {
            when {
                rawPath.startsWith("content://", ignoreCase = true) -> {
                    val uri = Uri.parse(rawPath)
                    context.contentResolver.delete(uri, null, null) > 0
                }
                rawPath.startsWith("file://", ignoreCase = true) -> {
                    val uri = Uri.parse(rawPath)
                    val file = uri.path?.let(::File) ?: return false
                    file.delete()
                }
                else -> File(rawPath).delete()
            }
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }
}
