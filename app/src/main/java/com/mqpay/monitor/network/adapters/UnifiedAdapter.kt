package com.mqpay.monitor.network.adapters

import com.mqpay.monitor.data.local.BoundAccount
import com.mqpay.monitor.network.MqPayApiClient
import javax.inject.Inject
import javax.inject.Singleton

/** 对接 go-api：JSON + AppSigner。 */
@Singleton
class UnifiedAdapter @Inject constructor(
    private val api: MqPayApiClient,
) : BackendAdapter {
    override fun push(
        account: BoundAccount,
        channel: String,
        price: String,
        idemKey: String,
        title: String,
        templateId: String,
    ): AdapterResult =
        api.push(account, channel, price, idemKey, title = title, templateId = templateId).toAdapter()

    override fun heartbeat(account: BoundAccount, configVer: String): AdapterResult =
        api.heartbeat(account, configVer).toAdapter()
}
