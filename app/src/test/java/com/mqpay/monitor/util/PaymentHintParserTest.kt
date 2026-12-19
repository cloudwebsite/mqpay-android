package com.mqpay.monitor.util

import com.mqpay.monitor.match.AppMatchRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentHintParserTest {

    @Test
    fun evaluateMatchedWechat() {
        val v = PaymentHintParser.evaluate(
            PaymentHintParser.Packages.WECHAT,
            "微信收款助手",
            "个人收款码到账¥2.00",
            "",
        )
        assertTrue(v.matched)
        assertEquals(MatchVerdict.Status.MATCHED, v.status)
        assertEquals("2.00", v.amountHint)
    }

    @Test
    fun evaluateIgnoresOutboundPayment() {
        val v = PaymentHintParser.evaluate(
            PaymentHintParser.Packages.WECHAT,
            "微信支付",
            "你已支付10.00元给商户",
            "",
        )
        assertFalse(v.matched)
        assertEquals(MatchVerdict.Status.IGNORED, v.status)
    }

    @Test
    fun evaluateExplainsIgnoreAndNoAmount() {
        val ignored = PaymentHintParser.evaluate(
            PaymentHintParser.Packages.WECHAT,
            "微信收款助手",
            "昨日收款3笔，总计0.30元",
            "",
        )
        assertFalse(ignored.matched)
        assertEquals(MatchVerdict.Status.IGNORED, ignored.status)

        val chat = PaymentHintParser.evaluate(
            PaymentHintParser.Packages.WECHAT,
            "张三",
            "晚上一起吃饭吗",
            "",
        )
        assertFalse(chat.matched)
        assertEquals(MatchVerdict.Status.NO_MATCH, chat.status)
    }

    @Test
    fun ignoreWechatYesterdaySummary() {
        val title = "微信收款助手"
        val body = "[20条]微信收款助手: 昨日收款3笔，总计0.30元 金额: ¥0.30 时间: 今天 12:10:43"
        assertFalse(
            PaymentHintParser.shouldCapture(PaymentHintParser.Packages.WECHAT, title, body, ""),
        )
    }

    @Test
    fun ignoreAlipayZeroYuanPromo() {
        val title = "支付宝"
        val body = "碰一下收钱码，今日0元领 限量发放，领完恢复原价！收钱安全有保障 金额: ¥0 时间: 今天 21:29:27"
        assertFalse(
            PaymentHintParser.shouldCapture(PaymentHintParser.Packages.ALIPAY, title, body, ""),
        )
    }

    @Test
    fun captureWechatIncoming() {
        assertTrue(
            PaymentHintParser.shouldCapture(
                PaymentHintParser.Packages.WECHAT,
                "微信收款助手",
                "个人收款码到账¥2.00",
                "",
            ),
        )
        assertEquals(
            "2.00",
            PaymentHintParser.amountHint("微信收款助手", "个人收款码到账¥2.00", ""),
        )
    }

    @Test
    fun preferWechatAmountEndingWithYuan() {
        // 文案里可能混有其它数字，优先解析「xx元」
        assertEquals(
            "10.50",
            PaymentHintParser.amountHint(
                "微信支付",
                "收款成功，订单号20241117001，到账10.50元，备注123456",
                "",
            ),
        )
        assertEquals(
            "3",
            PaymentHintParser.amountHint("微信收款助手", "成功收款3元", ""),
        )
    }

    @Test
    fun captureAlipayIncoming() {
        assertTrue(
            PaymentHintParser.shouldCapture(
                PaymentHintParser.Packages.ALIPAY,
                "你已成功收款18.5元",
                "已转入余额",
                "",
            ),
        )
        assertEquals(
            "18.5",
            PaymentHintParser.amountHint("你已成功收款18.5元", "已转入余额", ""),
        )
    }

    @Test
    fun captureAlipayDianyuantong() {
        val v = PaymentHintParser.evaluate(
            PaymentHintParser.Packages.ALIPAY,
            "店员通",
            "支付宝成功收款100.00元，点击查看。",
            "支支付宝刚刚",
        )
        assertTrue(v.matched)
        assertEquals(MatchVerdict.Status.MATCHED, v.status)
        assertEquals("100.00", v.amountHint)
        assertEquals("alipay_dianyuantong", v.templateId)
    }

    @Test
    fun rejectFriendChatSpoofAsPayment() {
        // 聊天标题 + 伪造收款正文：模板要求官方标题，不得入账
        val v = PaymentHintParser.evaluate(
            PaymentHintParser.Packages.WECHAT,
            "张三",
            "成功收款0.80元",
            "",
        )
        assertFalse(v.matched)
        assertEquals(MatchVerdict.Status.NO_MATCH, v.status)
    }

    @Test
    fun ignoreOtherApps() {
        assertFalse(
            PaymentHintParser.shouldCapture(
                "com.android.systemui",
                "收款",
                "到账¥1.00",
                "",
            ),
        )
    }

    @Test
    fun ignoreWechatChatNoise() {
        assertFalse(
            PaymentHintParser.shouldCapture(
                PaymentHintParser.Packages.WECHAT,
                "张三",
                "晚上吃饭吗",
                "",
            ),
        )
    }

    @Test
    fun ignoreOutboundPayment() {
        assertFalse(
            PaymentHintParser.shouldCapture(
                PaymentHintParser.Packages.ALIPAY,
                "支付宝",
                "你已支付￥20.00",
                "",
            ),
        )
    }

    @Test
    fun noAmount() {
        assertNull(PaymentHintParser.amountHint("系统", "电量过低", ""))
    }

    @Test
    fun ignoreWechatStackedBadgeAsAmount() {
        // 「[2条]」是汇总角标，不能解析成 2 元
        assertNull(
            PaymentHintParser.amountHint(
                "微信收款助手 [2条]",
                "微信收款助手：经营账户提现到账",
                "",
            ),
        )
        assertFalse(
            PaymentHintParser.shouldCapture(
                PaymentHintParser.Packages.WECHAT,
                "微信收款助手 [2条]",
                "微信收款助手：经营账户提现到账",
                "",
            ),
        )
    }

    @Test
    fun ignoreWithdrawEvenWithYuan() {
        assertFalse(
            PaymentHintParser.shouldCapture(
                PaymentHintParser.Packages.WECHAT,
                "微信收款助手",
                "经营账户提现到账100.00元",
                "",
            ),
        )
        assertFalse(
            PaymentHintParser.shouldCapture(
                PaymentHintParser.Packages.WECHAT,
                "微信收款助手",
                "提现到银行卡成功100.00元",
                "",
            ),
        )
    }

    @Test
    fun ignoreServiceNoise() {
        assertFalse(
            PaymentHintParser.shouldCapture(
                PaymentHintParser.Packages.WECHAT,
                "微信支付",
                "服务通知：你有一笔账单待确认",
                "",
            ),
        )
    }

    @Test
    fun captureAlipayDespitePromoWithdrawTail() {
        // 真收款 + 营销尾巴含「提现」，不得因忽略词误杀
        val v = PaymentHintParser.evaluate(
            PaymentHintParser.Packages.ALIPAY,
            "你已成功收款0.80元.",
            "已转入余额做生意收钱提现免费>>",
            "",
        )
        assertTrue(v.matched)
        assertEquals(MatchVerdict.Status.MATCHED, v.status)
        assertEquals("0.80", v.amountHint)
        assertEquals("alipay_success_title", v.templateId)
        assertEquals("alipay_success_title", v.matchHit)
    }

    @Test
    fun captureAlipayDespiteViewBillTail() {
        // 收款通知常见「查看账单」尾巴；裸「账单」已从忽略词移除，且强词覆盖兜底
        val v = PaymentHintParser.evaluate(
            PaymentHintParser.Packages.ALIPAY,
            "你已成功收款12.00元",
            "已转入余额 查看账单 限时活动进行中",
            "",
        )
        assertTrue(v.matched)
        assertEquals("12.00", v.amountHint)
    }

    @Test
    fun captureWechatDespitePromoActivityTail() {
        assertTrue(
            PaymentHintParser.shouldCapture(
                PaymentHintParser.Packages.WECHAT,
                "微信收款助手",
                "个人收款码到账¥3.50 参与活动赢红包",
                "",
            ),
        )
    }

    @Test
    fun strongReceiveOverridesLegacyBareWithdrawIgnore() {
        // 云端若仍下发旧忽略词「提现」，强收款词也应覆盖，避免误杀
        val legacy = AppMatchRules.DEFAULT.copy(
            ignoreKeywords = AppMatchRules.DEFAULT.ignoreKeywords + "提现",
        )
        val v = PaymentHintParser.Engine.evaluate(
            legacy,
            PaymentHintParser.Packages.ALIPAY,
            "你已成功收款0.80元.",
            "已转入余额做生意收钱提现免费>>",
            "",
        )
        assertTrue(v.matched)
        assertEquals("0.80", v.amountHint)
    }

    @Test
    fun stackedBadgeStillParseRealAmount() {
        assertEquals(
            "0.11",
            PaymentHintParser.amountHint(
                "微信收款助手 [2条]",
                "个人收款码到账¥0.11",
                "",
            ),
        )
    }

    @Test
    fun evaluateMatchedDcep() {
        val v = PaymentHintParser.evaluate(
            PaymentHintParser.Packages.DCEP,
            "收款通知",
            "数字钱包收款到账1.00元",
            "",
        )
        assertTrue(v.matched)
        assertEquals(MatchVerdict.Status.MATCHED, v.status)
        assertEquals("1.00", v.amountHint)
        assertEquals(
            "dcep",
            PaymentHintParser.Engine.channelHint(
                com.mqpay.monitor.match.AppMatchRules.DEFAULT,
                PaymentHintParser.Packages.DCEP,
                "收款通知",
                "数字人民币钱包",
            ),
        )
    }
}
