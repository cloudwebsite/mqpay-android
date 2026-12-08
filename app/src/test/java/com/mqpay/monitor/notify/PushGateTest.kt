package com.mqpay.monitor.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PushGateTest {
    @Test
    fun ongoingAlwaysBlocks() {
        assertEquals(
            "常驻通知",
            PushGate.reason(
                ongoing = true,
                categoryMessage = false,
                messagingStyle = false,
                templateMatched = true,
            ),
        )
    }

    @Test
    fun wechatAssistantCategoryMessage_passesWhenTemplateMatched() {
        // 真机：微信收款助手 + CATEGORY_MESSAGE 被误拦
        assertNull(
            PushGate.reason(
                ongoing = false,
                categoryMessage = true,
                messagingStyle = false,
                templateMatched = true,
            ),
        )
    }

    @Test
    fun categoryMessage_blocksWhenNotMatched() {
        assertEquals(
            "聊天类通知(CATEGORY_MESSAGE)",
            PushGate.reason(
                ongoing = false,
                categoryMessage = true,
                messagingStyle = false,
                templateMatched = false,
            ),
        )
    }

    @Test
    fun messagingStyle_blocksWhenNotMatched() {
        assertEquals(
            "聊天会话(MessagingStyle)",
            PushGate.reason(
                ongoing = false,
                categoryMessage = false,
                messagingStyle = true,
                templateMatched = false,
            ),
        )
    }

    @Test
    fun messagingStyle_passesWhenTemplateMatched() {
        assertNull(
            PushGate.reason(
                ongoing = false,
                categoryMessage = false,
                messagingStyle = true,
                templateMatched = true,
            ),
        )
    }
}
