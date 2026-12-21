package com.karrar.downloadmanager.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.model.AppError

@Composable
fun errorLabel(error: AppError?): String = when (error) {
    null -> stringResource(R.string.error_unknown)
    AppError.Network -> stringResource(R.string.error_network)
    AppError.UnsupportedScheme -> stringResource(R.string.error_unsupported_scheme)
    AppError.InvalidHost -> stringResource(R.string.error_invalid_host)
    AppError.BlockedHost -> stringResource(R.string.error_blocked_host)
    AppError.PlatformUnavailable -> stringResource(R.string.error_platform_unavailable)
    AppError.DirectOnly -> stringResource(R.string.error_direct_only)
    is AppError.Http -> if (error.code == 401 || error.code == 403) {
        stringResource(R.string.error_http_login_hint, error.code)
    } else {
        stringResource(R.string.error_http, error.code)
    }
    AppError.Timeout -> stringResource(R.string.error_timeout)
    AppError.FileError -> stringResource(R.string.error_file)
    AppError.LowStorage -> stringResource(R.string.error_low_storage)
    is AppError.Duplicate -> error.label?.takeIf { it.isNotBlank() }
        ?.let { stringResource(R.string.error_duplicate_format, it) }
        ?: stringResource(R.string.error_duplicate)
    AppError.Oversize -> stringResource(R.string.error_oversize)
    AppError.Interrupted -> stringResource(R.string.state_failed)
    AppError.Unknown -> stringResource(R.string.error_unknown)
    AppError.WifiRequired -> stringResource(R.string.error_wifi_required)
    is AppError.Engine -> error.reason.ifBlank { stringResource(R.string.error_engine) }
    is AppError.Message -> error.text
}
