package com.mqpay.monitor.match

import org.json.JSONArray
import org.json.JSONObject

data class AmountPattern(
    val name: String,
    val regex: String,
    val group: Int = 1,
)

/**
 * 渠道收款模板（对齐 vmq MatchRule）：包名 → 标题 → 正文 → 取金额字段。
 * moneyFrom: "title" | "content"
 */
data class MatchTemplate(
    val id: String,
    val channel: String,
    val pkg: String,
    val titleEquals: List<String> = emptyList(),
    val titleContains: List<String> = emptyList(),
    val contentContainsAny: List<String> = emptyList(),
    val moneyFrom: String = "content",
) {
    fun matches(packageName: String, title: String, content: String): Boolean {
        if (packageName != pkg) return false
        val titleOk = when {
            titleEquals.isNotEmpty() && titleContains.isNotEmpty() ->
                titleEquals.any { title == it } || titleContains.any { title.contains(it) }
            titleEquals.isNotEmpty() -> titleEquals.any { title == it }
            titleContains.isNotEmpty() -> titleContains.any { title.contains(it) }
            else -> true
        }
        if (!titleOk) return false
        if (contentContainsAny.isNotEmpty() && contentContainsAny.none { content.contains(it) }) {
            return false
        }
        return true
    }

    /** 仅校验标题是否可能属于本模板（服务端/门闩用）。 */
    fun titleMatches(title: String): Boolean {
        return when {
            titleEquals.isNotEmpty() && titleContains.isNotEmpty() ->
                titleEquals.any { title == it } || titleContains.any { title.contains(it) }
            titleEquals.isNotEmpty() -> titleEquals.any { title == it }
            titleContains.isNotEmpty() -> titleContains.any { title.contains(it) }
            else -> true
        }
    }
}

/**
 * 通知匹配规则：
 * 1. 忽略关键词（明确入账句式可覆盖）→ 2. 模板（或兼容 match_keywords）→ 3. 清洗 → 4. 金额
 *
 * 优先级：云端已缓存的配置 > App 内置 [DEFAULT]。
 */
data class AppMatchRules(
    val version: Int,
    val updatedAt: String = "",
    val watchPackages: Map<String, String>,
    val ignoreKeywords: List<String>,
    /** 兼容旧客户端；有 templates 时以模板为准 */
    val matchKeywords: List<String>,
    val sanitizePatterns: List<String>,
    val amountPatterns: List<AmountPattern>,
    val templates: List<MatchTemplate> = emptyList(),
) {
    companion object {
        val DEFAULT_TEMPLATES: List<MatchTemplate> = listOf(
            MatchTemplate(
                id = "alipay_success_title",
                channel = "alipay",
                pkg = "com.eg.android.AlipayGphone",
                titleContains = listOf("你已成功收款"),
                moneyFrom = "title",
            ),
            MatchTemplate(
                id = "alipay_qrcode",
                channel = "alipay",
                pkg = "com.eg.android.AlipayGphone",
                titleEquals = listOf("收钱码"),
                moneyFrom = "content",
            ),
            MatchTemplate(
                id = "alipay_pay_notify",
                channel = "alipay",
                pkg = "com.eg.android.AlipayGphone",
                titleEquals = listOf("收款通知"),
                contentContainsAny = listOf("通过扫码向你付款"),
                moneyFrom = "content",
            ),
            // 商家「店员通」：标题固定「店员通」，金额在正文「支付宝成功收款xx元」
            MatchTemplate(
                id = "alipay_dianyuantong",
                channel = "alipay",
                pkg = "com.eg.android.AlipayGphone",
                titleEquals = listOf("店员通"),
                contentContainsAny = listOf("成功收款"),
                moneyFrom = "content",
            ),
            MatchTemplate(
                id = "wechat_pay",
                channel = "wechat",
                pkg = "com.tencent.mm",
                titleEquals = listOf("微信支付"),
                contentContainsAny = listOf("微信支付收款", "二维码赞赏到账"),
                moneyFrom = "content",
            ),
            MatchTemplate(
                id = "wechat_assistant",
                channel = "wechat",
                pkg = "com.tencent.mm",
                titleEquals = listOf("微信收款助手"),
                contentContainsAny = listOf("微信支付收款", "收款到账", "个人收款码"),
                moneyFrom = "content",
            ),
            MatchTemplate(
                id = "wechat_biz",
                channel = "wechat",
                pkg = "com.tencent.mm",
                titleEquals = listOf("微信收款商业版"),
                contentContainsAny = listOf("收款"),
                moneyFrom = "content",
            ),
            MatchTemplate(
                id = "dcep_notify",
                channel = "dcep",
                pkg = "cn.gov.pbc.dcep",
                titleEquals = listOf("收款通知"),
                contentContainsAny = listOf("数字钱包", "数字人民币钱包"),
                moneyFrom = "content",
            ),
        )

        val DEFAULT: AppMatchRules = AppMatchRules(
            version = 5,
            watchPackages = mapOf(
                "wechat" to "com.tencent.mm",
                "alipay" to "com.eg.android.AlipayGphone",
                "dcep" to "cn.gov.pbc.dcep",
            ),
            ignoreKeywords = listOf(
                // 勿用裸「提现」：营销尾巴「收钱提现免费」会误杀真收款
                "提现到账", "提现成功", "发起提现", "申请提现", "提现到", "零钱提现",
                "经营账户提现", "已打款", "转入零钱", "转入银行卡",
                "结算到账", "佣金到账",
                "你已支付", "你支付了", "付款成功", "支付成功", "已付款",
                "转账成功", "向商家付款", "付款给",
                // 勿用裸「账单」「活动」「月度」
                "服务通知", "对账单", "月度账单", "账单待确认", "电子账单",
                "碰一下", "0元领", "限量发放", "恢复原价",
                "昨日收款", "今日收款", "笔，总计", "笔总计",
                "红包封面", "好友推荐", "新的朋友", "语音通话", "视频通话",
                "正在通话", "表情包", "拍了拍",
            ),
            matchKeywords = listOf(
                "收款助手", "收款商业版", "成功收款", "已收款", "收款到账",
                "个人收款码", "二维码收款", "收钱码",
                "向你付款", "付款给你", "扫码向你付款", "通过扫码向你付款",
                "数字钱包", "数字人民币钱包", "数字人民币",
                "收到一笔", "收款", "到账", "收钱", "入账",
            ),
            sanitizePatterns = listOf(
                """\[\s*\d+\s*条\s*]""",
                """\d+\s*条消息""",
                """\d+\s*条新消息""",
            ),
            amountPatterns = listOf(
                AmountPattern(
                    name = "yuan",
                    regex = """(?<![0-9.])([0-9]+(?:\.[0-9]{1,2})?)\s*元(?!\s*条)""",
                    group = 1,
                ),
                AmountPattern(
                    name = "currency",
                    regex = """[¥￥]\s*([0-9]+(?:\.[0-9]{1,2})?)""",
                    group = 1,
                ),
            ),
            templates = DEFAULT_TEMPLATES,
        )

        /**
         * 与服务端 [matchRulesNeedV4Reset] 对齐：旧版缓存不得再作为生效规则（含缺店员通的 v4）。
         * 注意：fromJson 在缺 templates 字段时会回填内置模板，故「缺 templates」必须看原始 JSON。
         */
        fun needsV4Reset(raw: String, rules: AppMatchRules): Boolean {
            if (rules.version in 1 until 5) return true
            val obj = runCatching {
                val root = JSONObject(raw.trim())
                root.optJSONObject("rules") ?: root
            }.getOrNull()
            if (obj != null && !obj.has("templates")) return true
            for (kw in rules.ignoreKeywords) {
                when (kw.trim()) {
                    "提现", "账单", "活动", "月度" -> return true
                }
            }
            return false
        }

        fun fromJson(raw: String, fallback: AppMatchRules = DEFAULT): AppMatchRules {
            val root = JSONObject(raw)
            val obj = root.optJSONObject("rules") ?: root

            val watch = linkedMapOf<String, String>()
            if (obj.has("watch_packages")) {
                obj.optJSONObject("watch_packages")?.let { wp ->
                    val keys = wp.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = wp.optString(k).trim()
                        if (v.isNotEmpty()) watch[k] = v
                    }
                }
            }

            val ignore = readStringListIfPresent(obj, "ignore_keywords")
            val legacyOutbound = readStringListIfPresent(obj, "outbound_keywords") ?: emptyList()

            val match = when {
                obj.has("match_keywords") -> readStringList(obj, "match_keywords")
                obj.has("receive_keywords") -> readStringList(obj, "receive_keywords")
                else -> null
            }

            val sanitize = readStringListIfPresent(obj, "sanitize_patterns")

            val amounts: List<AmountPattern>? = if (!obj.has("amount_patterns")) {
                null
            } else {
                val arr = obj.optJSONArray("amount_patterns") ?: JSONArray()
                val out = mutableListOf<AmountPattern>()
                for (i in 0 until arr.length()) {
                    val p = arr.optJSONObject(i) ?: continue
                    val regex = p.optString("regex").trim()
                    if (regex.isEmpty()) continue
                    out += AmountPattern(
                        name = p.optString("name").ifBlank { "p${i + 1}" },
                        regex = regex,
                        group = p.optInt("group", 1).coerceAtLeast(1),
                    )
                }
                out
            }

            val templates: List<MatchTemplate>? = if (!obj.has("templates")) {
                null
            } else {
                readTemplates(obj.optJSONArray("templates"))
            }

            val mergedIgnore = ((ignore ?: fallback.ignoreKeywords) + legacyOutbound)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()

            return AppMatchRules(
                version = obj.optInt("version", fallback.version).coerceAtLeast(1),
                updatedAt = obj.optString("updated_at").orEmpty(),
                watchPackages = watch.ifEmpty { fallback.watchPackages },
                ignoreKeywords = mergedIgnore,
                matchKeywords = match ?: fallback.matchKeywords,
                sanitizePatterns = sanitize ?: fallback.sanitizePatterns,
                amountPatterns = amounts?.ifEmpty { fallback.amountPatterns } ?: fallback.amountPatterns,
                // 字段缺失 → 内置模板；显式空数组 → 走兼容 match_keywords
                templates = templates ?: fallback.templates,
            )
        }

        private fun readTemplates(arr: JSONArray?): List<MatchTemplate> {
            if (arr == null) return emptyList()
            val out = ArrayList<MatchTemplate>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val pkg = o.optString("pkg").trim()
                val channel = o.optString("channel").trim().lowercase()
                if (pkg.isEmpty() || channel.isEmpty()) continue
                val moneyFrom = o.optString("money_from", "content").trim().lowercase().ifBlank { "content" }
                out += MatchTemplate(
                    id = o.optString("id").ifBlank { "t${i + 1}" },
                    channel = channel,
                    pkg = pkg,
                    titleEquals = readStringList(o, "title_equals"),
                    titleContains = readStringList(o, "title_contains"),
                    contentContainsAny = readStringList(o, "content_contains_any"),
                    moneyFrom = if (moneyFrom == "title") "title" else "content",
                )
            }
            return out
        }

        private fun readStringListIfPresent(obj: JSONObject, key: String): List<String>? {
            if (!obj.has(key)) return null
            return readStringList(obj, key)
        }

        private fun readStringList(obj: JSONObject, key: String): List<String> {
            val arr = obj.optJSONArray(key) ?: return emptyList()
            val out = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val s = arr.optString(i).trim()
                if (s.isNotEmpty()) out += s
            }
            return out
        }
    }
}
