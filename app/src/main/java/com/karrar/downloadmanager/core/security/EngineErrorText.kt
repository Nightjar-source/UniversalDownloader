package com.karrar.downloadmanager.core.security

/**
 * Converts raw extractor/process output into a short, non-sensitive line that
 * is safe to show in the UI.
 *
 * The engine writes ANSI escapes and full URLs with signed query parameters on
 * failure; neither belongs on screen, and signed URLs must never be persisted.
 *
 * Two details matter for a native engine:
 *  - A failure is often wrapped (`failed to initialize` -> real cause), so the
 *    cause chain is appended instead of hiding the reason.
 *  - Minified/obfuscated runtimes can report a bare token as the message (for
 *    example `no0`, the name of a missing class). A three-character string on
 *    its own told the user nothing, so the throwable type is prefixed.
 */
object EngineErrorText {
    private val ANSI = Regex("\u001B\\[[0-9;]*[A-Za-z]")
    private val URL = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
    private const val MAX_LENGTH = 400

    /** A bare identifier/code without any explanatory word around it. */
    private val OPAQUE_TOKEN = Regex("^[A-Za-z0-9_.:/-]{1,12}$")

    private val INFORMATIVE = listOf("error", "exception", "failed", "failure", "unable", "moov")

    fun sanitize(throwable: Throwable?, fallback: String = ""): String {
        if (throwable == null) return fallback

        val primary = firstLine(throwable.message)?.let { line ->
            if (OPAQUE_TOKEN.matches(line)) {
                "${typeName(throwable)}: $line"
            } else {
                line
            }
        } ?: return fallback

        val causes = generateSequence(throwable.cause) { it.cause }
            .take(3)
            .mapNotNull { cause ->
                firstLine(cause.message)?.let { "${typeName(cause)}: $it" }
            }
            .filter { it != primary }
            .toList()

        val cleaned = (listOf(primary) + causes)
            .joinToString(" | ")
            .let { URL.replace(it, "<url>") }
            .replace(Regex("\\s+"), " ")
            .trim()

        return when {
            cleaned.isEmpty() -> fallback
            cleaned.length <= MAX_LENGTH -> cleaned
            else -> cleaned.take(MAX_LENGTH - 1).trimEnd() + "…"
        }
    }

    /** The failure line, not the banner/progress output that usually precedes it. */
    private fun firstLine(message: String?): String? {
        val lines = message.orEmpty()
            .lineSequence()
            .map { ANSI.replace(it, "").trim() }
            .filter { it.isNotEmpty() }
            .toList()
        return lines.firstOrNull { line -> INFORMATIVE.any { line.contains(it, ignoreCase = true) } }
            ?: lines.firstOrNull()
    }

    private fun typeName(throwable: Throwable): String =
        throwable.javaClass.simpleName.ifBlank { throwable.javaClass.name }
}
