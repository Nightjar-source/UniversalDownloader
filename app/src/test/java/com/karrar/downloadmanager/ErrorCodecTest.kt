package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.ErrorCodec
import org.junit.Assert.assertEquals
import org.junit.Test

class ErrorCodecTest {
    @Test
    fun `round trips all stable codes`() {
        val errors = listOf(
            AppError.Network, AppError.UnsupportedScheme, AppError.InvalidHost,
            AppError.BlockedHost, AppError.PlatformUnavailable, AppError.DirectOnly,
            AppError.Http(403), AppError.Timeout, AppError.FileError, AppError.LowStorage,
            AppError.Duplicate(), AppError.Oversize, AppError.Interrupted, AppError.Unknown,
            AppError.WifiRequired,
        )
        errors.forEach { assertEquals(it, ErrorCodec.decode(ErrorCodec.encode(it))) }
    }

    @Test
    fun `null round trips`() {
        assertEquals(null, ErrorCodec.encode(null))
        assertEquals(null, ErrorCodec.decode(null))
    }

    @Test
    fun `malformed code is unknown`() {
        assertEquals(AppError.Unknown, ErrorCodec.decode("nonsense"))
    }

    @Test
    fun `engine output is never persisted`() {
        assertEquals("engine", ErrorCodec.encode(AppError.Engine("secret https://x.test/?token=1")))
        assertEquals(AppError.Engine(""), ErrorCodec.decode("engine"))
    }
}
