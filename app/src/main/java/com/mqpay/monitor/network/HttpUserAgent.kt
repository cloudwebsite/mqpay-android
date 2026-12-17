package com.mqpay.monitor.network

import okhttp3.Interceptor
import okhttp3.OkHttpClient

/** 全站 HTTP/WS 请求统一 User-Agent。 */
object HttpUserAgent {
    const val VALUE =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/159.0.0.0 Safari/537.36 Edg/159.0.0.0"

    val interceptor = Interceptor { chain ->
        val req = chain.request().newBuilder()
            .header("User-Agent", VALUE)
            .build()
        chain.proceed(req)
    }

    fun OkHttpClient.Builder.withAppUserAgent(): OkHttpClient.Builder =
        addInterceptor(interceptor)
}
