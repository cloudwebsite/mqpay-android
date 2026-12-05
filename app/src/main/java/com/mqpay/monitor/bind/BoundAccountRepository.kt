package com.mqpay.monitor.bind

import com.mqpay.monitor.config.RuntimeConfigStore
import com.mqpay.monitor.data.local.BoundAccount
import com.mqpay.monitor.data.local.BoundAccountDao
import com.mqpay.monitor.network.HeartbeatWsClient
import com.mqpay.monitor.util.ChannelIds
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BoundAccountRepository @Inject constructor(
    private val dao: BoundAccountDao,
    private val heartbeatWs: HeartbeatWsClient,
    private val runtimeConfig: RuntimeConfigStore,
) {
    val accounts: Flow<List<BoundAccount>> = dao.observeAll()

    suspend fun list(): List<BoundAccount> = dao.listAll()

    suspend fun bind(config: AppBindConfig) {
        val now = System.currentTimeMillis()
        dao.upsert(
            BoundAccount(
                callbackId = config.callbackId,
                name = config.name.ifBlank { config.callbackId },
                baseUrl = config.baseUrl,
                pushUrl = config.pushUrl,
                heartbeatUrl = config.heartbeatUrl,
                heartbeatWsUrl = config.heartbeatWsUrl,
                secret = config.secret,
                channelsCsv = config.channels.sorted().joinToString(","),
                boundAt = now,
                // Room 仍保留列；统一协议后固定写 unified、空 legacyPid
                protocol = "unified",
                legacyPid = "",
            ),
        )
    }

    suspend fun unbind(callbackId: String) {
        heartbeatWs.stop(callbackId)
        runtimeConfig.clear(callbackId)
        dao.delete(callbackId)
    }

    /** 命中该渠道的账户；多条时只取第一条，禁止静默双推。 */
    suspend fun forChannel(channel: String): List<BoundAccount> {
        val c = channel.trim().lowercase()
        val hit = dao.listAll().filter { it.supportsChannel(c) }
        return if (hit.size <= 1) hit else listOf(hit.first())
    }

    /** 心跳下发的最新渠道（控制台改渠道后无需重新扫码）。 */
    suspend fun syncChannels(callbackId: String, channels: List<String>) {
        val csv = channels
            .mapNotNull { ChannelIds.normalize(it) }
            .distinct()
            .sorted()
            .joinToString(",")
        if (csv.isEmpty()) return
        dao.updateChannels(callbackId, csv)
    }

    suspend fun markHeartbeat(callbackId: String, ok: Boolean, error: String?) {
        dao.updateHeartbeat(
            callbackId = callbackId,
            at = System.currentTimeMillis(),
            ok = ok,
            error = error,
        )
    }
}
