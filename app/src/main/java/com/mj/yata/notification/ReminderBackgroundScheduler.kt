package com.mj.yata.notification

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

interface ReminderBackgroundScheduler {
    fun dailyAgenda(enabled: Boolean, hour: Int, minute: Int)
    fun overdueNudges(enabled: Boolean)
}

class AndroidReminderBackgroundScheduler @Inject constructor(
    @ApplicationContext private val context: Context
) : ReminderBackgroundScheduler {
    override fun dailyAgenda(enabled: Boolean, hour: Int, minute: Int) {
        if (enabled) DailyAgendaWorker.schedule(context, hour, minute) else DailyAgendaWorker.cancel(context)
    }

    override fun overdueNudges(enabled: Boolean) {
        if (enabled) OverdueEscalationWorker.schedule(context) else OverdueEscalationWorker.cancel(context)
    }
}
