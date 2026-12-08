package com.mj.yata.di

import com.mj.yata.notification.AndroidReminderBackgroundScheduler
import com.mj.yata.notification.ReminderBackgroundScheduler
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class ReminderSettingsModule {
    @Binds abstract fun backgroundScheduler(implementation: AndroidReminderBackgroundScheduler): ReminderBackgroundScheduler
}
