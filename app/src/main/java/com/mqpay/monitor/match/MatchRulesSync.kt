package com.mqpay.monitor.match

import com.mqpay.monitor.bind.BoundAccountRepository
import com.mqpay.monitor.network.HttpUserAgent.withAppUserAgent
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MatchRulesSync @Inject constructor(
    private val accounts: BoundAccountRepository,
    private val store: MatchRulesStore,
) {
    private val mutex = Mutex()
    private val client = OkHttpClient.Builder()
        .withAppUserAgent()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var lastFetchAt = 0L

    sealed class RefreshResult {
        data class Ok(val version: Int, val host: String, val updatedAt: String) : RefreshResult()
        /** 服务端仍是旧形态：已回落内置默认，提示运维重置/升级服务端 */
        data class Stale(val version: Int, val host: String) : RefreshResult()
        data class Fail(val reason: String) : RefreshResult()
    }

    /**
     * 从已绑定账户的服务端拉取公开匹配规则。
     * 手动「刷新」须 [force]=true，始终走网络（不走本地缓存）。
     */
    suspend fun refreshIfNeeded(force: Boolean = false): RefreshResult {
        val now = System.currentTimeMillis()
        if (!force && now - lastFetchAt < MIN_INTERVAL_MS) {
            val cur = store.current()
            return if (store.snapshot.value.fromServer) {
                RefreshResult.Ok(cur.version, "本地缓存", cur.updatedAt)
            } else {
                RefreshResult.Fail("请稍后再试")
            }
        }
        return mutex.withLock {
            if (!force && System.currentTimeMillis() - lastFetchAt < MIN_INTERVAL_MS) {
                val cur = store.current()
                return@withLock if (store.snapshot.value.fromServer) {
                    RefreshResult.Ok(cur.version, "本地缓存", cur.updatedAt)
                } else {
                    RefreshResult.Fail("请稍后再试")
                }
            }
            val acc = accounts.list().firstOrNull()
                ?: return@withLock RefreshResult.Fail("尚未绑定设备，无法从服务器拉取规则")
            val base = resolveApiBase(acc.baseUrl, acc.heartbeatUrl, acc.pushUrl)
            if (base.isEmpty()) {
                return@withLock RefreshResult.Fail("绑定配置缺少有效服务器地址")
            }
            val url = "$base/api/v1/public/app-match-rules"
            val host = hostOf(base)
            val fetched = runCatching {
                val req = Request.Builder().url(url).get().header("Accept", "application/json").build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@use FetchBody.HttpError(resp.code, body.take(120))
                    }
                    FetchBody.Text(body.trim())
                }
            }.getOrElse { FetchBody.NetworkError(it.message ?: it.javaClass.simpleName) }

            when (fetched) {
                is FetchBody.NetworkError ->
                    return@withLock RefreshResult.Fail("无法连接服务器（$host）：${fetched.message}")
                is FetchBody.HttpError ->
                    return@withLock RefreshResult.Fail("服务器返回 HTTP ${fetched.code}（$host）")
                is FetchBody.Text -> {
                    if (fetched.value.isEmpty()) {
                        return@withLock RefreshResult.Fail("服务器返回空规则（$host）")
                    }
                    val rules = runCatching { AppMatchRules.fromJson(fetched.value) }.getOrNull()
                        ?: return@withLock RefreshResult.Fail("规则 JSON 无法解析（$host）")
                    lastFetchAt = System.currentTimeMillis()
                    if (AppMatchRules.needsV4Reset(fetched.value, rules)) {
                        store.clearToBuiltin()
                        return@withLock RefreshResult.Stale(rules.version, host)
                    }
                    store.save(rules, fetched.value)
                    return@withLock RefreshResult.Ok(rules.version, host, rules.updatedAt)
                }
            }
        }
    }

    private sealed class FetchBody {
        data class Text(val value: String) : FetchBody()
        data class HttpError(val code: Int, val body: String) : FetchBody()
        data class NetworkError(val message: String) : FetchBody()
    }

    companion object {
        const val MIN_INTERVAL_MS = 60_000L

        fun hostOf(base: String): String =
            runCatching { java.net.URI(base).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: base

        /**
         * 解析公开 API 根：优先 [baseUrl]（如 https://payapi.18178.site），
         * 否则从 heartbeat / push 去掉 `/app/heartbeat`、`/app/push/...` 后缀。
         */
        fun resolveApiBase(baseUrl: String, heartbeatUrl: String, pushUrl: String = ""): String {
            val fromBase = baseUrl.trim().trimEnd('/')
            if (fromBase.startsWith("http://") || fromBase.startsWith("https://")) {
                return fromBase
            }
            for (raw in listOf(heartbeatUrl, pushUrl)) {
                val u = raw.trim().trimEnd('/')
                if (!(u.startsWith("http://") || u.startsWith("https://"))) continue
                val stripped = when {
                    u.endsWith("/app/heartbeat") -> u.removeSuffix("/app/heartbeat")
                    u.endsWith("/app/heartbeat/ws") -> u.removeSuffix("/app/heartbeat/ws")
                    "/app/push/" in u -> u.substringBefore("/app/push/")
                    else -> u
                }.trimEnd('/')
                if (stripped.startsWith("http://") || stripped.startsWith("https://")) {
                    return stripped
                }
            }
            return ""
        }
    }
}
