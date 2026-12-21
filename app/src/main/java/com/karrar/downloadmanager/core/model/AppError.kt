package com.karrar.downloadmanager.core.model

/** Typed, UI-safe errors. Messages never contain URLs with signed parameters. */
sealed interface AppError {
    data object Network : AppError
    data object UnsupportedScheme : AppError
    data object InvalidHost : AppError
    data object BlockedHost : AppError
    data object PlatformUnavailable : AppError
    data object DirectOnly : AppError
    data class Http(val code: Int) : AppError
    data object Timeout : AppError
    data object FileError : AppError
    data object LowStorage : AppError
    /** [label] names the format that already exists (e.g. 720p, JPG) when known. */
    data class Duplicate(val label: String? = null) : AppError
    data object Oversize : AppError
    data object Interrupted : AppError
    data object Unknown : AppError

    /** Wi-Fi-only is enabled in settings but the device is on mobile data. */
    data object WifiRequired : AppError

    /**
     * The extraction engine ran but failed. [reason] is a sanitized, non-sensitive
     * one-line excerpt of the engine's own output (no URLs, no credentials).
     */
    data class Engine(val reason: String) : AppError

    /** A generic, non-sensitive message used only when a server supplies no status code. */
    data class Message(val text: String) : AppError
}

/**
 * Whether a failure most likely means the source wants a signed-in session:
 * 401 is definitive, 403 is often login/anti-bot protection, and the
 * "web page instead of media" engine message names sign-in in both locales.
 */
fun AppError.mayRequireLogin(): Boolean = when (this) {
    is AppError.Http -> code == 401 || code == 403
    is AppError.Engine -> {
        val lower = reason.lowercase(java.util.Locale.ROOT)
        "تسجيل الدخول" in reason ||
            "sign-in" in lower ||
            "sign in" in lower ||
            "login" in lower
    }
    else -> false
}

sealed class Outcome<out T> {
    data class Success<out T>(val value: T) : Outcome<T>()
    data class Failure(val error: AppError) : Outcome<Nothing>()

    val isSuccess: Boolean get() = this is Success
    val isFailure: Boolean get() = this is Failure

    fun getOrNull(): T? = when (this) {
        is Success -> value
        is Failure -> null
    }

    inline fun onSuccess(action: (T) -> Unit): Outcome<T> {
        if (this is Success) action(value)
        return this
    }

    inline fun onFailure(action: (AppError) -> Unit): Outcome<T> {
        if (this is Failure) action(error)
        return this
    }
}

inline fun <T> safeCall(block: () -> T): Outcome<T> = try {
    Outcome.Success(block())
} catch (e: AppErrorException) {
    Outcome.Failure(e.error)
} catch (e: java.net.SocketTimeoutException) {
    Outcome.Failure(AppError.Timeout)
} catch (e: java.io.IOException) {
    Outcome.Failure(AppError.Network)
} catch (e: Exception) {
    Outcome.Failure(AppError.Unknown)
}

class AppErrorException(val error: AppError) : Exception(error.toString())
