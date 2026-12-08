package com.mqpay.monitor.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mqpay.monitor.bind.AppBindConfig
import com.mqpay.monitor.bind.BoundAccountRepository
import com.mqpay.monitor.data.NotificationRepository
import com.mqpay.monitor.data.local.BoundAccount
import com.mqpay.monitor.data.local.NotificationEvent
import com.mqpay.monitor.data.local.PushOutbox
import com.mqpay.monitor.data.local.PushOutboxDao
import com.mqpay.monitor.keepalive.KeepAliveController
import com.mqpay.monitor.network.MqPayApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.mqpay.monitor.match.MatchRulesSnapshot
import com.mqpay.monitor.match.MatchRulesStore
import com.mqpay.monitor.match.MatchRulesSync
import com.mqpay.monitor.notify.PaymentNotificationListener
import com.mqpay.monitor.sync.PushSyncEngine
import com.mqpay.monitor.util.BatteryOptimization
import com.mqpay.monitor.util.NotificationAccess
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MonitorUiState(
    val listenerEnabled: Boolean = false,
    val batteryIgnored: Boolean = false,
    val keepAliveEnabled: Boolean = true,
    val bindMessage: String? = null,
    val bindError: String? = null,
    /** 识别规则手动刷新进行中（按钮置灰 + Snackbar 提示） */
    val matchRulesRefreshing: Boolean = false,
)

@HiltViewModel
class MonitorViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: NotificationRepository,
    private val pushOutboxDao: PushOutboxDao,
    private val matchRulesStore: MatchRulesStore,
    private val keepAliveController: KeepAliveController,
    private val boundAccounts: BoundAccountRepository,
    private val pushSync: PushSyncEngine,
    private val api: MqPayApiClient,
) : ViewModel() {

    val events: StateFlow<List<NotificationEvent>> = repository.events
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pushItems: StateFlow<List<PushOutbox>> = pushOutboxDao.observeRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val accounts: StateFlow<List<BoundAccount>> = boundAccounts.accounts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val matchRules: StateFlow<MatchRulesSnapshot> = matchRulesStore.snapshot
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            matchRulesStore.snapshot.value,
        )

    private val _uiState = MutableStateFlow(
        MonitorUiState(keepAliveEnabled = keepAliveController.enabled),
    )
    val uiState: StateFlow<MonitorUiState> = _uiState.asStateFlow()

    init {
        refreshStatus()
        keepAliveController.ensureStartedIfEnabled()
        pushSync.start()
    }

    fun refreshStatus() {
        _uiState.update {
            it.copy(
                listenerEnabled = NotificationAccess.isEnabled(context),
                batteryIgnored = BatteryOptimization.isIgnoring(context),
                keepAliveEnabled = keepAliveController.enabled,
            )
        }
        if (NotificationAccess.isEnabled(context)) {
            PaymentNotificationListener.requestRebind(context)
        }
        pushSync.kick()
    }

    fun setKeepAlive(enabled: Boolean) {
        keepAliveController.enabled = enabled
        refreshStatus()
    }

    fun retryPush(id: Long) = pushSync.retryFailed(id)

    fun retryAllFailedPush() = pushSync.retryFailed(null)

    fun clearEvents() {
        viewModelScope.launch {
            repository.clear()
            pushOutboxDao.clearAll()
        }
    }

    fun bindFromJson(raw: String) {
        viewModelScope.launch {
            try {
                val config = AppBindConfig.parse(raw)
                val name = config.name.ifBlank { config.callbackId }

                // 一部手机只能绑定一个监控设备
                val existing = boundAccounts.list()
                val other = existing.firstOrNull { it.callbackId != config.callbackId }
                if (other != null) {
                    fail("本机已绑定「${other.name}」，一部手机只能绑定一个设备。请先解除绑定后再扫码。")
                    return@launch
                }

                val result = withContext(Dispatchers.IO) { api.bindDevice(config) }
                if (!result.ok) {
                    fail(describeBindError(result, name))
                    return@launch
                }

                boundAccounts.bind(config)
                keepAliveController.ensureStartedIfEnabled()
                pushSync.refreshMatchRules()
                pushSync.kick()
                _uiState.update {
                    it.copy(bindMessage = "已绑定「$name」", bindError = null)
                }
            } catch (e: Exception) {
                fail(e.message ?: "绑定失败")
            }
        }
    }

    private fun fail(message: String) {
        _uiState.update { it.copy(bindMessage = null, bindError = message) }
    }

    private fun describeBindError(result: MqPayApiClient.BindResult, name: String): String = when (result.error) {
        "bound_elsewhere" -> {
            val who = result.occupiedBy.takeIf { it.isNotBlank() }?.let { "（$it）" }.orEmpty()
            "「$name」已被其他手机$who 绑定。请先在原手机解除绑定，或到控制台点「解除手机绑定」后再扫码。"
        }
        "bad_sign" -> "绑定码已失效，请在控制台重新生成后再扫码"
        "not_found" -> "该设备不存在或已被删除"
        "network" -> "无法连接服务器。若二维码是 http://（非 https），请确认本机与服务器网络可达；仍失败请检查地址/防火墙后重试"
        "invalid_request" -> "绑定信息有误，请重新扫码"
        else -> "绑定失败（${result.error}）"
    }

    fun unbind(callbackId: String) {
        viewModelScope.launch {
            val account = boundAccounts.list().firstOrNull { it.callbackId == callbackId }
            val released = account?.let {
                withContext(Dispatchers.IO) { api.unbindDevice(it) }
            }
            boundAccounts.unbind(callbackId)
            val message = when {
                released == null || released.ok || released.error == "bound_elsewhere" -> "已解除绑定"
                released.error == "network" -> "已解除本机绑定；服务器暂未同步，如需换手机请到控制台点「解除手机绑定」"
                else -> "已解除本机绑定"
            }
            _uiState.update { it.copy(bindMessage = message, bindError = null) }
        }
    }

    fun clearBindFeedback() {
        _uiState.update { it.copy(bindMessage = null, bindError = null) }
    }

    fun refreshMatchRules() {
        if (_uiState.value.matchRulesRefreshing) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    matchRulesRefreshing = true,
                    bindMessage = "正在请求服务器规则…",
                    bindError = null,
                )
            }
            val result = withContext(Dispatchers.IO) { pushSync.refreshMatchRulesNow() }
            when (result) {
                is MatchRulesSync.RefreshResult.Ok -> {
                    _uiState.update {
                        it.copy(
                            matchRulesRefreshing = false,
                            bindMessage = "已从 ${result.host} 同步规则 v${result.version}",
                            bindError = null,
                        )
                    }
                }
                is MatchRulesSync.RefreshResult.Stale -> {
                    _uiState.update {
                        it.copy(
                            matchRulesRefreshing = false,
                            bindMessage = null,
                            bindError = "${result.host} 仍返回旧规则 v${result.version}，已暂用内置 v4；请后台「重置匹配规则」后再刷新",
                        )
                    }
                }
                is MatchRulesSync.RefreshResult.Fail -> {
                    _uiState.update { it.copy(matchRulesRefreshing = false) }
                    fail(result.reason)
                }
            }
        }
    }
}
