package com.karrar.downloadmanager.core.model

import org.json.JSONObject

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

    fun encode(headers: Map<String, String>): String? {
        if (headers.isEmpty()) return null
        val payload = JSONObject()
        headers.entries.take(MAX_HEADERS).forEach { (name, value) ->
            if (name.isBlank() || name.length > MAX_NAME || value.length > MAX_VALUE) return@forEach
            payload.put(name, value)
        }
        return payload.toString().takeIf { it.length <= MAX_PAYLOAD && it != "{}" }
    }

    fun decode(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val json = JSONObject(raw)
            buildMap {
                json.keys().forEach { name ->
                    val value = json.optString(name, "")
                    if (name.isNotBlank() && value.isNotBlank()) put(name, value)
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }
}
