package com.mqpay.monitor.ui.pages

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mqpay.monitor.match.MatchRulesSnapshot
import com.mqpay.monitor.ui.MonitorUiState
import com.mqpay.monitor.ui.components.ChevronTrailing
import com.mqpay.monitor.ui.components.GroupCard
import com.mqpay.monitor.ui.components.GroupDivider
import com.mqpay.monitor.ui.components.NDialog
import com.mqpay.monitor.ui.components.NSwitch
import com.mqpay.monitor.ui.components.MqPayIcons
import com.mqpay.monitor.ui.components.PageHeader
import com.mqpay.monitor.ui.components.PillAction
import com.mqpay.monitor.ui.components.SectionTitle
import com.mqpay.monitor.ui.components.SettingRow
import com.mqpay.monitor.ui.components.StatusPill
import com.mqpay.monitor.ui.theme.AlipayBlue
import com.mqpay.monitor.ui.theme.AlipaySoft
import com.mqpay.monitor.ui.theme.Brand
import com.mqpay.monitor.ui.theme.BrandSoft
import com.mqpay.monitor.ui.theme.Ink400
import com.mqpay.monitor.ui.theme.Ink500
import com.mqpay.monitor.ui.theme.Success
import com.mqpay.monitor.ui.theme.SuccessSoft
import com.mqpay.monitor.ui.theme.Track
import com.mqpay.monitor.ui.theme.Warn
import com.mqpay.monitor.ui.theme.WarnSoft
import com.mqpay.monitor.ui.theme.WechatGreen
import com.mqpay.monitor.ui.theme.WechatSoft

private const val PREFS_COMPLIANCE = "mqpay_compliance"
private const val KEY_LISTENER_TIP_SEEN = "listener_tip_seen"

@Composable
fun StatusPage(
    uiState: MonitorUiState,
    matchRules: MatchRulesSnapshot,
    onOpenListenerSettings: () -> Unit,
    onRequestBattery: () -> Unit,
    onOpenAppDetails: () -> Unit,
    onToggleKeepAlive: (Boolean) -> Unit,
    onRequestPostNotifications: () -> Unit,
    onOpenAutostartHint: () -> Unit,
    onRefreshMatchRules: () -> Unit,
    onOpenMatchRules: () -> Unit,
    update: UpdateUi,
) {
    val context = LocalContext.current
    var showAbout by remember { mutableStateOf(false) }
    var showListenerTip by remember { mutableStateOf(false) }

    if (showAbout) {
        NDialog(
            title = "使用说明",
            onDismiss = { showAbout = false },
            confirmText = "知道了",
            dismissText = null,
            onConfirm = { showAbout = false },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("1. 非官方到账同步，无退款/分账/监管对账。", style = MaterialTheme.typography.bodyMedium, color = Ink500)
                Text("2. 只应在授权设备开启通知使用权；禁止监听他人。", style = MaterialTheme.typography.bodyMedium, color = Ink500)
                Text("3. 依赖通知文案与保活，可能漏单，需人工对账。", style = MaterialTheme.typography.bodyMedium, color = Ink500)
                Text("4. 本提示不构成法律意见；完整运营合规以后台确认为准。", style = MaterialTheme.typography.bodyMedium, color = Ink500)
            }
        }
    }

    if (showListenerTip) {
        NDialog(
            title = "开启通知使用权前",
            onDismiss = { showListenerTip = false },
            confirmText = "去开启",
            dismissText = "取消",
            onConfirm = {
                context.getSharedPreferences(PREFS_COMPLIANCE, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_LISTENER_TIP_SEEN, true)
                    .apply()
                showListenerTip = false
                onOpenListenerSettings()
            },
        ) {
            Text(
                "开启后将读取本机支付 App 的收款类通知并上报到你绑定的服务端，仅用于本人/本商户到账同步。请确认本机为授权设备。",
                style = MaterialTheme.typography.bodyMedium,
                color = Ink500,
            )
        }
    }

    fun openListenerWithTip() {
        val seen = context.getSharedPreferences(PREFS_COMPLIANCE, Context.MODE_PRIVATE)
            .getBoolean(KEY_LISTENER_TIP_SEEN, false)
        if (seen) {
            onOpenListenerSettings()
        } else {
            showListenerTip = true
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { PageHeader(title = "设置") }

        item { SectionTitle("运行状态") }
        item {
            GroupCard {
                SettingRow(
                    icon = MqPayIcons.Bell,
                    tint = WechatGreen,
                    tileBackground = WechatSoft,
                    title = "通知使用权",
                    detail = if (uiState.listenerEnabled) {
                        "正在监听。若无记录：关闭后再打开本开关"
                    } else {
                        "未开启，无法读取收款通知"
                    },
                    onClick = { openListenerWithTip() },
                    trailing = { StateTrailing(uiState.listenerEnabled, "去开启") },
                )
                GroupDivider()
                SettingRow(
                    icon = MqPayIcons.Battery,
                    tint = Warn,
                    tileBackground = WarnSoft,
                    title = "电池优化",
                    detail = if (uiState.batteryIgnored) "已允许后台运行" else "未允许，熄屏后可能中断",
                    onClick = onRequestBattery,
                    trailing = { StateTrailing(uiState.batteryIgnored, "去允许") },
                )
                GroupDivider()
                SettingRow(
                    icon = MqPayIcons.Bolt,
                    tint = Brand,
                    tileBackground = BrandSoft,
                    title = "保持后台运行",
                    detail = "通知栏常驻，避免被系统清理",
                    trailing = {
                        NSwitch(
                            checked = uiState.keepAliveEnabled,
                            onCheckedChange = {
                                if (it) onRequestPostNotifications()
                                onToggleKeepAlive(it)
                            },
                        )
                    },
                )
            }
        }

        item { SectionTitle("后台保活") }
        item {
            GroupCard {
                SettingRow(
                    icon = MqPayIcons.Lock,
                    tint = AlipayBlue,
                    tileBackground = AlipaySoft,
                    title = "自启动与后台白名单",
                    detail = "部分手机需在系统中手动允许",
                    onClick = onOpenAutostartHint,
                    trailing = { ChevronTrailing() },
                )
                GroupDivider()
                SettingRow(
                    icon = MqPayIcons.Settings,
                    tint = Ink500,
                    tileBackground = Track,
                    title = "应用详情",
                    detail = "查看权限与电量设置",
                    onClick = onOpenAppDetails,
                    trailing = { ChevronTrailing() },
                )
            }
        }

        item { SectionTitle("识别与更新") }
        item {
            GroupCard {
                SettingRow(
                    icon = MqPayIcons.Rules,
                    tint = Brand,
                    tileBackground = BrandSoft,
                    title = if (matchRules.fromServer) "识别规则 · 已同步" else "识别规则 · 内置",
                    detail = "版本 ${matchRules.rules.version}" +
                        (if (matchRules.rules.updatedAt.isNotBlank()) {
                            " · ${com.mqpay.monitor.util.formatDateTime(matchRules.rules.updatedAt)}"
                        } else {
                            ""
                        }) +
                        " · 点击查看",
                    onClick = onOpenMatchRules,
                    trailing = { ChevronTrailing() },
                )
                GroupDivider()
                SettingRow(
                    icon = MqPayIcons.Refresh,
                    tint = WechatGreen,
                    tileBackground = WechatSoft,
                    title = "检查更新",
                    detail = update.statusText,
                    onClick = if (update.busy) null else update.onCheck,
                    trailing = {
                        PillAction(
                            text = if (update.busy) "请稍候" else "检查",
                            onClick = update.onCheck,
                            enabled = !update.busy,
                        )
                    },
                )
                GroupDivider()
                SettingRow(
                    icon = MqPayIcons.Download,
                    tint = AlipayBlue,
                    tileBackground = AlipaySoft,
                    title = "加速下载",
                    detail = "通过 gh-proxy 加速，失败自动直连",
                    trailing = { NSwitch(update.useMirror, update.onToggleMirror) },
                )
            }
        }

        item {
            Spacer(Modifier.height(10.dp))
            Text(
                "MqPay · v${update.versionName}",
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium,
                color = Ink400,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "仅限本人或本商户授权设备。MqPay 不是微信/支付宝官方接口，请合法合规使用，风险自担。",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall,
                color = Ink400,
            )
            Text(
                "说明",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 8.dp)
                    .clickable { showAbout = true },
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelLarge,
                color = Brand,
            )
        }
    }
}

@Composable
private fun StateTrailing(ok: Boolean, actionText: String) {
    if (ok) {
        StatusPill("已开启", Success, SuccessSoft, dot = true)
    } else {
        StatusPill(actionText, Warn, WarnSoft)
    }
}

/** 设置页「识别与更新」区需要的更新状态与回调。 */
data class UpdateUi(
    val versionName: String,
    val statusText: String,
    val busy: Boolean,
    val useMirror: Boolean,
    val onCheck: () -> Unit,
    val onToggleMirror: (Boolean) -> Unit,
)
