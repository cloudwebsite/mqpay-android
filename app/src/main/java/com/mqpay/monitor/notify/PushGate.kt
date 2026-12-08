package com.mqpay.monitor.notify

/**
 * 推送前系统门闩：常驻一律拦截；聊天类标记仅在未命中收款模板时拦截。
 *
 * 微信「收款助手」等官方收款通知常被标成 [android.app.Notification.CATEGORY_MESSAGE]，
 * 若模板已命中官方标题，不应再拦。
 */
object PushGate {
    /**
     * @return 拦截原因；null 表示可推送
     */
    fun reason(
        ongoing: Boolean,
        categoryMessage: Boolean,
        messagingStyle: Boolean,
        templateMatched: Boolean,
    ): String? {
        if (ongoing) return "常驻通知"
        // 模板已确认官方收款标题：CATEGORY_MESSAGE / MessagingStyle 不再挡推送
        if (templateMatched) return null
        if (categoryMessage) return "聊天类通知(CATEGORY_MESSAGE)"
        if (messagingStyle) return "聊天会话(MessagingStyle)"
        return null
    }
}
