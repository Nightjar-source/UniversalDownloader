package com.karrar.downloadmanager.core.model

/** Stable error codes for persistence. Never stores raw exception messages or URLs. */
object ErrorCodec {
    fun encode(error: AppError?): String? = when (error) {
        null -> null
        AppError.Network -> "network"
        AppError.UnsupportedScheme -> "unsupported_scheme"
        AppError.InvalidHost -> "invalid_host"
        AppError.BlockedHost -> "blocked_host"
        AppError.PlatformUnavailable -> "platform_unavailable"
        AppError.DirectOnly -> "direct_only"
        is AppError.Http -> "http:${error.code}"
        AppError.Timeout -> "timeout"
        AppError.FileError -> "file"
        AppError.LowStorage -> "low_storage"
        is AppError.Duplicate -> "duplicate"
        AppError.Oversize -> "oversize"
        AppError.Interrupted -> "interrupted"
        AppError.Unknown -> "unknown"
        AppError.WifiRequired -> "wifi_required"
        is AppError.Engine -> "engine"
        is AppError.Message -> "message"
    }

    fun decode(code: String?): AppError? {
        if (code == null) return null
        return when (code) {
            "network" -> AppError.Network
            "unsupported_scheme" -> AppError.UnsupportedScheme
            "invalid_host" -> AppError.InvalidHost
            "blocked_host" -> AppError.BlockedHost
            "platform_unavailable" -> AppError.PlatformUnavailable
            "direct_only" -> AppError.DirectOnly
            "timeout" -> AppError.Timeout
            "file" -> AppError.FileError
            "low_storage" -> AppError.LowStorage
            "duplicate" -> AppError.Duplicate()
            "oversize" -> AppError.Oversize
            "interrupted" -> AppError.Interrupted
            "wifi_required" -> AppError.WifiRequired
            // The engine output is intentionally not persisted: only the category is.
            "engine" -> AppError.Engine("")
            "unknown", "message" -> AppError.Unknown
            else -> if (code.startsWith("http:")) {
                AppError.Http(code.removePrefix("http:").toIntOrNull() ?: 0)
            } else AppError.Unknown
        }
    }
}
