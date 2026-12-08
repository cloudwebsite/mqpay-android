package com.mqpay.monitor.keepalive

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.mqpay.monitor.notify.PaymentNotificationListener
import com.mqpay.monitor.util.NotificationAccess

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (
            action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(
            KeepAliveController.PREFS,
            Context.MODE_PRIVATE,
        )
        val enabled = prefs.getBoolean(KeepAliveController.KEY_ENABLED, true)
        if (enabled) {
            KeepAliveService.start(app)
        }
        // 升级 / 开机后强制尝试重绑通知监听
        if (NotificationAccess.isEnabled(app)) {
            PaymentNotificationListener.requestRebind(app)
        }
    }
}
