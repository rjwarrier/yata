package com.mj.yata

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.mj.yata.data.local.datastore.UserPreferences
import com.mj.yata.domain.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class SettingsPersistenceTest {
    @get:Rule val temporary = TemporaryFolder()

    private class Store(private val file: File) {
        private var scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private var delegate = create()
        var writes = 0
            private set
        private fun create() = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        private val counting = object : DataStore<Preferences> {
            override val data: Flow<Preferences> get() = delegate.data
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                delegate.updateData { old -> transform(old).also { if (it != old) writes++ } }
        }
        val preferences get() = UserPreferences(RuntimeEnvironment.getApplication(), counting)
        private val checks = mutableListOf<suspend () -> Unit>()
        suspend fun <T> check(name: String, read: (UserPreferences) -> Flow<T>, write: suspend (UserPreferences, T) -> Unit, values: List<T>) {
            values.forEach { value ->
                write(preferences, value)
                assertEquals(name, value, read(preferences).first())
            }
            checks += { assertEquals("Reload: $name", values.last(), read(preferences).first()) }
        }
        suspend fun reloadAndCheck() {
            scope.coroutineContext[Job]!!.cancelAndJoin()
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            delegate = create()
            checks.forEach { it() }
        }
        suspend fun close() = scope.coroutineContext[Job]!!.cancelAndJoin()
    }

    private fun isolated(block: suspend Store.() -> Unit) = runBlocking {
        val store = Store(File(temporary.root, "audit.preferences_pb"))
        try { withTimeout(30_000) { store.block() } } finally { store.close() }
    }

    @Test fun appearanceNavigationTaskAndPrivacyChoicesPersistAcrossStoreReload() = isolated {
        check("themeMode", { it.themeModeFlow }, UserPreferences::setThemeMode, ThemeMode.entries)
        check("appFont", { it.appFontFlow }, UserPreferences::setAppFont, AppFont.entries)
        check("colorIntensity", { it.colorIntensityFlow }, UserPreferences::setColorIntensity, ColorIntensity.entries)
        check("backgroundTint", { it.backgroundTintFlow }, UserPreferences::setBackgroundTint, BackgroundTint.entries)
        check("motionMode", { it.motionModeFlow }, UserPreferences::setMotionMode, MotionMode.entries)
        check("taskRowDensity", { it.taskRowDensityFlow }, UserPreferences::setTaskRowDensity, TaskRowDensity.entries)
        check("swipeRightAction", { it.swipeRightActionFlow }, UserPreferences::setSwipeRightAction, SwipeAction.entries)
        check("swipeLeftAction", { it.swipeLeftActionFlow }, UserPreferences::setSwipeLeftAction, SwipeAction.entries)
        check("startupTab", { it.startupTabFlow }, UserPreferences::setStartupTab, StartupTab.entries)
        check("fabPosition", { it.fabPositionFlow }, UserPreferences::setFabPosition, FabPosition.entries)
        check("timeFormat", { it.timeFormatFlow }, UserPreferences::setTimeFormat, TimeFormat.entries)
        check("dateFormat", { it.dateFormatFlow }, UserPreferences::setDateFormat, DateFormat.entries)
        check("defaultDueDate", { it.defaultDueDateFlow }, UserPreferences::setDefaultDueDate, DefaultDueDate.entries)
        check("subtaskCompletionAction", { it.subtaskCompletionActionFlow }, UserPreferences::setSubtaskCompletionAction, SubtaskCompletionAction.entries)
        check("defaultPriority", { it.defaultPriorityFlow }, UserPreferences::setDefaultPriority, listOf("none", "low", "med", "high"))
        check("uiScale", { it.uiScaleFlow }, UserPreferences::setUiScale, listOf(0.85f, 1f, 1.3f))
        check("textScale", { it.textScaleFlow }, UserPreferences::setTextScale, listOf(0.85f, 1f, 1.3f))
        check("undoWindowSeconds", { it.undoWindowSecondsFlow }, UserPreferences::setUndoWindowSeconds, listOf(4, 8, 15))
        check("postponementWarningThreshold", { it.postponementWarningThresholdFlow }, UserPreferences::setPostponementWarningThreshold, listOf(1, 3, 10))
        check("appLockTimeoutMinutes", { it.appLockTimeoutMinutesFlow }, UserPreferences::setAppLockTimeoutMinutes, listOf(0, 1, 5, 15))
        check("voiceRecognitionLanguage", { it.voiceRecognitionLanguageFlow }, UserPreferences::setVoiceRecognitionLanguage, listOf("default", "en-IN", "hi-IN"))
        check("defaultEstimateMinutes", { it.defaultEstimateMinutesFlow }, UserPreferences::setDefaultEstimateMinutes, listOf(1, 60, 1440, null))
        check("defaultListId", { it.defaultListIdFlow }, UserPreferences::setDefaultListId, listOf("isolated-list", ""))
        check("defaultProjectId", { it.defaultProjectIdFlow }, UserPreferences::setDefaultProjectId, listOf("isolated-project", ""))
        check("defaultTagIds", { it.defaultTagIdsFlow }, UserPreferences::setDefaultTagIds, listOf(setOf("tag-a", "tag-b"), emptySet()))
        check("userName", { it.userNameFlow }, UserPreferences::setUserName, listOf("Synthetic person", ""))
        check("userEmail", { it.userEmailFlow }, UserPreferences::setUserEmail, listOf("synthetic@example.invalid", ""))
        check("userPhotoUri", { it.userPhotoUriFlow }, UserPreferences::setUserPhotoUri, listOf("content://isolated/avatar", null))
        check("customThemeSeedColor", { it.customThemeSeedColorFlow }, UserPreferences::setCustomThemeSeedColor, listOf(0xff136c70.toInt(), null))
        check("trashRetentionDays", { it.trashRetentionDaysFlow }, UserPreferences::setTrashRetentionDays, listOf(7, 30, 90))
        check("autoArchiveDays", { it.autoArchiveDaysFlow }, UserPreferences::setAutoArchiveDays, listOf(0, 7, 30))
        check("weekendDays", { it.weekendDaysFlow }, UserPreferences::setWeekendDays, listOf(setOf("SA", "SU"), setOf("FR")))
        check("backupIntervalMinutes", { it.backupIntervalMinutesFlow }, UserPreferences::setBackupIntervalMinutes, listOf(15L, 60L, 1440L))
        check("sftpKeepCount", { it.sftpKeepCountFlow }, UserPreferences::setSftpKeepCount, listOf(2, 5, 15))
        check("remoteBackupProtocol", { it.remoteBackupProtocolFlow }, UserPreferences::setRemoteBackupProtocol, RemoteBackupProtocol.entries)
        check("sftpPort", { it.sftpPortFlow }, UserPreferences::setSftpPort, listOf(22, 2222))
        check("sftpHost", { it.sftpHostFlow }, UserPreferences::setSftpHost, listOf("synthetic.invalid", ""))
        check("sftpUsername", { it.sftpUsernameFlow }, UserPreferences::setSftpUsername, listOf("synthetic", ""))
        check("sftpAuthMethod", { it.sftpAuthMethodFlow }, UserPreferences::setSftpAuthMethod, listOf("PASSWORD", "PRIVATE_KEY"))
        check("sftpRemoteDir", { it.sftpRemoteDirFlow }, UserPreferences::setSftpRemoteDir, listOf("/isolated", "/yata-backups"))
        check("enhancedM3ThemingEnabled", { it.enhancedM3ThemingEnabledFlow }, UserPreferences::setEnhancedM3ThemingEnabled, listOf(false, true))
        check("floatingBottomNavEnabled", { it.floatingBottomNavEnabledFlow }, UserPreferences::setFloatingBottomNavEnabled, listOf(false, true))
        check("bottomNavLabelsEnabled", { it.bottomNavLabelsEnabledFlow }, UserPreferences::setBottomNavLabelsEnabled, listOf(false, true))
        check("dynamicColorEnabled", { it.dynamicColorEnabledFlow }, UserPreferences::setDynamicColorEnabled, listOf(false, true))
        check("completionSoundEnabled", { it.completionSoundEnabledFlow }, UserPreferences::setCompletionSoundEnabled, listOf(false, true))
        check("hapticsEnabled", { it.hapticsEnabledFlow }, UserPreferences::setHapticsEnabled, listOf(false, true))
        check("taskSwipeActionsEnabled", { it.taskSwipeActionsEnabledFlow }, UserPreferences::setTaskSwipeActionsEnabled, listOf(false, true))
        check("taskCardBackground", { it.taskCardBackgroundFlow }, UserPreferences::setTaskCardBackground, listOf(false, true))
        check("peopleFeatureEnabled", { it.peopleFeatureEnabledFlow }, UserPreferences::setPeopleFeatureEnabled, listOf(false, true))
        check("projectsFeatureEnabled", { it.projectsFeatureEnabledFlow }, UserPreferences::setProjectsFeatureEnabled, listOf(false, true))
        check("tagsFeatureEnabled", { it.tagsFeatureEnabledFlow }, UserPreferences::setTagsFeatureEnabled, listOf(false, true))
        check("todayTabEnabled", { it.todayTabEnabledFlow }, UserPreferences::setTodayTabEnabled, listOf(false, true))
        check("upcomingTabEnabled", { it.upcomingTabEnabledFlow }, UserPreferences::setUpcomingTabEnabled, listOf(false, true))
        check("confettiEnabled", { it.confettiEnabledFlow }, UserPreferences::setConfettiEnabled, listOf(false, true))
        check("startOfWeekSunday", { it.startOfWeekSundayFlow }, UserPreferences::setStartOfWeekSunday, listOf(false, true))
        check("autoAssignToMe", { it.autoAssignToMeFlow }, UserPreferences::setAutoAssignToMe, listOf(false, true))
        check("todayShowUpcomingWhenEmpty", { it.todayShowUpcomingWhenEmptyFlow }, UserPreferences::setTodayShowUpcomingWhenEmpty, listOf(false, true))
        check("dueCountdownEnabled", { it.dueCountdownEnabledFlow }, UserPreferences::setDueCountdownEnabled, listOf(false, true))
        check("dailyAgendaEnabled", { it.dailyAgendaEnabledFlow }, UserPreferences::setDailyAgendaEnabled, listOf(false, true))
        check("overdueNudgesEnabled", { it.overdueNudgesEnabledFlow }, UserPreferences::setOverdueNudgesEnabled, listOf(false, true))
        check("quietHoursEnabled", { it.quietHoursEnabledFlow }, UserPreferences::setQuietHoursEnabled, listOf(false, true))
        check("observeNonWorkingDays", { it.observeNonWorkingDaysFlow }, UserPreferences::setObserveNonWorkingDays, listOf(false, true))
        check("taskerIntegrationEnabled", { it.taskerIntegrationEnabledFlow }, UserPreferences::setTaskerIntegrationEnabled, listOf(false, true))
        check("appLockEnabled", { it.appLockEnabledFlow }, UserPreferences::setAppLockEnabled, listOf(false, true))
        check("localBackupEnabled", { it.localBackupEnabledFlow }, UserPreferences::setLocalBackupEnabled, listOf(false, true))
        check("sftpBackupEnabled", { it.sftpBackupEnabledFlow }, UserPreferences::setSftpBackupEnabled, listOf(false, true))
        check("ftpUseTls", { it.ftpUseTlsFlow }, UserPreferences::setFtpUseTls, listOf(false, true))
        check("ftpStrictTls", { it.ftpStrictTlsFlow }, UserPreferences::setFtpStrictTls, listOf(false, true))
        check("showCalendarEvents", { it.showCalendarEventsFlow }, UserPreferences::setShowCalendarEvents, listOf(false, true))
        reloadAndCheck()
    }

    @Test fun dependentTimesRemainSavedWhenTheirParentIsDisabled() = isolated {
        val p = preferences
        p.setDailyAgendaTime(5, 45); p.setDailyAgendaEnabled(false)
        p.setQuietHoursStart(23, 15); p.setQuietHoursEnd(6, 35); p.setQuietHoursEnabled(false)
        p.setDefaultReminderTime(10, 25); p.setSnoozeTonightTime(19, 20); p.setSnoozeTomorrowTime(8, 40)
        reloadAndCheck()
        assertEquals(5, preferences.dailyAgendaHourFlow.first()); assertEquals(45, preferences.dailyAgendaMinuteFlow.first())
        assertEquals(23, preferences.quietHoursStartHourFlow.first()); assertEquals(15, preferences.quietHoursStartMinuteFlow.first())
        assertEquals(6, preferences.quietHoursEndHourFlow.first()); assertEquals(35, preferences.quietHoursEndMinuteFlow.first())
        assertEquals(10, preferences.defaultReminderHourFlow.first()); assertEquals(25, preferences.defaultReminderMinuteFlow.first())
        assertEquals(19, preferences.snoozeTonightHourFlow.first()); assertEquals(20, preferences.snoozeTonightMinuteFlow.first())
        assertEquals(8, preferences.snoozeTomorrowHourFlow.first()); assertEquals(40, preferences.snoozeTomorrowMinuteFlow.first())
        assertFalse(preferences.quietHoursEnabledFlow.first()); assertFalse(preferences.dailyAgendaEnabledFlow.first())
    }

    @Test fun remoteConfigurationSavesPreserveCursorsUntilTheIdentityChanges() = isolated {
        val p = preferences
        p.setGitHubConfiguration(" synthetic ", " tasks ", "")
        assertEquals("synthetic", p.githubOwnerFlow.first())
        assertEquals("tasks", p.githubRepoFlow.first())
        assertEquals("main", p.githubBranchFlow.first())
        p.setGitHubSyncedState("synthetic-head", "synthetic-hash")
        val before = writes
        p.setGitHubConfiguration("synthetic", "tasks", "main")
        assertEquals(before, writes)
        assertEquals("synthetic-head", p.githubLastHeadShaFlow.first())
        assertEquals("synthetic-hash", p.githubLastCanonicalHashFlow.first())
        p.setGitHubConfiguration("synthetic", "other-tasks", "main")
        assertNull(p.githubLastHeadShaFlow.first()); assertNull(p.githubLastCanonicalHashFlow.first())
        suspend fun server(host: String) = p.setRemoteBackupConfiguration(
            RemoteBackupProtocol.SFTP, true, true, host, 2222, " synthetic ", " backups ", "PRIVATE_KEY")
        server(" synthetic.invalid ")
        assertEquals("synthetic.invalid", p.sftpHostFlow.first())
        assertEquals("/backups", p.sftpRemoteDirFlow.first())
        p.setSftpHostKeyFingerprint("SHA256:synthetic")
        server("synthetic.invalid")
        assertEquals("SHA256:synthetic", p.sftpHostKeyFingerprintFlow.first())
        server("other.invalid")
        assertNull(p.sftpHostKeyFingerprintFlow.first())
        reloadAndCheck()
        assertEquals("other.invalid", preferences.sftpHostFlow.first())
        assertEquals("/backups", preferences.sftpRemoteDirFlow.first())
    }

    @Test fun concurrentNavigationChangesCannotHideTheLastTab() = isolated {
        val p = preferences
        coroutineScope {
            listOf<suspend () -> Unit>(
                { p.setTodayTabEnabled(false) }, { p.setUpcomingTabEnabled(false) },
                { p.setProjectsFeatureEnabled(false) }, { p.setPeopleFeatureEnabled(false) }, { p.setTagsFeatureEnabled(false) }
            ).map { launch(Dispatchers.Default) { it() } }.joinAll()
        }
        assertEquals(1, listOf(p.todayTabEnabledFlow, p.upcomingTabEnabledFlow, p.projectsFeatureEnabledFlow,
            p.peopleFeatureEnabledFlow, p.tagsFeatureEnabledFlow).count { it.first() })
        p.setTodayTabEnabled(true)
        assertTrue(p.todayTabEnabledFlow.first())
    }

    @Test fun applyingAThemeIsOneAtomicWriteAndAnUnchangedApplyDoesNotWriteAgain() = isolated {
        val p = preferences
        val preset = SavedThemePreset("Synthetic", ThemeMode.AMOLED, 0xff136c70.toInt(),
            ColorIntensity.entries.last(), BackgroundTint.entries.last(), AppFont.JETBRAINS_MONO, false)
        val before = writes
        p.applyThemePreset(preset)
        assertEquals(before + 1, writes)
        assertEquals(preset.themeMode, p.themeModeFlow.first())
        assertEquals(preset.appFont, p.appFontFlow.first())
        assertEquals(preset.seedColorArgb, p.customThemeSeedColorFlow.first())
        assertEquals(preset.colorIntensity, p.colorIntensityFlow.first())
        assertEquals(preset.backgroundTint, p.backgroundTintFlow.first())
        assertFalse(p.dynamicColorEnabledFlow.first())
        p.applyThemePreset(preset)
        assertEquals(before + 1, writes)
        p.applyThemePreset(preset.copy(seedColorArgb = null))
        assertNull(p.customThemeSeedColorFlow.first())
    }

    @Test fun aliasesHolidaysPresetsAndPinKeepTheirExistingAddRemoveBehavior() = isolated {
        val p = preferences
        val alias = DateAliasDefinition("audit", DateAliasTarget.TOMORROW)
        p.addDateAlias(alias); assertEquals(setOf(alias.encode()), p.dateAliasDefinitionsFlow.first())
        p.addDateAlias(alias.copy(target = DateAliasTarget.TODAY)); assertEquals(1, p.dateAliasDefinitionsFlow.first().size)
        p.removeDateAlias(p.dateAliasDefinitionsFlow.first().single()); assertTrue(p.dateAliasDefinitionsFlow.first().isEmpty())
        val holiday = Holiday("2027-01-01", "Synthetic holiday", true)
        p.addHoliday(holiday); assertEquals(setOf(holiday.encode()), p.holidaysFlow.first())
        p.removeHoliday(holiday.encode()); assertTrue(p.holidaysFlow.first().isEmpty())
        val preset = SavedThemePreset("Synthetic", ThemeMode.SYSTEM, null, ColorIntensity.entries.first(),
            BackgroundTint.entries.first(), AppFont.INTER, true)
        p.saveThemePreset(preset); assertEquals(setOf(preset.encode()), p.savedThemePresetsFlow.first())
        p.removeThemePreset(preset.encode()); assertTrue(p.savedThemePresetsFlow.first().isEmpty())
        p.setAppLockPin("2468"); assertTrue(p.appLockPinSetFlow.first())
        assertTrue(p.verifyAppLockPin("2468")); assertFalse(p.verifyAppLockPin("1357"))
        p.setAppLockPin(null); assertFalse(p.appLockPinSetFlow.first())
    }

    @Test fun resetRestoresThePromisedBehaviorButPreservesIdentitySecurityAndBackups() = isolated {
        val p = preferences
        p.setUserName("Synthetic person"); p.setAppLockPin("2468"); p.setAppLockEnabled(true)
        p.setSftpHost("synthetic.invalid"); p.setLocalBackupEnabled(true)
        p.setAutoAssignToMe(false); p.setTodayShowUpcomingWhenEmpty(true); p.setDueCountdownEnabled(false)
        p.setPostponementWarningThreshold(10); p.setPeopleFeatureEnabled(false)
        p.setProjectsFeatureEnabled(false); p.setTagsFeatureEnabled(false)
        p.setThemeMode(ThemeMode.AMOLED); p.setTextScale(1.3f); p.setDailyAgendaEnabled(false)
        p.setQuietHoursEnabled(true); p.setDefaultReminderTime(15, 45)
        p.resetAppSettings()
        assertTrue(p.autoAssignToMeFlow.first()); assertFalse(p.todayShowUpcomingWhenEmptyFlow.first())
        assertTrue(p.dueCountdownEnabledFlow.first()); assertEquals(3, p.postponementWarningThresholdFlow.first())
        assertTrue(p.peopleFeatureEnabledFlow.first()); assertTrue(p.projectsFeatureEnabledFlow.first()); assertTrue(p.tagsFeatureEnabledFlow.first())
        assertEquals(ThemeMode.SYSTEM, p.themeModeFlow.first()); assertEquals(1f, p.textScaleFlow.first())
        assertTrue(p.dailyAgendaEnabledFlow.first()); assertFalse(p.quietHoursEnabledFlow.first())
        assertEquals(9, p.defaultReminderHourFlow.first()); assertEquals(0, p.defaultReminderMinuteFlow.first())
        assertEquals("Synthetic person", p.userNameFlow.first()); assertTrue(p.appLockEnabledFlow.first())
        assertTrue(p.verifyAppLockPin("2468")); assertEquals("synthetic.invalid", p.sftpHostFlow.first())
        assertTrue(p.localBackupEnabledFlow.first())
    }
    @Test fun reminderChangesPersistBeforeSchedulingAndResetReconcilesExistingJobs() = isolated {
        val p = preferences
        var alarmSyncs = 0
        val scheduler = object : com.mj.yata.notification.TaskReminderScheduler {
            override suspend fun scheduleReminder(task: com.mj.yata.data.local.db.entity.TaskEntity) = Unit
            override fun scheduleReminderDelayed(task: com.mj.yata.data.local.db.entity.TaskEntity, delayMillis: Long) = Unit
            override fun cancelReminder(task: com.mj.yata.data.local.db.entity.TaskEntity) = Unit
            override fun cancelReminder(taskId: String) = Unit
            override suspend fun syncReminders(tasks: List<com.mj.yata.data.local.db.entity.TaskEntity>) { alarmSyncs++ }
        }
        val agendas = mutableListOf<Triple<Boolean, Int, Int>>()
        val nudges = mutableListOf<Boolean>()
        val background = object : com.mj.yata.notification.ReminderBackgroundScheduler {
            override fun dailyAgenda(enabled: Boolean, hour: Int, minute: Int) {
                runBlocking {
                    assertEquals(enabled, p.dailyAgendaEnabledFlow.first())
                    assertEquals(hour, p.dailyAgendaHourFlow.first()); assertEquals(minute, p.dailyAgendaMinuteFlow.first())
                }
                agendas += Triple(enabled, hour, minute)
            }
            override fun overdueNudges(enabled: Boolean) {
                runBlocking { assertEquals(enabled, p.overdueNudgesEnabledFlow.first()) }
                nudges += enabled
            }
        }
        val repository = java.lang.reflect.Proxy.newProxyInstance(
            com.mj.yata.domain.repository.YataRepository::class.java.classLoader,
            arrayOf(com.mj.yata.domain.repository.YataRepository::class.java)
        ) { _, method, _ ->
            check(method.name == "getTasks") { "Unexpected repository call: ${method.name}" }
            flowOf(emptyList<com.mj.yata.domain.model.Task>())
        } as com.mj.yata.domain.repository.YataRepository
        val operations = com.mj.yata.domain.usecase.ReminderSettingsOperations(p, repository, scheduler, background)
        operations.setDailyAgendaEnabled(false)
        operations.setDailyAgendaTime(6, 15)
        assertEquals(Triple(false, 6, 15), agendas.last())
        operations.setDailyAgendaEnabled(true)
        assertEquals(Triple(true, 6, 15), agendas.last())
        val previous = agendas.size
        operations.setDailyAgendaEnabled(true); operations.setDailyAgendaTime(6, 15)
        assertEquals(previous, agendas.size)
        operations.setOverdueNudgesEnabled(false)
        operations.setDefaultReminderTime(8, 0)
        val previousSyncs = alarmSyncs
        operations.setDefaultReminderTime(8, 0)
        assertEquals(previousSyncs, alarmSyncs)
        operations.resetAppSettings()
        assertEquals(Triple(true, 7, 30), agendas.last())
        assertEquals(true, nudges.last())
        assertEquals(previousSyncs + 1, alarmSyncs)
    }

}
