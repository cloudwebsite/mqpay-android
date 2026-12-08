package com.mqpay.monitor.data.di

import com.mqpay.monitor.data.DefaultNotificationRepository
import com.mqpay.monitor.data.NotificationRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
interface DataModule {
    @Binds
    @Singleton
    fun bindNotificationRepository(
        impl: DefaultNotificationRepository,
    ): NotificationRepository
}
