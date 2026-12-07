package com.karrar.downloadmanager.core.security

/**
 * Converts raw extractor/process output into a short, non-sensitive line that
 * is safe to show in the UI.
 *
 * The engine writes ANSI escapes and full URLs with signed query parameters on
 * failure; neither belongs on screen, and signed URLs must never be persisted.
 */
object EngineErrorText {
    private val ANSI = Regex("\u001B\\[[0-9;]*[A-Za-z]")
    private val URL = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
    private val MAX_LENGTH = 400

    fun sanitize(throwable: Throwable?, fallback: String = ""): String {
        val raw = throwable?.message ?: return fallback
        val lines = raw.lineSequence()
            .map { ANSI.replace(it, "").trim() }
            .filter { it.isNotEmpty() }
            .toList()
        val informative = { line: String ->
            line.contains("error", ignoreCase = true) ||
                line.contains("exception", ignoreCase = true) ||
                line.contains("failed", ignoreCase = true) ||
                line.contains("moov", ignoreCase = true)
        }
        // Show the real failure line even when a noisy first line (progress,
        // banner, etc.) came first, plus up to two follow-up error lines.
        val chosen = lines.firstOrNull(informative) ?: lines.firstOrNull()
            ?: return fallback
        val extra = lines.filter { it != chosen && informative(it) }.take(2)
        val cleaned = (listOf(chosen) + extra).joinToString(" | ")
            .let { URL.replace(it, "<url>") }
            .replace(Regex("\\s+"), " ")
            .trim()
        return when {
            cleaned.isEmpty() -> fallback
            cleaned.length <= MAX_LENGTH -> cleaned
            else -> cleaned.take(MAX_LENGTH - 1).trimEnd() + "…"
        }
    }
}
