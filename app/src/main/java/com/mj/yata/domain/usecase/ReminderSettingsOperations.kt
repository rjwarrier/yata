package com.mj.yata.domain.usecase

import com.mj.yata.data.local.datastore.UserPreferences
import com.mj.yata.data.mapper.toEntity
import com.mj.yata.domain.repository.YataRepository
import com.mj.yata.notification.TaskReminderScheduler
import com.mj.yata.notification.ReminderBackgroundScheduler
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** Persist each setting before reconciling already-scheduled active alarms. */
@Singleton
class ReminderSettingsOperations @Inject constructor(
    private val preferences: UserPreferences,
    private val repository: YataRepository,
    private val scheduler: TaskReminderScheduler,
    private val backgroundScheduler: ReminderBackgroundScheduler
) {
    private val mutex = Mutex()
    private suspend fun update(changed: suspend () -> Boolean, write: suspend () -> Unit) = mutex.withLock {
        if (!changed()) return@withLock
        write()
        scheduler.syncReminders(repository.getTasks().first().map { it.toEntity() })
    }
    suspend fun setQuietHoursEnabled(value: Boolean) = update(
        { preferences.quietHoursEnabledFlow.first() != value }, { preferences.setQuietHoursEnabled(value) })
    suspend fun setQuietHoursStart(hour: Int, minute: Int) = update(
        { preferences.quietHoursStartHourFlow.first() != hour || preferences.quietHoursStartMinuteFlow.first() != minute },
        { preferences.setQuietHoursStart(hour, minute) })
    suspend fun setQuietHoursEnd(hour: Int, minute: Int) = update(
        { preferences.quietHoursEndHourFlow.first() != hour || preferences.quietHoursEndMinuteFlow.first() != minute },
        { preferences.setQuietHoursEnd(hour, minute) })
    suspend fun setDefaultReminderTime(hour: Int, minute: Int) = update(
        { preferences.defaultReminderHourFlow.first() != hour || preferences.defaultReminderMinuteFlow.first() != minute },
        { preferences.setDefaultReminderTime(hour, minute) })

    private suspend fun reconcileDailyAgenda() = backgroundScheduler.dailyAgenda(
        preferences.dailyAgendaEnabledFlow.first(), preferences.dailyAgendaHourFlow.first(), preferences.dailyAgendaMinuteFlow.first())

    suspend fun setDailyAgendaEnabled(value: Boolean) = mutex.withLock {
        if (preferences.dailyAgendaEnabledFlow.first() == value) return@withLock
        preferences.setDailyAgendaEnabled(value)
        reconcileDailyAgenda()
    }

    suspend fun setDailyAgendaTime(hour: Int, minute: Int) = mutex.withLock {
        if (preferences.dailyAgendaHourFlow.first() == hour && preferences.dailyAgendaMinuteFlow.first() == minute) return@withLock
        preferences.setDailyAgendaTime(hour, minute)
        reconcileDailyAgenda()
    }

    suspend fun setOverdueNudgesEnabled(value: Boolean) = mutex.withLock {
        if (preferences.overdueNudgesEnabledFlow.first() == value) return@withLock
        preferences.setOverdueNudgesEnabled(value)
        backgroundScheduler.overdueNudges(value)
    }

    suspend fun resetAppSettings() = mutex.withLock {
        preferences.resetAppSettings()
        reconcileDailyAgenda()
        backgroundScheduler.overdueNudges(preferences.overdueNudgesEnabledFlow.first())
        scheduler.syncReminders(repository.getTasks().first().map { it.toEntity() })
    }
}
