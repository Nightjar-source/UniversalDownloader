package com.karrar.downloadmanager

import com.karrar.downloadmanager.platform.adapters.DouyinUrls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DouyinUrlsTest {

    @Test
    fun `canonical and short hosts are recognised`() {
        assertTrue(DouyinUrls.isDouyin("www.douyin.com"))
        assertTrue(DouyinUrls.isDouyin("douyin.com"))
        assertTrue(DouyinUrls.isDouyin("v.douyin.com"))
        assertTrue(DouyinUrls.isDouyin("www.iesdouyin.com"))
        assertFalse(DouyinUrls.isDouyin("tiktok.com"))
        assertFalse(DouyinUrls.isDouyin("notdouyin.com"))
    }

    @Test
    fun `video id is read from both page forms`() {
        assertEquals(
            "7596273147645611310",
            DouyinUrls.videoId("https://www.douyin.com/video/7596273147645611310"),
        )
        assertEquals(
            "7596273147645611310",
            DouyinUrls.videoId(
                "https://www.douyin.com/jingxuan?modal_id=7596273147645611310&source=share"
            ),
        )
    }

    @Test
    fun `short links carry no id until resolved`() {
        assertNull(DouyinUrls.videoId("https://v.douyin.com/iAbCdEf/"))
    }

    @Test
    fun `share page uses the iesdouyin host`() {
        assertEquals(
            "https://www.iesdouyin.com/share/video/123456789/",
            DouyinUrls.sharePage("123456789"),
        )
    }
}
