package com.mqpay.monitor.util

/**
 * 通知匹配诊断结果：用于「全部通知」展示是否入账，以及点开查看原因。
 */
data class MatchVerdict(
    /** 是否应按收款上报 */
    val matched: Boolean,
    /** 机器可读状态码，见 [Status] */
    val status: String,
    /** 给用户看的原因 */
    val reason: String,
    val amountHint: String? = null,
    val ignoreHit: String? = null,
    val matchHit: String? = null,
    /** 命中的渠道模板 id（v5 templates） */
    val templateId: String? = null,
) {
    object Status {
        const val MATCHED = "matched"
        const val EMPTY = "empty"
        const val IGNORED = "ignored"
        const val NO_MATCH = "no_match"
        const val NO_AMOUNT = "no_amount"
        const val ZERO_AMOUNT = "zero_amount"
        const val BAD_AMOUNT = "bad_amount"
        const val BLOCKED = "blocked"
    }

    fun statusLabel(): String = when (status) {
        Status.MATCHED -> "已匹配"
        Status.IGNORED -> "已忽略"
        Status.NO_MATCH -> "非收款"
        Status.NO_AMOUNT -> "无金额"
        Status.ZERO_AMOUNT -> "金额为0"
        Status.BAD_AMOUNT -> "金额无效"
        Status.EMPTY -> "无内容"
        Status.BLOCKED -> "已拦截"
        else -> status
    }
}
