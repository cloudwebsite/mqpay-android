package com.mqpay.monitor.util

/** 统一渠道 id 与 Legacy type 对照。 */
object ChannelIds {
    const val WECHAT = "wechat"
    const val ALIPAY = "alipay"
    const val DCEP = "dcep"

    val ALL = setOf(WECHAT, ALIPAY, DCEP)

    fun normalize(raw: String?): String? {
        val c = raw?.trim()?.lowercase().orEmpty()
        return when (c) {
            WECHAT, "wx", "1" -> WECHAT
            ALIPAY, "zfb", "2" -> ALIPAY
            DCEP, "rmb", "rmbpay", "4" -> DCEP
            else -> if (c in ALL) c else null
        }
    }

    fun isSupported(raw: String?): Boolean = normalize(raw) != null

    fun toLegacyType(channel: String): Int? = when (normalize(channel)) {
        WECHAT -> 1
        ALIPAY -> 2
        DCEP -> 4
        else -> null
    }

    fun fromLegacyType(type: Int): String? = when (type) {
        1 -> WECHAT
        2 -> ALIPAY
        4 -> DCEP
        else -> null
    }

    fun label(channel: String): String = when (normalize(channel)) {
        WECHAT -> "微信"
        ALIPAY -> "支付宝"
        DCEP -> "数字人民币"
        else -> channel.ifBlank { "未知渠道" }
    }
}
