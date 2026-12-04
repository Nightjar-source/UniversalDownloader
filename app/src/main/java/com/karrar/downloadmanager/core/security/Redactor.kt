package com.karrar.downloadmanager.core.security

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Removes sensitive query parameters before a URL is logged or displayed. */
object Redactor {
    private val SECRET_KEYS = setOf(
        "token", "access_token", "sig", "signature", "expires", "ex",
        "key", "api_key", "apikey", "password", "secret", "auth", "session"
    )

    fun redact(url: String): String {
        val parsed = url.toHttpUrlOrNull() ?: return "<invalid url>"
        val builder = parsed.newBuilder()
        for (name in parsed.queryParameterNames.toList()) {
            if (SECRET_KEYS.any { name.contains(it, ignoreCase = true) }) {
                builder.setQueryParameter(name, "REDACTED")
            }
        }
        return builder.build().toString()
    }
}
