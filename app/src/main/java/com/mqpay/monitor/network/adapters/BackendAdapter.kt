package com.mqpay.monitor.network.adapters

import com.mqpay.monitor.data.local.BoundAccount
import com.mqpay.monitor.network.MqPayApiClient
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

data class AdapterResult(
    val ok: Boolean,
    val code: Int,
    val message: String,
    val config: JSONObject? = null,
)

/** 推送 / 心跳（Go / CF 统一 JSON 协议）。 */
interface BackendAdapter {
    fun push(
        account: BoundAccount,
        channel: String,
        price: String,
        idemKey: String,
        title: String = "",
        templateId: String = "",
    ): AdapterResult

    fun heartbeat(account: BoundAccount, configVer: String = ""): AdapterResult
}

/** 统一走 UnifiedAdapter；不再按 protocol 分支。 */
@Singleton
class BackendAdapterRouter @Inject constructor(
    private val unified: UnifiedAdapter,
) {
    fun forAccount(account: BoundAccount): BackendAdapter = unified
}

fun MqPayApiClient.ApiResult.toAdapter(): AdapterResult =
    AdapterResult(ok = ok, code = code, message = message, config = config)
