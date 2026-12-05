package com.mqpay.monitor.util

import com.mqpay.monitor.match.AppMatchRules
import com.mqpay.monitor.match.MatchRulesStore
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 按规则解析收款通知。规则来源：[MatchRulesStore]（云端优先，否则 App 内置）。
 *
 * 四步：
 * 1. 忽略关键词
 * 2. 匹配关键词
 * 3. 正则清洗
 * 4. 正则取金额（且须 > 0）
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

        /** 步骤 3+4：清洗后按顺序取金额原始字符串（不做 >0 判断）。 */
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

            // 1) 忽略关键词
            val ignoreHit = rules.ignoreKeywords.firstOrNull { raw.contains(it) }
            if (ignoreHit != null) {
                return MatchVerdict(
                    matched = false,
                    status = MatchVerdict.Status.IGNORED,
                    reason = "步骤1：命中忽略词「$ignoreHit」",
                    ignoreHit = ignoreHit,
                )
            }

            // 2) 匹配关键词
            val matchHit = rules.matchKeywords.firstOrNull { raw.contains(it) }
            if (matchHit == null) {
                return MatchVerdict(
                    matched = false,
                    status = MatchVerdict.Status.NO_MATCH,
                    reason = "步骤2：未命中任一匹配关键词",
                )
            }

            // 3) 清洗 + 4) 取金额
            val amount = extractAmount(rules, title, body, ticker)?.trim().orEmpty()
            if (amount.isEmpty()) {
                return MatchVerdict(
                    matched = false,
                    status = MatchVerdict.Status.NO_AMOUNT,
                    reason = "步骤4：清洗后未能解析出金额",
                    matchHit = matchHit,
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
                )
            }
            if (amountValue <= java.math.BigDecimal.ZERO) {
                return MatchVerdict(
                    matched = false,
                    status = MatchVerdict.Status.ZERO_AMOUNT,
                    reason = "步骤4：金额 ¥$amount ≤ 0，不作为收款",
                    amountHint = amount,
                    matchHit = matchHit,
                )
            }

            return MatchVerdict(
                matched = true,
                status = MatchVerdict.Status.MATCHED,
                reason = "匹配成功：关键词「$matchHit」，金额 ¥$amount",
                amountHint = amount,
                matchHit = matchHit,
            )
        }

        /** @deprecated 兼容旧测试名 */
        fun shouldCapture(
            rules: AppMatchRules,
            packageName: String,
            title: String,
            body: String,
            ticker: String,
        ): Boolean = evaluate(rules, packageName, title, body, ticker).matched

        fun amountHint(rules: AppMatchRules, title: String, body: String, ticker: String): String? =
            extractAmount(rules, title, body, ticker)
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
