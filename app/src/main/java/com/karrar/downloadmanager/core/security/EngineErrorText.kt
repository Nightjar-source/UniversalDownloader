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
    private val MAX_LENGTH = 180

    fun sanitize(throwable: Throwable?, fallback: String = ""): String {
        val raw = throwable?.message ?: return fallback
        val line = raw.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?: return fallback
        val cleaned = URL.replace(ANSI.replace(line, ""), "<url>")
            .replace(Regex("\\s+"), " ")
            .trim()
        return when {
            cleaned.isEmpty() -> fallback
            cleaned.length <= MAX_LENGTH -> cleaned
            else -> cleaned.take(MAX_LENGTH - 1).trimEnd() + "…"
        }
    }
}
