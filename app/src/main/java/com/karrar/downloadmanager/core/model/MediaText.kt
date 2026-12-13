package com.karrar.downloadmanager.core.model

/**
 * Media titles arrive from web pages, so they often carry HTML entities —
 * Instagram/Threads hand back names such as `&#x424;&#x43e;…` which used to be
 * stored and shown verbatim as the file name. Decoding keeps the original script
 * (Cyrillic, Arabic, CJK) instead of a wall of numeric codes.
 */
object MediaText {

    /** Named entities that actually show up in titles; numeric ones are general. */
    private val NAMED = mapOf(
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "nbsp" to " ",
        "ndash" to "–",
        "mdash" to "—",
        "hellip" to "…",
        "rsquo" to "’",
        "lsquo" to "‘",
        "ldquo" to "“",
        "rdquo" to "”",
        "middot" to "·",
        "bull" to "•",
    )

    private val ENTITY = Regex("&(#[xX][0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);")

    fun decode(text: String): String {
        if (text.indexOf('&') < 0) return text
        return ENTITY.replace(text) { match ->
            val body = match.groupValues[1]
            when {
                body.startsWith("#x", true) || body.startsWith("#X", true) ->
                    codepoint(body.substring(2).toIntOrNull(16)) ?: match.value
                body.startsWith("#") ->
                    codepoint(body.substring(1).toIntOrNull()) ?: match.value
                else -> NAMED[body.lowercase()] ?: match.value
            }
        }.trim()
    }

    private fun codepoint(value: Int?): String? {
        if (value == null || value <= 0 || value > 0x10FFFF) return null
        return runCatching { String(Character.toChars(value)) }.getOrNull()
    }

    /**
     * A display-safe title: entities decoded, whitespace collapsed, and an empty
     * result replaced with [fallback] so the UI never shows a blank card.
     */
    fun title(raw: String?, fallback: String): String {
        val decoded = decode(raw.orEmpty())
            .replace(Regex("\\s+"), " ")
            .trim()
        return decoded.ifBlank { fallback }
    }
}
