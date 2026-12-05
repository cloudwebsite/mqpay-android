package com.mqpay.monitor.match

import org.json.JSONArray
import org.json.JSONObject

data class AmountPattern(
    val name: String,
    val regex: String,
    val group: Int = 1,
)

/**
 * 通知匹配规则（四步）：
 * 1. 忽略关键词 → 2. 匹配关键词 → 3. 正则清洗 → 4. 正则取金额
 *
 * 优先级：云端已缓存的配置 > App 内置 [DEFAULT]。
 */
data class AppMatchRules(
    val version: Int,
    val updatedAt: String = "",
    val watchPackages: Map<String, String>,
    /** 步骤 1：命中任一则忽略 */
    val ignoreKeywords: List<String>,
    /** 步骤 2：须命中至少一词（JSON：match_keywords；兼容旧 receive_keywords） */
    val matchKeywords: List<String>,
    /** 步骤 3：取金额前清洗正文 */
    val sanitizePatterns: List<String>,
    /** 步骤 4：按顺序匹配金额 */
    val amountPatterns: List<AmountPattern>,
) {
    companion object {
        val DEFAULT: AppMatchRules = AppMatchRules(
            version = 2,
            watchPackages = mapOf(
                "wechat" to "com.tencent.mm",
                "alipay" to "com.eg.android.AlipayGphone",
                "dcep" to "cn.gov.pbc.dcep",
            ),
            ignoreKeywords = listOf(
                // 提现 / 结算
                "提现", "已打款", "转入零钱", "转入银行卡",
                "经营账户提现", "结算到账", "佣金到账",
                // 出款（原 outbound，并入忽略）
                "你已支付", "你支付了", "付款成功", "支付成功", "已付款",
                "转账成功", "向商家付款", "付款给",
                // 营销 / 汇总 / 噪声
                "服务通知", "账单", "对账单", "月度", "活动",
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
        )

        /**
         * 解析云端 JSON。
         * - 某个字段在 JSON 里出现（哪怕是空数组）→ 用云端值
         * - 字段缺失 → 回退到 [fallback]（默认内置）
         */
        fun fromJson(raw: String, fallback: AppMatchRules = DEFAULT): AppMatchRules {
            val root = JSONObject(raw)
            // 兼容 { "rules": { ... } }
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
            // 旧版 outbound 并入忽略
            val legacyOutbound = readStringListIfPresent(obj, "outbound_keywords") ?: emptyList()

            // 新字段 match_keywords；兼容旧 receive_keywords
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
            )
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
