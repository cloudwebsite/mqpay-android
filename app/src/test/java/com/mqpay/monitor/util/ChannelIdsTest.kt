package com.mqpay.monitor.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelIdsTest {
    @Test
    fun normalize_aliases() {
        assertEquals(ChannelIds.WECHAT, ChannelIds.normalize("wx"))
        assertEquals(ChannelIds.WECHAT, ChannelIds.normalize("1"))
        assertEquals(ChannelIds.ALIPAY, ChannelIds.normalize("zfb"))
        assertEquals(ChannelIds.ALIPAY, ChannelIds.normalize("2"))
        assertEquals(ChannelIds.DCEP, ChannelIds.normalize("rmb"))
        assertEquals(ChannelIds.DCEP, ChannelIds.normalize("rmbpay"))
        assertEquals(ChannelIds.DCEP, ChannelIds.normalize("4"))
        assertNull(ChannelIds.normalize("qq"))
    }

    @Test
    fun legacyType_roundTrip() {
        assertEquals(4, ChannelIds.toLegacyType(ChannelIds.DCEP))
        assertEquals(ChannelIds.DCEP, ChannelIds.fromLegacyType(4))
        assertEquals("数字人民币", ChannelIds.label("dcep"))
        assertTrue(ChannelIds.isSupported("dcep"))
    }
}
