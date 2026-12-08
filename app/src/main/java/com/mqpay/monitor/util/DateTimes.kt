package com.mqpay.monitor.util

import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

private val DISPLAY = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
private val ZONE = ZoneId.systemDefault()

/** 统一展示：YYYY-MM-DD HH:mm:ss */
fun formatDateTime(epochMillis: Long): String {
    if (epochMillis <= 0L) return "—"
    return DISPLAY.format(Instant.ofEpochMilli(epochMillis).atZone(ZONE))
}

/** 解析 ISO / RFC3339 / 常见字符串后按统一格式展示；解析失败则原样返回。 */
fun formatDateTime(raw: String?): String {
    val s = raw?.trim().orEmpty()
    if (s.isEmpty()) return "—"
    runCatching {
        return DISPLAY.format(OffsetDateTime.parse(s).atZoneSameInstant(ZONE))
    }
    runCatching {
        return DISPLAY.format(Instant.parse(s).atZone(ZONE))
    }
    // 兼容旧 SimpleDateFormat 解析
    val patterns = arrayOf(
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd HH:mm",
    )
    for (p in patterns) {
        val d = runCatching { SimpleDateFormat(p, Locale.CHINA).parse(s) }.getOrNull()
        if (d != null) return formatDateTime(d.time)
    }
    return s
}
