package com.karrar.downloadmanager.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Persists the public per-format request headers a CDN required when the
 * download was queued. Without this, a retry after process death silently lost
 * the headers (the item lived only in memory) and the transfer failed or, worse,
 * produced a file the CDN served as an error/placeholder.
 *
 * Never contains cookies, authorization or credentials: those are filtered out
 * before a header ever reaches a download request.
 */
object HeaderCodec {
    const val MAX_HEADERS = 24
    private const val MAX_NAME = 64
    private const val MAX_VALUE = 2048
    private const val MAX_PAYLOAD = 16 * 1024

    /**
     * Names that can never be persisted or replayed: session credentials and
     * cookies are attached at request time, never written to disk.
     */
    private val BLOCKED_HEADERS = setOf(
        "cookie",
        "set-cookie",
        "authorization",
        "proxy-authorization",
    )

    fun encode(headers: Map<String, String>): String? {
        if (headers.isEmpty()) return null
        val payload = JsonObject(
            buildMap {
                headers.entries.take(MAX_HEADERS).forEach { (name, value) ->
                    if (name.isBlank() || name.length > MAX_NAME || value.length > MAX_VALUE) return@forEach
                    if (name.lowercase(java.util.Locale.US) in BLOCKED_HEADERS) return@forEach
                    put(name, JsonPrimitive(value))
                }
            },
        )
        val text = payload.toString()
        return text.takeIf { it.length <= MAX_PAYLOAD && it != "{}" }
    }

    fun decode(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val json = Json.parseToJsonElement(raw).jsonObject
            buildMap {
                json.entries.forEach { (name, element) ->
                    val value = runCatching { element.jsonPrimitive.contentOrNull }.getOrNull().orEmpty()
                    if (name.isNotBlank() && value.isNotBlank() &&
                        name.lowercase(java.util.Locale.US) !in BLOCKED_HEADERS
                    ) put(name, value)
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }
}
