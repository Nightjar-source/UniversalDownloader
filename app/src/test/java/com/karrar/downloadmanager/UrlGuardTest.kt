package com.karrar.downloadmanager

import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.AppErrorException
import com.karrar.downloadmanager.core.security.UrlGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.InetAddress

class UrlGuardTest {

    @Test
    fun `accepts valid https URL`() {
        val url = UrlGuard.validate("https://example.com/video.mp4")
        assertEquals("example.com", url.host)
        assertEquals("https", url.scheme)
    }

    @Test
    fun `accepts bare host by assuming https`() {
        val url = UrlGuard.validate("example.com/a.mp4")
        assertEquals("https", url.scheme)
    }

    @Test
    fun `rejects non http schemes`() {
        assertError("file:///etc/passwd", AppError.UnsupportedScheme)
        assertError("ftp://example.com/a.mp4", AppError.UnsupportedScheme)
    }

    @Test
    fun `rejects credentials in URL`() {
        assertError("https://user:pass@example.com/a.mp4", AppError.UnsupportedScheme)
    }

    @Test
    fun `rejects localhost and private suffixes`() {
        assertError("https://localhost/a.mp4", AppError.BlockedHost)
        assertError("https://router.local/a.mp4", AppError.BlockedHost)
        assertError("https://x.internal/a.mp4", AppError.BlockedHost)
    }

    @Test
    fun `rejects private and loopback IP literals`() {
        assertError("https://127.0.0.1/a.mp4", AppError.BlockedHost)
        assertError("https://10.0.0.5/a.mp4", AppError.BlockedHost)
        assertError("https://192.168.1.1/a.mp4", AppError.BlockedHost)
        assertError("https://169.254.169.254/latest/meta-data", AppError.BlockedHost)
        assertError("https://[::1]/a.mp4", AppError.BlockedHost)
        assertError("https://[fc00::1]/a.mp4", AppError.BlockedHost)
    }

    @Test
    fun `allows public IP literal`() {
        assertNotNull(UrlGuard.validate("https://1.1.1.1/video.mp4"))
    }

    @Test
    fun `validateOrNull never throws`() {
        assertNull(UrlGuard.validateOrNull("not a url ://"))
        assertNull(UrlGuard.validateOrNull(""))
    }

    @Test
    fun `safe dns rejects private addresses`() {
        assert(UrlGuard.isUnsafeAddress(InetAddress.getByName("127.0.0.1")))
        assert(UrlGuard.isUnsafeAddress(InetAddress.getByName("10.1.2.3")))
        assert(!UrlGuard.isUnsafeAddress(InetAddress.getByName("1.1.1.1")))
    }

    private fun assertError(input: String, expected: AppError) {
        val actual = try {
            UrlGuard.validate(input)
            null
        } catch (e: AppErrorException) {
            e.error
        }
        assertEquals(expected, actual)
    }
}
