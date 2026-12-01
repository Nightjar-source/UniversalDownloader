package com.universaldownloader.poc.engine

import java.io.File

/**
 * Extracts the final file path from yt-dlp stdout after a successful run.
 * Pure JVM code so it is unit-testable without Android.
 *
 * Recognised real yt-dlp outputs (in priority order, last match wins):
 *  1. `--print after_move:filepath` → a bare absolute path line
 *     (same "after marker" idea as vargHQ's `after_move:VDL_DONE`).
 *  2. `[Merger] Merging formats into "<path>"`
 *  3. `[download] <path> has already been downloaded`
 *  4. `[download] Destination: <path>`
 *
 * Candidates are then validated against the filesystem: must exist, must not be
 * a `.part` temp file, must be non-empty. Null = nothing trustworthy found.
 */
object YtDlpOutputParser {

    private val merger = Regex("""\[Merger\] Merging formats into "(.+?)"""")
    private const val ALREADY = " has already been downloaded"
    private const val DESTINATION = "[download] Destination: "

    fun extractOutputPath(stdout: String, destinationDir: File): File? {
        val candidates = mutableListOf<String>()
        for (rawLine in stdout.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("/")) {
                candidates += line
                continue
            }
            merger.find(line)?.let { match -> candidates += match.groupValues[1] }
            if (line.startsWith("[download] ") && line.endsWith(ALREADY)) {
                candidates += line.removePrefix("[download] ").removeSuffix(ALREADY)
                continue
            }
            if (line.startsWith(DESTINATION)) {
                candidates += line.removePrefix(DESTINATION)
            }
        }
        val base = try {
            destinationDir.canonicalFile
        } catch (_: Exception) {
            destinationDir.absoluteFile
        }
        // Last candidate first: the final reported path is the authoritative one.
        for (path in candidates.asReversed()) {
            val file = File(path.trim())
            if (!file.isAbsolute) continue
            if (file.name.endsWith(".part")) continue
            if (!file.exists()) continue
            if (file.length() <= 0L) continue
            // Path-hygiene guard: only accept files under the requested directory.
            val canonical = try {
                file.canonicalFile
            } catch (_: Exception) {
                continue
            }
            if (canonical != base && !canonical.path.startsWith(base.path + File.separator)) {
                continue
            }
            return canonical
        }
        return null
    }
}
