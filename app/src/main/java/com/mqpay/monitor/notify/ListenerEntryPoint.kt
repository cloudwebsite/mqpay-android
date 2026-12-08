package com.mqpay.monitor.notify

import com.mqpay.monitor.data.NotificationRepository
import com.mqpay.monitor.sync.PushSyncEngine
import com.mqpay.monitor.util.PaymentHintParser
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ListenerEntryPoint {
    fun notificationRepository(): NotificationRepository
    fun pushSyncEngine(): PushSyncEngine
    fun paymentHintParser(): PaymentHintParser
}
