package com.mqpay.monitor.util

import com.mqpay.monitor.match.AppMatchRules
import com.mqpay.monitor.match.MatchRulesStore
import com.mqpay.monitor.match.MatchTemplate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 按规则解析收款通知。规则来源：[MatchRulesStore]（云端优先，否则 App 内置）。
 *
 * 流程：忽略（强入账句式可覆盖）→ 模板（或兼容 match_keywords）→ 清洗 → 取金额。
 */
@Singleton
class PaymentHintParser @Inject constructor(
    private val store: MatchRulesStore,
) {
    fun isWatchPackage(packageName: String): Boolean =
        Engine.isWatchPackage(store.current(), packageName)

    fun shouldCapture(packageName: String, title: String, body: String, ticker: String): Boolean =
        Engine.evaluate(store.current(), packageName, title, body, ticker).matched

    fun channelHint(packageName: String, title: String, body: String): String =
        Engine.channelHint(store.current(), packageName, title, body)

    fun amountHint(title: String, body: String, ticker: String): String? =
        Engine.extractAmount(store.current(), title, body, ticker)

    fun evaluate(packageName: String, title: String, body: String, ticker: String): MatchVerdict =
        Engine.evaluate(store.current(), packageName, title, body, ticker)

    object Engine {
        fun isWatchPackage(rules: AppMatchRules, packageName: String): Boolean =
            rules.watchPackages.values.any { it == packageName }

        fun channelHint(rules: AppMatchRules, packageName: String, title: String, body: String): String {
            for ((channel, pkg) in rules.watchPackages) {
                if (packageName == pkg) return channel
            }
            val blob = "$packageName $title $body"
            return when {
                blob.contains("微信") -> "wechat"
                blob.contains("支付宝") -> "alipay"
                blob.contains("数字人民币") || blob.contains("数字钱包") -> "dcep"
                else -> "other"
            }
        }

        /** 清洗后按顺序取金额原始字符串（不做 >0 判断）。 */
        fun extractAmount(rules: AppMatchRules, title: String, body: String, ticker: String): String? {
            var blob = listOf(title, body, ticker).joinToString(" ")
            for (pat in rules.sanitizePatterns) {
                runCatching { blob = Regex(pat).replace(blob, " ") }
            }
            for (p in rules.amountPatterns) {
                val re = runCatching { Regex(p.regex) }.getOrNull() ?: continue
                val m = re.find(blob) ?: continue
                val g = p.group.coerceAtLeast(1)
                val v = m.groupValues.getOrNull(g)?.trim().orEmpty()
                if (v.isNotEmpty()) return v
            }
            return null
        }

        fun evaluate(
            rules: AppMatchRules,
            packageName: String,
            title: String,
            body: String,
            ticker: String,
        ): MatchVerdict {
            if (!isWatchPackage(rules, packageName)) {
                return MatchVerdict(
                    matched = false,
                    status = MatchVerdict.Status.NO_MATCH,
                    reason = "包名不在监听列表：$packageName",
                )
            }

            val raw = listOf(title, body, ticker).joinToString(" ")
            if (raw.isBlank()) {
                return MatchVerdict(false, MatchVerdict.Status.EMPTY, "标题、正文、ticker 均为空")
            }

            // 正文池：模板 content 与金额 content 用标题+正文+ticker（对齐 vmq）
            val contentBlob = listOf(title, body, ticker).filter { it.isNotBlank() }.joinToString("\n")

            val strongReceive = hasStrongReceivePhrase(raw)
            val ignoreHit = rules.ignoreKeywords.firstOrNull { raw.contains(it) }
            if (ignoreHit != null && !strongReceive) {
                return MatchVerdict(
                    matched = false,
                    status = MatchVerdict.Status.IGNORED,
                    reason = "步骤1：命中忽略词「$ignoreHit」",
                    ignoreHit = ignoreHit,
                )
            }

            val template: MatchTemplate?
            val matchHit: String?
            if (rules.templates.isNotEmpty()) {
                template = rules.templates.firstOrNull { it.matches(packageName, title, contentBlob) }
                if (template == null) {
                    return MatchVerdict(
                        matched = false,
                        status = MatchVerdict.Status.NO_MATCH,
                        reason = "步骤2：未命中任一收款模板（标题须为官方收款通知）",
                    )
                }
                matchHit = template.id
            } else {
                template = null
                matchHit = rules.matchKeywords.firstOrNull { raw.contains(it) }
                if (matchHit == null) {
                    return MatchVerdict(
                        matched = false,
                        status = MatchVerdict.Status.NO_MATCH,
                        reason = "步骤2：未命中任一匹配关键词",
                    )
                }
            }

            val amountSourceTitle: String
            val amountSourceBody: String
            val amountSourceTicker: String
            if (template != null && template.moneyFrom == "title") {
                amountSourceTitle = title
                amountSourceBody = ""
                amountSourceTicker = ""
            } else {
                amountSourceTitle = title
                amountSourceBody = body
                amountSourceTicker = ticker
            }

            val amount = extractAmount(rules, amountSourceTitle, amountSourceBody, amountSourceTicker)
                ?.trim().orEmpty()
            if (amount.isEmpty()) {
                return MatchVerdict(
                    matched = false,
                    status = MatchVerdict.Status.NO_AMOUNT,
                    reason = "步骤4：清洗后未能解析出金额",
                    matchHit = matchHit,
                    templateId = template?.id,
                )
            }
            val amountValue = amount.toBigDecimalOrNull()
            if (amountValue == null) {
                return MatchVerdict(
                    matched = false,
                    status = MatchVerdict.Status.BAD_AMOUNT,
                    reason = "步骤4：金额「$amount」不是有效数字",
                    amountHint = amount,
                    matchHit = matchHit,
                    templateId = template?.id,
                )
            }
            if (amountValue <= java.math.BigDecimal.ZERO) {
                return MatchVerdict(
                    matched = false,
                    status = MatchVerdict.Status.ZERO_AMOUNT,
                    reason = "步骤4：金额 ¥$amount ≤ 0，不作为收款",
                    amountHint = amount,
                    matchHit = matchHit,
                    templateId = template?.id,
                )
            }

            val reason = if (template != null) {
                "匹配成功：模板「${template.id}」，金额 ¥$amount"
            } else {
                "匹配成功：关键词「$matchHit」，金额 ¥$amount"
            }
            return MatchVerdict(
                matched = true,
                status = MatchVerdict.Status.MATCHED,
                reason = reason,
                amountHint = amount,
                matchHit = matchHit,
                templateId = template?.id,
            )
        }

        fun shouldCapture(
            rules: AppMatchRules,
            packageName: String,
            title: String,
            body: String,
            ticker: String,
        ): Boolean = evaluate(rules, packageName, title, body, ticker).matched

        fun amountHint(rules: AppMatchRules, title: String, body: String, ticker: String): String? =
            extractAmount(rules, title, body, ticker)

        /**
         * 明确入账句式。不含「收款助手」等渠道标题。
         */
        fun hasStrongReceivePhrase(raw: String): Boolean =
            STRONG_RECEIVE_PHRASES.any { raw.contains(it) }

        /** 服务端同源：标题是否命中该渠道任一模板的标题约束。 */
        fun titleAllowedForChannel(rules: AppMatchRules, channel: String, title: String): Boolean {
            val ch = channel.trim().lowercase()
            val list = rules.templates.filter { it.channel == ch }
            if (list.isEmpty()) return true
            val t = title.trim()
            if (t.isEmpty()) return true // 过渡期：旧 App 无 title
            return list.any { it.titleMatches(t) }
        }

        private val STRONG_RECEIVE_PHRASES = listOf(
            "成功收款", "已收款", "收款到账",
            "个人收款码", "二维码收款", "收钱码",
            "向你付款", "付款给你", "扫码向你付款", "通过扫码向你付款",
            "收到一笔",
            "数字钱包", "数字人民币钱包", "数字人民币",
        )
    }

    object Packages {
        const val WECHAT = "com.tencent.mm"
        const val ALIPAY = "com.eg.android.AlipayGphone"
        const val DCEP = "cn.gov.pbc.dcep"
    }

    companion object {
        fun shouldCapture(packageName: String, title: String, body: String, ticker: String): Boolean =
            Engine.shouldCapture(AppMatchRules.DEFAULT, packageName, title, body, ticker)

        fun amountHint(title: String, body: String, ticker: String): String? =
            Engine.amountHint(AppMatchRules.DEFAULT, title, body, ticker)

        fun evaluate(packageName: String, title: String, body: String, ticker: String): MatchVerdict =
            Engine.evaluate(AppMatchRules.DEFAULT, packageName, title, body, ticker)
    }
}
