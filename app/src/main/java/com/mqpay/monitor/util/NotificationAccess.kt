package com.mqpay.monitor.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import com.mqpay.monitor.notify.PaymentNotificationListener

object NotificationAccess {
    fun isEnabled(context: Context): Boolean {
        val flat = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners",
        ) ?: return false
        if (TextUtils.isEmpty(flat)) return false
        val expected = ComponentName(context, PaymentNotificationListener::class.java)
        val pkg = context.packageName
        val cls = PaymentNotificationListener::class.java.name
        return flat.split(':').any { piece ->
            val cn = ComponentName.unflattenFromString(piece) ?: return@any false
            cn == expected ||
                (cn.packageName == pkg && (cn.className == cls || cn.className.endsWith(".PaymentNotificationListener")))
        }
    }

    fun settingsIntent(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
}
