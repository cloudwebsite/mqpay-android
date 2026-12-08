package com.mqpay.monitor.notify

import android.app.Notification
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat
import com.mqpay.monitor.data.NotificationRepository
import com.mqpay.monitor.data.local.NotificationEvent
import com.mqpay.monitor.sync.PushSyncEngine
import com.mqpay.monitor.util.MatchVerdict
import com.mqpay.monitor.util.PaymentHintParser
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class PaymentNotificationListener : NotificationListenerService() {

    @Inject lateinit var repository: NotificationRepository
    @Inject lateinit var pushSync: PushSyncEngine
    @Inject lateinit var paymentHintParser: PaymentHintParser

    @Volatile private var scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() {
        super.onListenerConnected()
        ensureScope()
        deps()?.pushSync?.start()
        // 断线重连时把状态栏里已有通知扫一遍，避免「已经弹出但没入库」
        runCatching {
            val active = activeNotifications ?: emptyArray()
            for (sbn in active) {
                handlePosted(sbn)
            }
        }.onFailure { Log.w(TAG, "scan active notifications failed", it) }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        // 尽量请求系统重新绑定（国产 ROM 升级后常见掉线）
        runCatching { requestRebind(applicationContext) }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        handlePosted(sbn)
    }

    private fun handlePosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        try {
            val d = deps() ?: return
            val packageName = sbn.packageName.orEmpty()
            if (packageName == applicationContext.packageName) return
            // 「全部通知」：微信 / 支付宝 / 数字人民币一律显示，不再按文案/ongoing/金额过滤
            if (!d.parser.isWatchPackage(packageName)) return

            val notification = sbn.notification
            val extras = notification?.extras
            val title = extras?.let { readTitle(it) }.orEmpty()
            val body = extras?.let { readBody(it) }.orEmpty()
            val ticker = notification?.tickerText?.toString().orEmpty()
            val flags = notification?.flags ?: 0
            val ongoing = sbn.isOngoing || (flags and Notification.FLAG_ONGOING_EVENT) != 0

            val verdict = d.parser.evaluate(packageName, title, body, ticker)
            // 先模板匹配：微信收款助手等常被标 CATEGORY_MESSAGE，命中模板后跳过聊天类门闩
            val gateReason = pushGateReason(notification, sbn, templateMatched = verdict.matched)
            val blocked = gateReason != null && verdict.matched
            val matchedForPush = verdict.matched && !blocked
            val status = if (blocked) MatchVerdict.Status.BLOCKED else verdict.status
            val reason = buildString {
                if (blocked) {
                    append("已识别收款但系统门闩拦截推送：$gateReason")
                } else {
                    append(verdict.reason)
                }
                if (ongoing && !blocked) {
                    if (isNotEmpty()) append("；")
                    append("系统标记为常驻通知")
                }
                if (title.isBlank() && body.isBlank() && ticker.isBlank()) {
                    if (isNotEmpty()) append("；")
                    append("无标题/正文/ticker（仍展示）")
                }
            }
            val event = NotificationEvent(
                packageName = packageName,
                appLabel = resolveLabel(packageName),
                title = title.ifBlank { if (ongoing) "（常驻通知）" else "（无标题）" },
                body = body.ifBlank { ticker.ifBlank { "（无内容）" } },
                ticker = ticker,
                postedAt = sbn.postTime.takeIf { it > 0 } ?: System.currentTimeMillis(),
                channelHint = d.parser.channelHint(packageName, title, body),
                amountHint = verdict.amountHint,
                rawKey = "${packageName}|${sbn.id}|${sbn.postTime}|$title|$body|$ticker|${sbn.key}",
                matched = matchedForPush,
                matchStatus = status,
                matchReason = reason.ifBlank { verdict.reason },
            )

            ensureScope()
            scope.launch {
                if (d.repository.saveIfNew(event) && matchedForPush) {
                    d.pushSync.enqueueFromEvent(
                        event,
                        pushTitle = title,
                        templateId = verdict.templateId.orEmpty(),
                    )
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "handlePosted failed pkg=${sbn.packageName}", t)
        }
    }

    /**
     * 匹配用标题：只用 EXTRA_TITLE / TITLE_BIG。
     * 不用 CONVERSATION_TITLE（会话名易被聊天伪造）。
     */
    private fun readTitle(extras: android.os.Bundle): String {
        val candidates = sequenceOf(
            extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            extras.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString(),
        )
        return candidates.filterNotNull().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
    }

    /** 常驻 / 聊天类通知：列表可展示；模板未命中时聊天类禁止入账推送。 */
    private fun pushGateReason(
        notification: Notification?,
        sbn: StatusBarNotification,
        templateMatched: Boolean,
    ): String? {
        if (notification == null) return null
        val flags = notification.flags
        val ongoing = sbn.isOngoing || (flags and Notification.FLAG_ONGOING_EVENT) != 0
        val categoryMessage = notification.category == Notification.CATEGORY_MESSAGE
        // compileSdk 37 的 android.jar 已去掉平台 API extractMessagingStyleFromNotification
        val messagingStyle =
            NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification) != null
        return PushGate.reason(
            ongoing = ongoing,
            categoryMessage = categoryMessage,
            messagingStyle = messagingStyle,
            templateMatched = templateMatched,
        )
    }

    private fun readBody(extras: android.os.Bundle): String {
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
            .orEmpty()
        val parts = sequenceOf(
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
            extras.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString(),
            extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString(),
        ).filterNotNull().map { it.trim() }.filter { it.isNotEmpty() } + lines
        return parts.distinct().joinToString("\n")
    }

    private data class Deps(
        val repository: NotificationRepository,
        val pushSync: PushSyncEngine,
        val parser: PaymentHintParser,
    )

    private fun deps(): Deps? {
        if (this::repository.isInitialized &&
            this::pushSync.isInitialized &&
            this::paymentHintParser.isInitialized
        ) {
            return Deps(repository, pushSync, paymentHintParser)
        }
        return runCatching {
            val ep = EntryPointAccessors.fromApplication(
                applicationContext,
                ListenerEntryPoint::class.java,
            )
            Deps(
                repository = ep.notificationRepository(),
                pushSync = ep.pushSyncEngine(),
                parser = ep.paymentHintParser(),
            )
        }.getOrElse {
            Log.e(TAG, "deps not ready", it)
            null
        }
    }

    private fun ensureScope() {
        val job = scope.coroutineContext[Job]
        if (job == null || !job.isActive) {
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        }
    }

    private fun resolveLabel(packageName: String): String =
        try {
            val pm = packageManager
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            packageName
        }

    companion object {
        private const val TAG = "MqPayNotify"

        fun requestRebind(context: android.content.Context) {
            val app = context.applicationContext
            val cn = ComponentName(app, PaymentNotificationListener::class.java)
            // 升级后部分 ROM 不会自动重绑：先开关组件再 requestRebind
            runCatching {
                val pm = app.packageManager
                pm.setComponentEnabledSetting(
                    cn,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
                pm.setComponentEnabledSetting(
                    cn,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                runCatching { requestRebind(cn) }
            }
        }
    }
}
