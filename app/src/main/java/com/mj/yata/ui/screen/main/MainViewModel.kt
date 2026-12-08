package com.mj.yata.ui.screen.main

import com.mj.yata.domain.model.receivedDateEnabledFor
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mj.yata.R
import com.mj.yata.data.backup.BackupDiff
import com.mj.yata.data.local.crash.CrashLogCluster
import com.mj.yata.data.local.crash.CrashLogEntry
import com.mj.yata.data.local.crash.CrashLogStore
import com.mj.yata.data.local.datastore.UserPreferences
import com.mj.yata.data.local.operationhistory.OperationHistoryEntry
import com.mj.yata.data.local.operationhistory.OperationHistoryStore
import com.mj.yata.data.github.GitHubApiBase
import com.mj.yata.data.github.GitHubNotFoundException
import com.mj.yata.data.github.GitHubConfigTransfer
import com.mj.yata.data.github.GitHubConfigTransferPayload
import com.mj.yata.data.github.HttpGitHubApi
import com.mj.yata.data.github.requirePrivateWriteAccess
import com.mj.yata.data.sftp.RemoteBackupCredentialsStore
import com.mj.yata.data.sftp.SftpConnectionTestResult
import com.mj.yata.domain.model.*
import com.mj.yata.domain.repository.YataRepository
import com.mj.yata.domain.sync.RestorePoint
import com.mj.yata.domain.usecase.BackupOperations
import com.mj.yata.domain.usecase.TaskOperations
import com.mj.yata.util.AnalyticsPeriod
import com.mj.yata.util.AnalyticsUiState
import com.mj.yata.util.AnalyticsUtils
import com.mj.yata.util.AppLanguageController
import com.mj.yata.util.capitalizeTaskSentence
import com.mj.yata.ui.error.AppErrorBus
import com.mj.yata.ui.sheets.NewTaskDraft
import com.mj.yata.util.NaturalLanguageParser
import com.mj.yata.util.initialsFor
import com.mj.yata.util.withParsedQuickAdd
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject

data class MarkdownImportStatus(
    val sessionId: String,
    val running: Boolean = false,
    val imported: Boolean = false,
    val failed: Boolean = false
)

enum class WelcomeSetupPreset {
    SIMPLE_LIST,
    PERSONAL_PRODUCTIVITY,
    TEAM_PROJECTS
}

@HiltViewModel
class MainViewModel @Inject constructor(
    private val repository: YataRepository,
    private val userPreferences: UserPreferences,
    private val taskOperations: TaskOperations,
    private val reminderSettingsOperations: com.mj.yata.domain.usecase.ReminderSettingsOperations,
    private val focusTimerOperations: com.mj.yata.domain.usecase.FocusTimerOperations,
    private val backupOperations: BackupOperations,
    private val errorBus: AppErrorBus,
    private val undoBus: com.mj.yata.ui.undo.AppUndoBus,
    private val crashLogStore: CrashLogStore,
    private val operationHistoryStore: OperationHistoryStore,
    private val remoteBackupCredentialsStore: RemoteBackupCredentialsStore
) : ViewModel() {

    /**
     * Every write path below runs through this instead of `viewModelScope.launch` directly.
     * These coroutines all end in a Room call, and Room throws for reasons that are not bugs and
     * not preventable from here — a foreign-key violation from a row deleted on another thread,
     * a full disk, `SQLiteDiskIOException` on failing storage. Uncaught in a bare `launch`, each
     * of those reaches the thread's uncaught handler and kills the app, turning a failed save
     * into a crash on the most common actions in the app (add task, add person).
     *
     * Caught, the operation is simply lost and the user is told so, which is recoverable — they
     * can retry. CancellationException is rethrown so normal scope teardown still cancels
     * children rather than being reported as a failure.
     */
    private fun safeLaunch(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e("MainViewModel", "Operation failed", t)
                // Recorded as non-fatal. These used to take the app down; now that they don't,
                // the stack trace would otherwise exist only in logcat — i.e. be gone by the time
                // anyone noticed the save silently failed. Written on the IO dispatcher, unlike
                // the uncaught-handler path which has to be synchronous: safeLaunch runs on the
                // main thread and this is still a file write, rare error path or not.
                val failedOn = Thread.currentThread().name
                withContext(Dispatchers.IO) { crashLogStore.record(t, failedOn, fatal = false) }
                errorBus.emit(R.string.error_action_failed)
            }
        }
    }

    /**
     * Crash history for `Screen.CrashLog`. Backed by files rather than Room or DataStore, so there
     * is nothing to observe — the screen calls [refreshCrashLogs] when it opens and after each
     * mutation instead of this updating itself.
     */
    private val _crashLogs = MutableStateFlow<List<CrashLogEntry>>(emptyList())
    val crashLogs: StateFlow<List<CrashLogEntry>> = _crashLogs.asStateFlow()
    private val _crashClusters = MutableStateFlow<List<CrashLogCluster>>(emptyList())
    val crashClusters: StateFlow<List<CrashLogCluster>> = _crashClusters.asStateFlow()
    private val _operationHistory = MutableStateFlow<List<OperationHistoryEntry>>(emptyList())
    val operationHistory: StateFlow<List<OperationHistoryEntry>> = _operationHistory.asStateFlow()

    fun refreshCrashLogs() {
        safeLaunch {
            val entries = withContext(Dispatchers.IO) { crashLogStore.list() }
            val clusters = withContext(Dispatchers.IO) { crashLogStore.listClusters() }
            _crashLogs.value = entries
            _crashClusters.value = clusters
            refreshOperationHistory()
        }
    }

    fun refreshOperationHistory() {
        safeLaunch {
            val entries = withContext(Dispatchers.IO) { operationHistoryStore.list() }
            _operationHistory.value = entries
        }
    }

    fun clearOperationHistory() {
        safeLaunch {
            withContext(Dispatchers.IO) { operationHistoryStore.clear() }
            refreshOperationHistory()
        }
    }

    /** Full report text for one entry, read off the main thread. */
    suspend fun readCrashLog(id: String): String = withContext(Dispatchers.IO) { crashLogStore.read(id) }

    fun deleteCrashLog(id: String) {
        safeLaunch {
            withContext(Dispatchers.IO) { crashLogStore.delete(id) }
            refreshCrashLogs()
        }
    }

    fun clearCrashLogs() {
        safeLaunch {
            withContext(Dispatchers.IO) { crashLogStore.clear() }
            refreshCrashLogs()
        }
    }

    init {
        safeLaunch {
            repository.seedInitialDataIfNeeded()
            repository.purgeOldTrash()
            repository.autoArchiveOldCompleted()
            syncMePersonPhotoWithProfile()
            // A device with no local edit would otherwise wait for the periodic worker before it
            // sees another device's changes. Opening the app is the natural low-cost pull trigger.
            backupOperations.syncSelfHostedIfConfigured()
        }
    }

    /**
     * One-time reconciliation on startup: the "me" [Person] row (used for assignee avatars
     * everywhere — task rows, PersonDetailScreen, mentions) is seeded once with `photoUri = null`
     * and was never kept in sync with the profile photo saved in Settings, which lives separately
     * in DataStore. Anyone who set a profile picture before this fix has a "me" row that still
     * shows initials instead of it. [setUserPhotoUri] keeps the two in sync going forward; this
     * catches everyone who set theirs before that existed.
     */
    private suspend fun syncMePersonPhotoWithProfile() {
        val targetUri = userPreferences.userPhotoUriFlow.first()
        val me = repository.getPeople().first().find { it.isMe } ?: return
        if (me.photoUri != targetUri) {
            repository.upsertPerson(me.copy(photoUri = targetUri))
        }
    }

data class SettingsUiState(
    val isLoaded: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val appFont: AppFont = AppFont.INTER,
    val userName: String = "",
    val userEmail: String = "",
    val userPhotoUri: String? = null,
    val defaultListId: String = "",
    val defaultProjectId: String = "",
    val defaultTagIds: Set<String> = emptySet(),
    val defaultEstimateMinutes: Int? = null,
    val startOfWeekSunday: Boolean = true,
    val defaultReminderHour: Int = 9,
    val defaultReminderMinute: Int = 0,
    val reduceMotionEnabled: Boolean = false,
    val motionMode: MotionMode = MotionMode.FULL,
    val enhancedM3ThemingEnabled: Boolean = false,
    val floatingBottomNavEnabled: Boolean = false,
    val bottomNavLabelsEnabled: Boolean = true,
    val textScale: Float = 1.0f,
    val taskRowDensity: TaskRowDensity = TaskRowDensity.COMFORTABLE,
    val hapticsEnabled: Boolean = true,
    val taskSwipeActionsEnabled: Boolean = true,
    val completionSoundEnabled: Boolean = true,
    val appLockEnabled: Boolean = false,
    val appLockPinSet: Boolean = false,
    val appLockTimeoutMinutes: Int = 0,
    val todayTabEnabled: Boolean = true,
    val upcomingTabEnabled: Boolean = true,
    val fabPosition: FabPosition = FabPosition.RIGHT,
    val uiScale: Float = 1.0f,
    val dynamicColorEnabled: Boolean = true,
    val peopleFeatureEnabled: Boolean = true,
    val tagsFeatureEnabled: Boolean = true,
    val projectsFeatureEnabled: Boolean = true,
    val lists: List<YataList> = emptyList(),
    val activeProjects: List<Project> = emptyList(),
    val tags: List<Tag> = emptyList(),
    val backupIntervalMinutes: Long = 1440L,
    val localBackupEnabled: Boolean = false,
    val localBackupLastAt: Long? = null,
    val sftpBackupEnabled: Boolean = false,
    val sftpHost: String = "",
    val sftpPort: Int = 22,
    val sftpUsername: String = "",
    val sftpAuthMethod: String = "PASSWORD",
    val sftpRemoteDir: String = "/yata-backups",
    val sftpIntervalMinutes: Long = 1440L,
    val sftpLastBackupAt: Long? = null,
    val sftpHostKeyFingerprint: String? = null,
    val remoteBackupProtocol: com.mj.yata.domain.model.RemoteBackupProtocol = com.mj.yata.domain.model.RemoteBackupProtocol.SFTP,
    val ftpUseTls: Boolean = true,
    val ftpStrictTls: Boolean = false,
    val sftpKeepCount: Int = 5,
    val githubOwner: String = "",
    val githubRepo: String = "",
    val githubBranch: String = "",
    val githubApiBase: String = "https://api.github.com",
    val githubTokenExpiresAt: Long? = null,
    val githubLastHeadSha: String? = null,
    val dateAliasDefinitions: Set<String> = emptySet(),
    val savedThemePresetDefinitions: Set<String> = emptySet(),
    val taskerIntegrationEnabled: Boolean = false,
    val todayRemainingCount: Int = 0
)

data class GitHubConfigTransferSummary(
    val owner: String,
    val repo: String,
    val branch: String,
    val apiBase: String,
    val hasBackupPassphrase: Boolean
) {
    val repoLabel: String = "$owner/$repo"
}

data class MainScreenUiState(
    val tasks: List<Task> = emptyList(),
    val projects: List<Project> = emptyList(),
    val activeProjects: List<Project> = emptyList(),
    val lists: List<YataList> = emptyList(),
    val people: List<Person> = emptyList(),
    val activePeople: List<Person> = emptyList(),
    val tags: List<Tag> = emptyList(),
    val tagGroups: List<TagGroup> = emptyList(),
    val personGroups: List<PersonGroup> = emptyList(),
    val projectGroups: List<ProjectGroup> = emptyList(),
    val userName: String = "",
    val userEmail: String = "",
    val userPhotoUri: String? = null,
    val startOfWeekSunday: Boolean = true,
    val peopleFeatureEnabled: Boolean = true,
    val tagsFeatureEnabled: Boolean = true,
    val projectsFeatureEnabled: Boolean = true,
    val taskRowDensity: TaskRowDensity = TaskRowDensity.COMFORTABLE,
    val todayTabEnabled: Boolean = true,
    val upcomingTabEnabled: Boolean = true,
    val fabPosition: FabPosition = FabPosition.RIGHT,
    val hideCompletedToday: Boolean = false,
    val todayRemainingCount: Int = 0
)

data class InboxTaskUiModel(
    val task: Task,
    val list: YataList?,
    val assignees: List<Person>,
    val tags: List<Tag>
)

data class InboxUiState(
    val rows: List<InboxTaskUiModel> = emptyList(),
    val lists: List<YataList> = emptyList(),
    val projects: List<Project> = emptyList(),
    val myPerson: Person? = null,
    val missingDueCount: Int = 0,
    val missingEstimateCount: Int = 0,
    val missingHomeCount: Int = 0,
    val missingOwnerCount: Int = 0,
    val peopleFeatureEnabled: Boolean = true,
    val tagsFeatureEnabled: Boolean = true,
    val projectsFeatureEnabled: Boolean = true,
    val taskRowDensity: TaskRowDensity = TaskRowDensity.COMFORTABLE,
    val todayTabEnabled: Boolean = true,
    val upcomingTabEnabled: Boolean = true,
    val todayRemainingCount: Int = 0
)

data class RecurringTaskUiModel(
    val task: Task,
    val list: YataList?,
    val assignees: List<Person>,
    val tags: List<Tag>
)

data class RecurringTasksUiState(
    val rows: List<RecurringTaskUiModel> = emptyList(),
    val dueSoonCount: Int = 0,
    val noDueCount: Int = 0,
    val peopleFeatureEnabled: Boolean = true,
    val tagsFeatureEnabled: Boolean = true,
    val projectsFeatureEnabled: Boolean = true,
    val taskRowDensity: TaskRowDensity = TaskRowDensity.COMFORTABLE,
    val todayTabEnabled: Boolean = true,
    val upcomingTabEnabled: Boolean = true,
    val todayRemainingCount: Int = 0
)

private data class SettingsProfileState(
    val themeMode: ThemeMode,
    val appFont: AppFont,
    val userName: String,
    val userEmail: String,
    val userPhotoUri: String?
)

private data class SettingsReminderState(
    val defaultListId: String,
    val defaultProjectId: String,
    val defaultTagIds: Set<String>,
    val defaultEstimateMinutes: Int?,
    val startOfWeekSunday: Boolean,
    val defaultReminderHour: Int,
    val defaultReminderMinute: Int
)

// The theme-schedule times that used to pad these two out went with the SCHEDULED theme mode when
// it was replaced by AMOLED — they were still being read from DataStore and carried all the way
// into the settings state, where nothing had looked at them since. Dropping them collapses the
// nested combine that only existed to fit them within combine's five-flow limit.
private data class SettingsDisplayState(
    val reduceMotionEnabled: Boolean,
    val motionMode: MotionMode,
    val enhancedM3ThemingEnabled: Boolean,
    val floatingBottomNavEnabled: Boolean,
    val bottomNavLabelsEnabled: Boolean,
    val textScale: Float
)

private data class SettingsFeatureState(
    val taskRowDensity: TaskRowDensity,
    val hapticsEnabled: Boolean,
    val taskSwipeActionsEnabled: Boolean,
    val completionSoundEnabled: Boolean,
    val appLockEnabled: Boolean,
    val appLockPinSet: Boolean,
    val appLockTimeoutMinutes: Int,
    val todayTabEnabled: Boolean,
    val upcomingTabEnabled: Boolean,
    val fabPosition: FabPosition
)

private data class AppLockFlags(
    val hapticsEnabled: Boolean,
    val taskSwipeActionsEnabled: Boolean,
    val completionSoundEnabled: Boolean,
    val appLockEnabled: Boolean,
    val appLockPinSet: Boolean,
    val appLockTimeoutMinutes: Int
)

private data class SettingsVisualFeatureState(
    val uiScale: Float,
    val dynamicColorEnabled: Boolean,
    val peopleFeatureEnabled: Boolean,
    val tagsFeatureEnabled: Boolean,
    val projectsFeatureEnabled: Boolean
)

private data class SettingsBackupState(
    val lists: List<YataList>,
    val activeProjects: List<Project>,
    val tags: List<Tag>,
    val backupIntervalMinutes: Long,
    val localBackupEnabled: Boolean,
    val localBackupLastAt: Long?
)

// Split across two nested groups (rather than one) purely because there are 9 SFTP fields and
// combine's direct-lambda overload tops out at 5 — same reason SettingsBackupState/
// SettingsCloudScheduleState are split from each other.
private data class SftpConfigState(
    val sftpBackupEnabled: Boolean,
    val sftpHost: String,
    val sftpPort: Int,
    val sftpUsername: String,
    val sftpAuthMethod: String
)

private data class SftpStatusState(
    val sftpRemoteDir: String,
    val sftpIntervalMinutes: Long,
    val sftpLastBackupAt: Long?,
    val sftpHostKeyFingerprint: String?
)

private data class RemoteBackupProtocolState(
    val remoteBackupProtocol: com.mj.yata.domain.model.RemoteBackupProtocol,
    val ftpUseTls: Boolean,
    val ftpStrictTls: Boolean,
    val sftpKeepCount: Int
)

private data class GitHubSettingsState(
    val owner: String,
    val repo: String,
    val branch: String,
    val apiBase: String,
    val tokenExpiresAt: Long?,
    val lastHeadSha: String?
)

private data class SftpSettingsState(
    val config: SftpConfigState,
    val status: SftpStatusState,
    val protocol: RemoteBackupProtocolState,
    val github: GitHubSettingsState
)

private data class SettingsPortState(
    val dateAliasDefinitions: Set<String>,
    val savedThemePresetDefinitions: Set<String>,
    val taskerIntegrationEnabled: Boolean
)

private data class SettingsCoreState(
    val profile: SettingsProfileState,
    val reminder: SettingsReminderState,
    val display: SettingsDisplayState,
    val feature: SettingsFeatureState,
    val visualFeature: SettingsVisualFeatureState
)

private data class MainDataState(
    val tasks: List<Task>,
    val projects: List<Project>,
    val activeProjects: List<Project>,
    val lists: List<YataList>,
    val people: List<Person>
)

private data class MainExtraDataState(
    val activePeople: List<Person>,
    val tags: List<Tag>,
    val tagGroups: List<TagGroup>,
    val personGroups: List<PersonGroup>,
    val projectGroups: List<ProjectGroup>
)

private data class MainProfileState(
    val userName: String,
    val userEmail: String,
    val userPhotoUri: String?,
    val startOfWeekSunday: Boolean
)

private data class MainFeatureState(
    val peopleFeatureEnabled: Boolean,
    val tagsFeatureEnabled: Boolean,
    val projectsFeatureEnabled: Boolean,
    val taskRowDensity: TaskRowDensity,
    val todayTabEnabled: Boolean
)

private data class MainNavigationState(
    val upcomingTabEnabled: Boolean,
    val fabPosition: FabPosition,
    val hideCompletedToday: Boolean,
    val todayRemainingCount: Int
)

private data class TaskListsSourceState(
    val tasks: List<Task>,
    val lists: List<YataList>,
    val projects: List<Project>,
    val people: List<Person>,
    val tags: List<Tag>
)

private data class LightweightFeatureState(
    val peopleFeatureEnabled: Boolean,
    val tagsFeatureEnabled: Boolean,
    val projectsFeatureEnabled: Boolean,
    val taskRowDensity: TaskRowDensity,
    val todayTabEnabled: Boolean,
    val upcomingTabEnabled: Boolean,
    val todayRemainingCount: Int
)

data class PostponementWarning(
    val taskTitle: String,
    val postponementCount: Int
)

data class WeekendRescheduleWarning(
    val taskTitle: String,
    val dayLabel: String,
    val isHoliday: Boolean = false
)

    // Data streams
    //
    // The five core streams are shared (replay = 1) before being turned into StateFlows, so that
    // [initialDataLoaded] below can wait on the same upstream Room subscription the UI uses. It
    // used to subscribe to fresh repository flows of its own, which ran the full tasks query
    // (relations, subtasks and all) plus the other four a second time on every cold start, on the
    // critical path to first frame. The shared flow has no seed value, so `first()` on it still
    // waits for Room's real first emission exactly as before. Its 5s stop timeout covers the
    // window between that `first()` finishing and the UI's own collector arriving.
    private val tasksSource = repository.getTasks().shareCore()
    private val projectsSource = repository.getProjects().shareCore()
    private val listsSource = repository.getLists().shareCore()
    private val peopleSource = repository.getPeople().shareCore()
    private val tagsSource = repository.getTags().shareCore()

    private fun <T> Flow<T>.shareCore(): SharedFlow<T> =
        shareIn(viewModelScope, SharingStarted.WhileSubscribed(5000), replay = 1)

    val tasks: StateFlow<List<Task>> = tasksSource
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Null means duplicate checking has not received its first database snapshot yet.
    val markdownExistingTasks: StateFlow<List<Task>?> = tasksSource.map<List<Task>, List<Task>?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _postponementWarnings = MutableSharedFlow<PostponementWarning>()
    val postponementWarnings: SharedFlow<PostponementWarning> = _postponementWarnings.asSharedFlow()

    private val _weekendRescheduleWarnings = MutableSharedFlow<WeekendRescheduleWarning>()
    val weekendRescheduleWarnings: SharedFlow<WeekendRescheduleWarning> = _weekendRescheduleWarnings.asSharedFlow()

    val projects: StateFlow<List<Project>> = projectsSource
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Active/archived splits are filtered from the shared source rather than queried separately,
    // so a write to the table re-runs one Room query instead of three.
    val activeProjects: StateFlow<List<Project>> = projectsSource.map { all -> all.filter { !it.archived } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val archivedProjects: StateFlow<List<Project>> = projectsSource.map { all -> all.filter { it.archived } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val lists: StateFlow<List<YataList>> = listsSource
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val people: StateFlow<List<Person>> = peopleSource
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activePeople: StateFlow<List<Person>> = peopleSource.map { all -> all.filter { !it.archived } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val archivedPeople: StateFlow<List<Person>> = peopleSource.map { all -> all.filter { it.archived } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tags: StateFlow<List<Tag>> = tagsSource
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tagGroups: StateFlow<List<TagGroup>> = repository.getTagGroups()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val personGroups: StateFlow<List<PersonGroup>> = repository.getPersonGroups()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val projectGroups: StateFlow<List<ProjectGroup>> = repository.getProjectGroups()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _initialDataLoaded = MutableStateFlow(false)

    /**
     * True once the core lists have all received their first real Room emission. [tasks] and
     * friends above start at `emptyList()` as their [stateIn] seed, indistinguishable from a
     * genuinely empty list - so on cold start every tab briefly rendered its "nothing here" empty
     * state (with icon pulse) before Room's first query result replaced it. Tabs gate their empty
     * state on this instead, showing a loading skeleton until the real data lands.
     *
     * Subscribes to the seedless shared sources rather than the [tasks]/[projects]/etc.
     * [StateFlow]s above: those start at `emptyList()`, so collecting them here first would just
     * observe that seed instead of waiting for it to be replaced.
     */
    val initialDataLoaded: StateFlow<Boolean> = _initialDataLoaded.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                tasksSource,
                projectsSource,
                listsSource,
                peopleSource,
                tagsSource
            ) { _, _, _, _, _ -> Unit }.first()
            _initialDataLoaded.value = true
        }
    }

    /** Today's remaining (due, incomplete) task count — the badge shown on every bottom nav bar,
     * and consumed by [settingsUiState]/[mainScreenUiState] below instead of each recomputing it
     * independently (one of those inline copies had drifted and was missing the
     * hiddenFromMainTaskProjectIds() filter the others apply). Declared early (uses the raw
     * repository flows, not the [projects]/[lists] StateFlow properties, which are declared
     * later) so it's available to both of those combine chains.
     *
     * Uses the same Task.isActionableToday predicate (plus both container exclusions) as the
     * Today tab and the home-screen widgets — this one had drifted from *them* too, checking only
     * project exclusion and neither deferral nor waiting-on, so the badge could show a count the
     * Today screen it links to didn't actually list. */
    private data class NonWorkingDayContext(
        val weekendDays: Set<String>,
        val holidays: List<Holiday>,
        val enabled: Boolean
    )

    private data class TodayCountInputs(
        val tasks: List<Task>,
        val projects: List<Project>,
        val lists: List<YataList>,
        val people: List<Person>,
        val today: java.time.LocalDate
    )

    private val nonWorkingDayContext: Flow<NonWorkingDayContext> = combine(
        userPreferences.weekendDaysFlow,
        userPreferences.holidaysFlow,
        userPreferences.observeNonWorkingDaysFlow
    ) { weekendDays, holidaysRaw, enabled ->
        NonWorkingDayContext(weekendDays, holidaysRaw.mapNotNull(Holiday::decode), enabled)
    }

    val todayRemainingCount: StateFlow<Int> = combine(
        combine(
            tasks,
            projects,
            lists,
            people,
            com.mj.yata.util.AppClock.todayFlow
        ) { list, projectList, listList, peopleList, today ->
            TodayCountInputs(list, projectList, listList, peopleList, today)
        },
        nonWorkingDayContext
    ) { inputs, nonWorkingDays ->
        val todayStr = inputs.today.toString()
        val nowMillis = System.currentTimeMillis()
        val myId = inputs.people.firstOrNull { it.isMe }?.id
        val excludedProjectIds = inputs.projects.hiddenFromMainTaskProjectIds()
        val excludedListIds = inputs.lists.hiddenFromMainTaskListIds()
        inputs.tasks.count {
            it.isActionableToday(
                todayStr, nowMillis, myId,
                nonWorkingDays.weekendDays, nonWorkingDays.holidays, nonWorkingDays.enabled
            ) && it.projectId !in excludedProjectIds && it.listId !in excludedListIds
        }
    }.flowOn(Dispatchers.Default) // walks every live task on each emission — keep it off the UI thread
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val voiceRecognitionLanguage: StateFlow<String> = userPreferences.voiceRecognitionLanguageFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "default")

    private val _appLanguage = MutableStateFlow(AppLanguageController.current())
    val appLanguage: StateFlow<AppLanguage> = _appLanguage.asStateFlow()

    fun setAppLanguage(language: AppLanguage) {
        AppLanguageController.apply(language)
        _appLanguage.value = language
    }

    fun setVoiceRecognitionLanguage(lang: String) {
        safeLaunch {
            userPreferences.setVoiceRecognitionLanguage(lang)
        }
    }

    fun getTaskById(taskId: String): Flow<Task?> = repository.getTaskById(taskId)

    fun getTasksForList(listId: String): Flow<List<Task>> = repository.getTasksForList(listId)

    fun getTasksForProject(projectId: String): Flow<List<Task>> = repository.getTasksForProject(projectId)

    fun getTasksForPerson(personId: String): Flow<List<Task>> = repository.getTasksForPerson(personId)

    private val settingsCoreFlow = combine(
        combine(
            userPreferences.themeModeFlow,
            userPreferences.appFontFlow,
            userPreferences.userNameFlow,
            userPreferences.userEmailFlow,
            userPreferences.userPhotoUriFlow
        ) { themeMode, appFont, userName, userEmail, userPhotoUri ->
            SettingsProfileState(themeMode, appFont, userName, userEmail, userPhotoUri)
        },
        combine(
            combine(
                userPreferences.defaultListIdFlow,
                userPreferences.defaultProjectIdFlow,
                userPreferences.defaultTagIdsFlow,
                userPreferences.defaultEstimateMinutesFlow
            ) { defaultListId, defaultProjectId, defaultTagIds, defaultEstimateMinutes ->
                SettingsReminderState(
                    defaultListId = defaultListId,
                    defaultProjectId = defaultProjectId,
                    defaultTagIds = defaultTagIds,
                    defaultEstimateMinutes = defaultEstimateMinutes,
                    startOfWeekSunday = true,
                    defaultReminderHour = 9,
                    defaultReminderMinute = 0
                )
            },
            userPreferences.startOfWeekSundayFlow,
            userPreferences.defaultReminderHourFlow,
            userPreferences.defaultReminderMinuteFlow
        ) { defaults, startOfWeekSunday, defaultReminderHour, defaultReminderMinute ->
            defaults.copy(
                startOfWeekSunday = startOfWeekSunday,
                defaultReminderHour = defaultReminderHour,
                defaultReminderMinute = defaultReminderMinute
            )
        },
        combine(
            combine(
                userPreferences.motionModeFlow,
                userPreferences.reduceMotionEnabledFlow
            ) { motionMode, reduceMotion -> motionMode to reduceMotion },
            userPreferences.enhancedM3ThemingEnabledFlow,
            userPreferences.floatingBottomNavEnabledFlow,
            userPreferences.bottomNavLabelsEnabledFlow,
            userPreferences.textScaleFlow
        ) { motion, enhancedM3, floatingNav, bottomNavLabels, textScale ->
            SettingsDisplayState(motion.second, motion.first, enhancedM3, floatingNav, bottomNavLabels, textScale)
        },
        combine(
            userPreferences.taskRowDensityFlow,
            combine(
                userPreferences.hapticsEnabledFlow,
                userPreferences.taskSwipeActionsEnabledFlow,
                userPreferences.completionSoundEnabledFlow,
                combine(
                    userPreferences.appLockEnabledFlow,
                    userPreferences.appLockPinSetFlow,
                    userPreferences.appLockTimeoutMinutesFlow
                ) { appLockEnabled, appLockPinSet, appLockTimeoutMinutes ->
                    Triple(appLockEnabled, appLockPinSet, appLockTimeoutMinutes)
                }
            ) { hapticsEnabled, taskSwipeActionsEnabled, completionSoundEnabled, appLockDetails ->
                AppLockFlags(
                    hapticsEnabled,
                    taskSwipeActionsEnabled,
                    completionSoundEnabled,
                    appLockDetails.first,
                    appLockDetails.second,
                    appLockDetails.third
                )
            },
            userPreferences.todayTabEnabledFlow,
            userPreferences.upcomingTabEnabledFlow,
            userPreferences.fabPositionFlow
        ) { taskRowDensity, appLockFlags, todayTabEnabled, upcomingTabEnabled, fabPosition ->
            SettingsFeatureState(
                taskRowDensity,
                appLockFlags.hapticsEnabled,
                appLockFlags.taskSwipeActionsEnabled,
                appLockFlags.completionSoundEnabled,
                appLockFlags.appLockEnabled,
                appLockFlags.appLockPinSet,
                appLockFlags.appLockTimeoutMinutes,
                todayTabEnabled,
                upcomingTabEnabled,
                fabPosition
            )
        },
        combine(
            userPreferences.uiScaleFlow,
            userPreferences.dynamicColorEnabledFlow,
            userPreferences.peopleFeatureEnabledFlow,
            userPreferences.tagsFeatureEnabledFlow,
            userPreferences.projectsFeatureEnabledFlow
        ) { uiScale, dynamicColorEnabled, peopleFeatureEnabled, tagsFeatureEnabled, projectsFeatureEnabled ->
            SettingsVisualFeatureState(uiScale, dynamicColorEnabled, peopleFeatureEnabled, tagsFeatureEnabled, projectsFeatureEnabled)
        }
    ) { profile, reminder, display, feature, visualFeature ->
        SettingsCoreState(profile, reminder, display, feature, visualFeature)
    }

    val settingsUiState: StateFlow<SettingsUiState> = combine(
        settingsCoreFlow,
        combine(
            combine(lists, activeProjects, tags) { lists, activeProjects, tags ->
                Triple(lists, activeProjects, tags)
            },
            userPreferences.backupIntervalMinutesFlow,
            userPreferences.localBackupEnabledFlow,
            userPreferences.localBackupLastAtFlow
        ) { data, backupIntervalMinutes, localBackupEnabled, localBackupLastAt ->
            SettingsBackupState(
                lists = data.first,
                activeProjects = data.second,
                tags = data.third,
                backupIntervalMinutes = backupIntervalMinutes,
                localBackupEnabled = localBackupEnabled,
                localBackupLastAt = localBackupLastAt
            )
        },
        combine(
            combine(
                userPreferences.sftpBackupEnabledFlow,
                userPreferences.sftpHostFlow,
                userPreferences.sftpPortFlow,
                userPreferences.sftpUsernameFlow,
                userPreferences.sftpAuthMethodFlow
            ) { enabled, host, port, username, authMethod -> SftpConfigState(enabled, host, port, username, authMethod) },
            combine(
                userPreferences.sftpRemoteDirFlow,
                userPreferences.sftpIntervalMinutesFlow,
                userPreferences.sftpLastBackupAtFlow,
                userPreferences.sftpHostKeyFingerprintFlow
            ) { remoteDir, intervalMinutes, lastBackupAt, hostKeyFingerprint -> SftpStatusState(remoteDir, intervalMinutes, lastBackupAt, hostKeyFingerprint) },
            combine(
                userPreferences.remoteBackupProtocolFlow,
                userPreferences.ftpUseTlsFlow,
                userPreferences.ftpStrictTlsFlow,
                userPreferences.sftpKeepCountFlow
            ) { protocol, ftpUseTls, ftpStrictTls, keepCount ->
                RemoteBackupProtocolState(protocol, ftpUseTls, ftpStrictTls, keepCount)
            },
            combine(
                userPreferences.githubOwnerFlow,
                userPreferences.githubRepoFlow,
                userPreferences.githubBranchFlow,
                userPreferences.githubApiBaseFlow,
                combine(
                    userPreferences.githubTokenExpiresAtFlow,
                    userPreferences.githubLastHeadShaFlow
                ) { tokenExpiresAt, lastHeadSha -> tokenExpiresAt to lastHeadSha }
            ) { owner, repo, branch, apiBase, tokenState ->
                GitHubSettingsState(
                    owner = owner,
                    repo = repo,
                    branch = branch,
                    apiBase = apiBase,
                    tokenExpiresAt = tokenState.first,
                    lastHeadSha = tokenState.second
                )
            }
        ) { config, status, protocol, github -> SftpSettingsState(config, status, protocol, github) },
        combine(
            userPreferences.dateAliasDefinitionsFlow,
            userPreferences.savedThemePresetsFlow,
            userPreferences.taskerIntegrationEnabledFlow
        ) { dateAliases, savedPresets, taskerEnabled ->
            SettingsPortState(dateAliases, savedPresets, taskerEnabled)
        },
        todayRemainingCount
    ) { core, backup, sftp, ports, count ->
        SettingsUiState(
            isLoaded = true,
            themeMode = core.profile.themeMode,
            appFont = core.profile.appFont,
            userName = core.profile.userName,
            userEmail = core.profile.userEmail,
            userPhotoUri = core.profile.userPhotoUri,
            defaultListId = core.reminder.defaultListId,
            defaultProjectId = core.reminder.defaultProjectId,
            defaultTagIds = core.reminder.defaultTagIds,
            defaultEstimateMinutes = core.reminder.defaultEstimateMinutes,
            startOfWeekSunday = core.reminder.startOfWeekSunday,
            defaultReminderHour = core.reminder.defaultReminderHour,
            defaultReminderMinute = core.reminder.defaultReminderMinute,
            reduceMotionEnabled = core.display.reduceMotionEnabled,
            motionMode = core.display.motionMode,
            enhancedM3ThemingEnabled = core.display.enhancedM3ThemingEnabled,
            floatingBottomNavEnabled = core.display.floatingBottomNavEnabled,
            bottomNavLabelsEnabled = core.display.bottomNavLabelsEnabled,
            textScale = core.display.textScale,
            taskRowDensity = core.feature.taskRowDensity,
            hapticsEnabled = core.feature.hapticsEnabled,
            taskSwipeActionsEnabled = core.feature.taskSwipeActionsEnabled,
            completionSoundEnabled = core.feature.completionSoundEnabled,
            appLockEnabled = core.feature.appLockEnabled,
            appLockPinSet = core.feature.appLockPinSet,
            appLockTimeoutMinutes = core.feature.appLockTimeoutMinutes,
            todayTabEnabled = core.feature.todayTabEnabled,
            upcomingTabEnabled = core.feature.upcomingTabEnabled,
            fabPosition = core.feature.fabPosition,
            uiScale = core.visualFeature.uiScale,
            dynamicColorEnabled = core.visualFeature.dynamicColorEnabled,
            peopleFeatureEnabled = core.visualFeature.peopleFeatureEnabled,
            tagsFeatureEnabled = core.visualFeature.tagsFeatureEnabled,
            projectsFeatureEnabled = core.visualFeature.projectsFeatureEnabled,
            lists = backup.lists,
            activeProjects = backup.activeProjects,
            tags = backup.tags,
            backupIntervalMinutes = backup.backupIntervalMinutes,
            localBackupEnabled = backup.localBackupEnabled,
            localBackupLastAt = backup.localBackupLastAt,
            sftpBackupEnabled = sftp.config.sftpBackupEnabled,
            sftpHost = sftp.config.sftpHost,
            sftpPort = sftp.config.sftpPort,
            sftpUsername = sftp.config.sftpUsername,
            sftpAuthMethod = sftp.config.sftpAuthMethod,
            sftpRemoteDir = sftp.status.sftpRemoteDir,
            sftpIntervalMinutes = sftp.status.sftpIntervalMinutes,
            sftpLastBackupAt = sftp.status.sftpLastBackupAt,
            sftpHostKeyFingerprint = sftp.status.sftpHostKeyFingerprint,
            remoteBackupProtocol = sftp.protocol.remoteBackupProtocol,
            ftpUseTls = sftp.protocol.ftpUseTls,
            ftpStrictTls = sftp.protocol.ftpStrictTls,
            sftpKeepCount = sftp.protocol.sftpKeepCount,
            githubOwner = sftp.github.owner,
            githubRepo = sftp.github.repo,
            githubBranch = sftp.github.branch,
            githubApiBase = sftp.github.apiBase,
            githubTokenExpiresAt = sftp.github.tokenExpiresAt,
            githubLastHeadSha = sftp.github.lastHeadSha,
            dateAliasDefinitions = ports.dateAliasDefinitions,
            savedThemePresetDefinitions = ports.savedThemePresetDefinitions,
            taskerIntegrationEnabled = ports.taskerIntegrationEnabled,
            todayRemainingCount = count
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

    val mainScreenUiState: StateFlow<MainScreenUiState> = combine(
        combine(
            tasks,
            projects,
            activeProjects,
            lists,
            people
        ) { tasks, projects, activeProjects, lists, people ->
            MainDataState(tasks, projects, activeProjects, lists, people)
        },
        combine(
            activePeople,
            tags,
            tagGroups,
            personGroups,
            projectGroups
        ) { activePeople, tags, tagGroups, personGroups, projectGroups ->
            MainExtraDataState(activePeople, tags, tagGroups, personGroups, projectGroups)
        },
        combine(
            userPreferences.userNameFlow,
            userPreferences.userEmailFlow,
            userPreferences.userPhotoUriFlow,
            userPreferences.startOfWeekSundayFlow
        ) { userName, userEmail, userPhotoUri, startOfWeekSunday ->
            MainProfileState(userName, userEmail, userPhotoUri, startOfWeekSunday)
        },
        combine(
            userPreferences.peopleFeatureEnabledFlow,
            userPreferences.tagsFeatureEnabledFlow,
            userPreferences.projectsFeatureEnabledFlow,
            userPreferences.taskRowDensityFlow,
            userPreferences.todayTabEnabledFlow
        ) { peopleFeatureEnabled, tagsFeatureEnabled, projectsFeatureEnabled, taskRowDensity, todayTabEnabled ->
            MainFeatureState(peopleFeatureEnabled, tagsFeatureEnabled, projectsFeatureEnabled, taskRowDensity, todayTabEnabled)
        },
        combine(
            userPreferences.upcomingTabEnabledFlow,
            userPreferences.fabPositionFlow,
            userPreferences.hideCompletedTodayFlow,
            todayRemainingCount
        ) { upcomingTabEnabled, fabPosition, hideCompletedToday, todayCount ->
            MainNavigationState(upcomingTabEnabled, fabPosition, hideCompletedToday, todayCount)
        }
    ) { data, extraData, profile, feature, navigation ->
        MainScreenUiState(
            tasks = data.tasks,
            projects = data.projects,
            activeProjects = data.activeProjects,
            lists = data.lists,
            people = data.people,
            activePeople = extraData.activePeople,
            tags = extraData.tags,
            tagGroups = extraData.tagGroups,
            personGroups = extraData.personGroups,
            projectGroups = extraData.projectGroups,
            userName = profile.userName,
            userEmail = profile.userEmail,
            userPhotoUri = profile.userPhotoUri,
            startOfWeekSunday = profile.startOfWeekSunday,
            peopleFeatureEnabled = feature.peopleFeatureEnabled,
            tagsFeatureEnabled = feature.tagsFeatureEnabled,
            projectsFeatureEnabled = feature.projectsFeatureEnabled,
            taskRowDensity = feature.taskRowDensity,
            todayTabEnabled = feature.todayTabEnabled,
            upcomingTabEnabled = navigation.upcomingTabEnabled,
            fabPosition = navigation.fabPosition,
            hideCompletedToday = navigation.hideCompletedToday,
            todayRemainingCount = navigation.todayRemainingCount
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MainScreenUiState())

    private val analyticsPeriodFlow = MutableStateFlow(AnalyticsPeriod.WEEK)
    val analyticsPeriod: StateFlow<AnalyticsPeriod> = analyticsPeriodFlow.asStateFlow()

    fun setAnalyticsPeriod(period: AnalyticsPeriod) {
        analyticsPeriodFlow.value = period
    }

    /** Every Analytics-screen metric, computed off the UI thread in [AnalyticsUtils.computeUiState]
     * whenever the underlying data or the selected period changes — the screen only renders this. */
    val analyticsUiState: StateFlow<AnalyticsUiState> = combine(
        tasks, projects, people, tags, lists, analyticsPeriodFlow,
        userPreferences.weekendDaysFlow, userPreferences.holidaysFlow, userPreferences.observeNonWorkingDaysFlow,
        userPreferences.peopleFeatureEnabledFlow
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        AnalyticsUtils.computeUiState(
            tasks = values[0] as List<Task>,
            projects = values[1] as List<Project>,
            people = values[2] as List<Person>,
            tags = values[3] as List<Tag>,
            lists = values[4] as List<YataList>,
            period = values[5] as AnalyticsPeriod,
            weekendDays = values[6] as Set<String>,
            holidays = (values[7] as Set<String>).mapNotNull(Holiday::decode),
            observeNonWorkingDays = values[8] as Boolean,
            peopleEnabled = values[9] as Boolean
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AnalyticsUiState())

    // Preferences
    val themeMode: StateFlow<ThemeMode> = userPreferences.themeModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ThemeMode.SYSTEM)

    val appFont: StateFlow<AppFont> = userPreferences.appFontFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppFont.INTER)

    // Standalone rather than folded into SettingsUiState: that state is assembled by a combine of
    // combines that is already at arity, and these are only read by the two sliders.
    val colorIntensity: StateFlow<com.mj.yata.domain.model.ColorIntensity> = userPreferences.colorIntensityFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.mj.yata.domain.model.ColorIntensity.NORMAL)

    val backgroundTint: StateFlow<com.mj.yata.domain.model.BackgroundTint> = userPreferences.backgroundTintFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.mj.yata.domain.model.BackgroundTint.SOFT)

    val taskCardBackground: StateFlow<Boolean> = userPreferences.taskCardBackgroundFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val userName: StateFlow<String> = userPreferences.userNameFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val userEmail: StateFlow<String> = userPreferences.userEmailFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val userPhotoUri: StateFlow<String?> = userPreferences.userPhotoUriFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val defaultListId: StateFlow<String> = userPreferences.defaultListIdFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val defaultProjectId: StateFlow<String> = userPreferences.defaultProjectIdFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val defaultTagIds: StateFlow<Set<String>> = userPreferences.defaultTagIdsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val defaultEstimateMinutes: StateFlow<Int?> = userPreferences.defaultEstimateMinutesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val startOfWeekSunday: StateFlow<Boolean> = userPreferences.startOfWeekSundayFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val defaultReminderHour: StateFlow<Int> = userPreferences.defaultReminderHourFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 9)

    val defaultReminderMinute: StateFlow<Int> = userPreferences.defaultReminderMinuteFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val uiScale: StateFlow<Float> = userPreferences.uiScaleFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1.0f)

    val dynamicColorEnabled: StateFlow<Boolean> = userPreferences.dynamicColorEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    // New-task defaults, applied by NewTaskSheet when nothing more specific overrides them.
    val defaultDueDate: StateFlow<com.mj.yata.domain.model.DefaultDueDate> = userPreferences.defaultDueDateFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.mj.yata.domain.model.DefaultDueDate.TODAY)

    val defaultPriority: StateFlow<String> = userPreferences.defaultPriorityFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "none")

    val postponementWarningThreshold: StateFlow<Int> = userPreferences.postponementWarningThresholdFlow
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            DEFAULT_POSTPONEMENT_WARNING_THRESHOLD
        )

    val weekendDays: StateFlow<Set<String>> = userPreferences.weekendDaysFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DEFAULT_WEEKEND_DAYS)

    val holidays: StateFlow<Set<String>> = userPreferences.holidaysFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val observeNonWorkingDays: StateFlow<Boolean> = userPreferences.observeNonWorkingDaysFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val subtaskCompletionAction: StateFlow<com.mj.yata.domain.model.SubtaskCompletionAction> =
        userPreferences.subtaskCompletionActionFlow
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                com.mj.yata.domain.model.SubtaskCompletionAction.ASK
            )

    val trashRetentionDays: StateFlow<Int> = userPreferences.trashRetentionDaysFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 30)

    val autoArchiveDays: StateFlow<Int> = userPreferences.autoArchiveDaysFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val dailyAgendaEnabled: StateFlow<Boolean> = userPreferences.dailyAgendaEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val dailyAgendaHour: StateFlow<Int> = userPreferences.dailyAgendaHourFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 7)

    val dailyAgendaMinute: StateFlow<Int> = userPreferences.dailyAgendaMinuteFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 30)

    val overdueNudgesEnabled: StateFlow<Boolean> = userPreferences.overdueNudgesEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val quietHoursEnabled: StateFlow<Boolean> = userPreferences.quietHoursEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val quietHoursStartHour: StateFlow<Int> = userPreferences.quietHoursStartHourFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 22)

    val quietHoursStartMinute: StateFlow<Int> = userPreferences.quietHoursStartMinuteFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val quietHoursEndHour: StateFlow<Int> = userPreferences.quietHoursEndHourFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 7)

    val quietHoursEndMinute: StateFlow<Int> = userPreferences.quietHoursEndMinuteFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val undoWindowSeconds: StateFlow<Int> = userPreferences.undoWindowSecondsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 4)

    val snoozeTonightHour: StateFlow<Int> = userPreferences.snoozeTonightHourFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 18)
    val snoozeTonightMinute: StateFlow<Int> = userPreferences.snoozeTonightMinuteFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
    val snoozeTomorrowHour: StateFlow<Int> = userPreferences.snoozeTomorrowHourFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 9)
    val snoozeTomorrowMinute: StateFlow<Int> = userPreferences.snoozeTomorrowMinuteFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val swipeRightAction: StateFlow<com.mj.yata.domain.model.SwipeAction> = userPreferences.swipeRightActionFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.mj.yata.domain.model.SwipeAction.COMPLETE)
    val swipeLeftAction: StateFlow<com.mj.yata.domain.model.SwipeAction> = userPreferences.swipeLeftActionFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.mj.yata.domain.model.SwipeAction.DELETE)
    val startupTab: StateFlow<com.mj.yata.domain.model.StartupTab> = userPreferences.startupTabFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.mj.yata.domain.model.StartupTab.LAST_USED)
    val confettiEnabled: StateFlow<Boolean> = userPreferences.confettiEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
    val todayShowUpcomingWhenEmpty: StateFlow<Boolean> = userPreferences.todayShowUpcomingWhenEmptyFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val dueCountdownEnabled: StateFlow<Boolean> = userPreferences.dueCountdownEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
    val timeFormat: StateFlow<com.mj.yata.domain.model.TimeFormat> = userPreferences.timeFormatFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.mj.yata.domain.model.TimeFormat.SYSTEM)
    val dateFormat: StateFlow<com.mj.yata.domain.model.DateFormat> = userPreferences.dateFormatFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.mj.yata.domain.model.DateFormat.SYSTEM)

    fun setTodayShowUpcomingWhenEmpty(enabled: Boolean) {
        safeLaunch { userPreferences.setTodayShowUpcomingWhenEmpty(enabled) }
    }

    fun setDueCountdownEnabled(enabled: Boolean) {
        safeLaunch { userPreferences.setDueCountdownEnabled(enabled) }
    }

    fun setSwipeRightAction(action: com.mj.yata.domain.model.SwipeAction) {
        safeLaunch { userPreferences.setSwipeRightAction(action) }
    }

    fun setSwipeLeftAction(action: com.mj.yata.domain.model.SwipeAction) {
        safeLaunch { userPreferences.setSwipeLeftAction(action) }
    }

    fun setStartupTab(tab: com.mj.yata.domain.model.StartupTab) {
        safeLaunch { userPreferences.setStartupTab(tab) }
    }

    fun setConfettiEnabled(enabled: Boolean) {
        safeLaunch { userPreferences.setConfettiEnabled(enabled) }
    }

    fun setTimeFormat(format: com.mj.yata.domain.model.TimeFormat) {
        safeLaunch { userPreferences.setTimeFormat(format) }
    }

    fun setDateFormat(format: com.mj.yata.domain.model.DateFormat) {
        safeLaunch { userPreferences.setDateFormat(format) }
    }

    fun setUndoWindowSeconds(seconds: Int) {
        safeLaunch { userPreferences.setUndoWindowSeconds(seconds) }
    }

    fun setSnoozeTonightTime(hour: Int, minute: Int) {
        safeLaunch { userPreferences.setSnoozeTonightTime(hour, minute) }
    }

    fun setSnoozeTomorrowTime(hour: Int, minute: Int) {
        safeLaunch { userPreferences.setSnoozeTomorrowTime(hour, minute) }
    }

    fun setDailyAgendaEnabled(enabled: Boolean) {
        safeLaunch { reminderSettingsOperations.setDailyAgendaEnabled(enabled) }
    }

    fun setDailyAgendaTime(hour: Int, minute: Int) {
        safeLaunch { reminderSettingsOperations.setDailyAgendaTime(hour, minute) }
    }

    fun setOverdueNudgesEnabled(enabled: Boolean) {
        safeLaunch { reminderSettingsOperations.setOverdueNudgesEnabled(enabled) }
    }

    fun setQuietHoursEnabled(enabled: Boolean) {
        safeLaunch { reminderSettingsOperations.setQuietHoursEnabled(enabled) }
    }

    fun setQuietHoursStart(hour: Int, minute: Int) {
        safeLaunch { reminderSettingsOperations.setQuietHoursStart(hour, minute) }
    }

    fun setQuietHoursEnd(hour: Int, minute: Int) {
        safeLaunch { reminderSettingsOperations.setQuietHoursEnd(hour, minute) }
    }

    fun setAutoArchiveDays(days: Int) {
        safeLaunch { userPreferences.setAutoArchiveDays(days) }
    }

    fun setDefaultDueDate(mode: com.mj.yata.domain.model.DefaultDueDate) {
        safeLaunch { userPreferences.setDefaultDueDate(mode) }
    }

    fun setDefaultPriority(priority: String) {
        safeLaunch { userPreferences.setDefaultPriority(priority) }
    }

    fun setPostponementWarningThreshold(threshold: Int) {
        safeLaunch { userPreferences.setPostponementWarningThreshold(threshold) }
    }

    fun setWeekendDays(days: Set<String>) {
        safeLaunch { userPreferences.setWeekendDays(days) }
    }

    fun setObserveNonWorkingDays(enabled: Boolean) {
        safeLaunch { userPreferences.setObserveNonWorkingDays(enabled) }
    }

    fun addHoliday(date: String, label: String, recurring: Boolean) {
        val trimmed = label.trim()
        if (date.isBlank() || trimmed.isBlank()) return
        safeLaunch { userPreferences.addHoliday(Holiday(date, trimmed, recurring)) }
    }

    fun removeHoliday(encodedHoliday: String) {
        safeLaunch { userPreferences.removeHoliday(encodedHoliday) }
    }

    fun setDefaultProjectId(id: String) {
        safeLaunch { userPreferences.setDefaultProjectId(id) }
    }

    fun setDefaultTagIds(ids: Set<String>) {
        safeLaunch { userPreferences.setDefaultTagIds(ids) }
    }

    fun setDefaultEstimateMinutes(minutes: Int?) {
        safeLaunch { userPreferences.setDefaultEstimateMinutes(minutes) }
    }

    fun setSubtaskCompletionAction(action: com.mj.yata.domain.model.SubtaskCompletionAction) {
        safeLaunch { userPreferences.setSubtaskCompletionAction(action) }
    }

    fun setTrashRetentionDays(days: Int) {
        safeLaunch { userPreferences.setTrashRetentionDays(days) }
    }

    fun resetAppSettings(onSuccess: () -> Unit = {}) {
        safeLaunch {
            reminderSettingsOperations.resetAppSettings()
            onSuccess()
        }
    }

    val customThemeSeedColor: StateFlow<Int?> = userPreferences.customThemeSeedColorFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val peopleFeatureEnabled: StateFlow<Boolean> = userPreferences.peopleFeatureEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val tagsFeatureEnabled: StateFlow<Boolean> = userPreferences.tagsFeatureEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val projectsFeatureEnabled: StateFlow<Boolean> = userPreferences.projectsFeatureEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val reduceMotionEnabled: StateFlow<Boolean> = userPreferences.reduceMotionEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val motionMode: StateFlow<MotionMode> = userPreferences.motionModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MotionMode.FULL)

    val dateAliasDefinitions: StateFlow<Set<String>> = userPreferences.dateAliasDefinitionsFlow
        .onEach { NaturalLanguageParser.configureDateAliases(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val savedThemePresetDefinitions: StateFlow<Set<String>> = userPreferences.savedThemePresetsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val taskerIntegrationEnabled: StateFlow<Boolean> = userPreferences.taskerIntegrationEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val enhancedM3ThemingEnabled: StateFlow<Boolean> = userPreferences.enhancedM3ThemingEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val floatingBottomNavEnabled: StateFlow<Boolean> = userPreferences.floatingBottomNavEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val bottomNavLabelsEnabled: StateFlow<Boolean> = userPreferences.bottomNavLabelsEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val demoModeEnabled: StateFlow<Boolean> = userPreferences.demoModeEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val hideCompletedToday: StateFlow<Boolean> = userPreferences.hideCompletedTodayFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val hideCompletedNextDays: StateFlow<Boolean> = userPreferences.hideCompletedNextDaysFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val hideCompletedProject: StateFlow<Boolean> = userPreferences.hideCompletedProjectFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val hideCompletedList: StateFlow<Boolean> = userPreferences.hideCompletedListFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val hideCompletedPerson: StateFlow<Boolean> = userPreferences.hideCompletedPersonFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    // Per-screen sort mode, persisted like hideCompleted* above so it survives navigation.
    val sortModeToday: StateFlow<com.mj.yata.util.TaskSortMode> = userPreferences.sortModeTodayFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.mj.yata.util.TaskSortMode.MANUAL)

    val sortModeProject: StateFlow<com.mj.yata.util.TaskSortMode> = userPreferences.sortModeProjectFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.mj.yata.util.TaskSortMode.MANUAL)

    val sortModeList: StateFlow<com.mj.yata.util.TaskSortMode> = userPreferences.sortModeListFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.mj.yata.util.TaskSortMode.MANUAL)

    val sortModePerson: StateFlow<com.mj.yata.util.TaskSortMode> = userPreferences.sortModePersonFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.mj.yata.util.TaskSortMode.MANUAL)

    val sortModeTagDetail: StateFlow<com.mj.yata.util.TaskSortMode> = userPreferences.sortModeTagDetailFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.mj.yata.util.TaskSortMode.MANUAL)

    val sortModeTagsTab: StateFlow<com.mj.yata.util.EntitySortMode> = userPreferences.sortModeTagsTabFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.mj.yata.util.EntitySortMode.NAME_ASC)

    val sortModePeopleTab: StateFlow<com.mj.yata.util.EntitySortMode> = userPreferences.sortModePeopleTabFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.mj.yata.util.EntitySortMode.NAME_ASC)

    val textScale: StateFlow<Float> = userPreferences.textScaleFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1.0f)

    val taskRowDensity: StateFlow<com.mj.yata.domain.model.TaskRowDensity> = userPreferences.taskRowDensityFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.mj.yata.domain.model.TaskRowDensity.COMFORTABLE)

    val taskSwipeActionsEnabled: StateFlow<Boolean> = userPreferences.taskSwipeActionsEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val completionSoundEnabled: StateFlow<Boolean> = userPreferences.completionSoundEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val hapticsEnabled: StateFlow<Boolean> = userPreferences.hapticsEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val todayTabEnabled: StateFlow<Boolean> = userPreferences.todayTabEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val upcomingTabEnabled: StateFlow<Boolean> = userPreferences.upcomingTabEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    private val inboxCandidateTasks: StateFlow<List<Task>> = repository.getInboxCandidateTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val recurringScreenTasks: StateFlow<List<Task>> = repository.getRecurringTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private fun taskListsSource(taskFlow: Flow<List<Task>>): Flow<TaskListsSourceState> = combine(
        taskFlow,
        lists,
        projects,
        people,
        tags
    ) { tasks, lists, projects, people, tags ->
        TaskListsSourceState(tasks, lists, projects, people, tags)
    }

    private val lightweightScreenFeatures: Flow<LightweightFeatureState> = combine(
        combine(
            peopleFeatureEnabled,
            tagsFeatureEnabled,
            projectsFeatureEnabled,
            taskRowDensity
        ) { peopleFeatureEnabled, tagsFeatureEnabled, projectsFeatureEnabled, taskRowDensity ->
            MainFeatureState(
                peopleFeatureEnabled = peopleFeatureEnabled,
                tagsFeatureEnabled = tagsFeatureEnabled,
                projectsFeatureEnabled = projectsFeatureEnabled,
                taskRowDensity = taskRowDensity,
                todayTabEnabled = true
            )
        },
        todayTabEnabled,
        upcomingTabEnabled,
        todayRemainingCount
    ) { feature, todayTabEnabled, upcomingTabEnabled, todayRemainingCount ->
        LightweightFeatureState(
            peopleFeatureEnabled = feature.peopleFeatureEnabled,
            tagsFeatureEnabled = feature.tagsFeatureEnabled,
            projectsFeatureEnabled = feature.projectsFeatureEnabled,
            taskRowDensity = feature.taskRowDensity,
            todayTabEnabled = todayTabEnabled,
            upcomingTabEnabled = upcomingTabEnabled,
            todayRemainingCount = todayRemainingCount
        )
    }

    val inboxUiState: StateFlow<InboxUiState> = combine(
        taskListsSource(inboxCandidateTasks),
        lightweightScreenFeatures,
        userName
    ) { source, features, userName ->
        buildInboxUiState(source, features, userName)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), InboxUiState())

    val recurringTasksUiState: StateFlow<RecurringTasksUiState> = combine(
        taskListsSource(recurringScreenTasks),
        lightweightScreenFeatures
    ) { source, features ->
        buildRecurringTasksUiState(source, features)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RecurringTasksUiState())

    private fun buildInboxUiState(
        source: TaskListsSourceState,
        features: LightweightFeatureState,
        userName: String
    ): InboxUiState {
        val listsById = source.lists.associateBy { it.id }
        val peopleById = if (features.peopleFeatureEnabled) source.people.associateBy { it.id } else emptyMap()
        val projectsById = if (features.tagsFeatureEnabled) source.projects.associateBy { it.id } else emptyMap()
        val tagsById = if (features.tagsFeatureEnabled) source.tags.associateBy { it.id } else emptyMap()
        val myPerson = if (features.peopleFeatureEnabled) {
            source.people.firstOrNull { it.isMe }
                ?: userName.takeIf { it.isNotBlank() }?.let { name ->
                    source.people.firstOrNull { it.name.equals(name, ignoreCase = true) }
                }
        } else {
            null
        }

        var missingDueCount = 0
        var missingEstimateCount = 0
        var missingHomeCount = 0
        var missingOwnerCount = 0
        val rows = buildList {
            source.tasks.forEach { task ->
                if (task.done) return@forEach

                val missingDue = task.due == null
                val missingEstimate = task.estimateMinutes == null
                val missingHome = features.projectsFeatureEnabled && task.projectId == null && task.listId == null
                val missingOwner = features.peopleFeatureEnabled && task.assigneeIds.isEmpty()
                if (!missingDue && !missingEstimate && !missingHome && !missingOwner) return@forEach

                if (missingDue) missingDueCount++
                if (missingEstimate) missingEstimateCount++
                if (missingHome) missingHomeCount++
                if (missingOwner) missingOwnerCount++

                add(
                    InboxTaskUiModel(
                        task = task,
                        list = listsById[task.listId],
                        assignees = if (features.peopleFeatureEnabled) {
                            task.assigneeIds.mapNotNull { peopleById[it] }
                        } else {
                            emptyList()
                        },
                        tags = if (features.tagsFeatureEnabled) {
                            task.effectiveTags(projectsById, tagsById)
                        } else {
                            emptyList()
                        }
                    )
                )
            }
        }.sortedWith(
            compareBy<InboxTaskUiModel> { it.task.due ?: "9999-99-99" }
                .thenBy { it.task.createdAt ?: Long.MAX_VALUE }
                .thenBy { it.task.sortOrder }
        )

        return InboxUiState(
            rows = rows,
            lists = source.lists,
            projects = source.projects,
            myPerson = myPerson,
            missingDueCount = missingDueCount,
            missingEstimateCount = missingEstimateCount,
            missingHomeCount = missingHomeCount,
            missingOwnerCount = missingOwnerCount,
            peopleFeatureEnabled = features.peopleFeatureEnabled,
            tagsFeatureEnabled = features.tagsFeatureEnabled,
            projectsFeatureEnabled = features.projectsFeatureEnabled,
            taskRowDensity = features.taskRowDensity,
            todayTabEnabled = features.todayTabEnabled,
            upcomingTabEnabled = features.upcomingTabEnabled,
            todayRemainingCount = features.todayRemainingCount
        )
    }

    private fun buildRecurringTasksUiState(
        source: TaskListsSourceState,
        features: LightweightFeatureState
    ): RecurringTasksUiState {
        val listsById = source.lists.associateBy { it.id }
        val peopleById = if (features.peopleFeatureEnabled) source.people.associateBy { it.id } else emptyMap()
        val projectsById = if (features.tagsFeatureEnabled) source.projects.associateBy { it.id } else emptyMap()
        val tagsById = if (features.tagsFeatureEnabled) source.tags.associateBy { it.id } else emptyMap()
        val todayIso = com.mj.yata.util.AppClock.today.toString()
        val nextWeekIso = com.mj.yata.util.AppClock.today.plusDays(7).toString()

        var dueSoonCount = 0
        var noDueCount = 0
        val rows = buildList {
            source.tasks.forEach { task ->
                val recurrence = task.recurrence ?: return@forEach
                if (task.done) return@forEach

                val due = task.due
                if (due == null) {
                    noDueCount++
                } else if (due >= todayIso && due <= nextWeekIso) {
                    dueSoonCount++
                }

                add(
                    RecurringTaskUiModel(
                        task = task,
                        list = listsById[task.listId],
                        assignees = if (features.peopleFeatureEnabled) {
                            task.assigneeIds.mapNotNull { peopleById[it] }
                        } else {
                            emptyList()
                        },
                        tags = if (features.tagsFeatureEnabled) {
                            task.effectiveTags(projectsById, tagsById)
                        } else {
                            emptyList()
                        }
                    )
                )
            }
        }.sortedWith(
            compareBy<RecurringTaskUiModel> { it.task.due ?: "9999-99-99" }
                .thenBy { it.task.title.lowercase() }
        )

        return RecurringTasksUiState(
            rows = rows,
            dueSoonCount = dueSoonCount,
            noDueCount = noDueCount,
            peopleFeatureEnabled = features.peopleFeatureEnabled,
            tagsFeatureEnabled = features.tagsFeatureEnabled,
            projectsFeatureEnabled = features.projectsFeatureEnabled,
            taskRowDensity = features.taskRowDensity,
            todayTabEnabled = features.todayTabEnabled,
            upcomingTabEnabled = features.upcomingTabEnabled,
            todayRemainingCount = features.todayRemainingCount
        )
    }

    val fabPosition: StateFlow<com.mj.yata.domain.model.FabPosition> = userPreferences.fabPositionFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.mj.yata.domain.model.FabPosition.RIGHT)

    val autoAssignToMe: StateFlow<Boolean> = userPreferences.autoAssignToMeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    fun setAutoAssignToMe(enabled: Boolean) {
        safeLaunch { userPreferences.setAutoAssignToMe(enabled) }
    }

    /**
     * True when *any* backup destination is switched on and usable — what the Today top bar's sync
     * button gates on. It used to gate on one remote provider alone, which hid the button entirely
     * from someone backing up only to their own server or only on-device: the one control for "back up right
     * now" was invisible precisely to the people who'd set a destination up for it.
     *
     * Self-hosted additionally requires a host, since the toggle can be on with the server dialog
     * never filled in — showing a sync button whose only destination is guaranteed to fail is
     * worse than not showing it.
     */
    private val remoteBackupConfiguredForTopBar: StateFlow<Boolean> = combine(
        userPreferences.remoteBackupProtocolFlow,
        userPreferences.sftpHostFlow,
        userPreferences.githubOwnerFlow,
        userPreferences.githubRepoFlow
    ) { protocol, host, githubOwner, githubRepo ->
        when (protocol) {
            com.mj.yata.domain.model.RemoteBackupProtocol.GITHUB ->
                githubOwner.isNotBlank() && githubRepo.isNotBlank()
            com.mj.yata.domain.model.RemoteBackupProtocol.FTP,
            com.mj.yata.domain.model.RemoteBackupProtocol.SFTP ->
                host.isNotBlank()
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val anyBackupDestinationEnabled: StateFlow<Boolean> = combine(
        userPreferences.localBackupEnabledFlow,
        userPreferences.sftpBackupEnabledFlow,
        remoteBackupConfiguredForTopBar
    ) { local, selfHosted, remoteConfigured ->
        local || (selfHosted && remoteConfigured)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val syncInProgress: StateFlow<Boolean> = backupOperations.syncInProgress
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val syncPendingOrInProgress: StateFlow<Boolean> = backupOperations.syncPendingOrInProgress
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val lastSyncSucceeded: StateFlow<Boolean?> = backupOperations.lastSyncSucceeded
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val syncProgress: StateFlow<com.mj.yata.domain.model.SyncProgressState?> = backupOperations.syncProgress
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val savedSmartFilterSets: StateFlow<Set<String>> = userPreferences.savedSmartFilterSetsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val recentTasks: StateFlow<List<Task>> = combine(
        userPreferences.recentTaskIdsFlow,
        tasks
    ) { ids, taskList ->
        val byId = taskList.associateBy { it.id }
        ids.mapNotNull { byId[it] }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val liveHomeTab = MutableStateFlow<Int?>(null)
    val lastHomeTab: StateFlow<Int> = combine(
        userPreferences.lastHomeTabFlow,
        liveHomeTab
    ) { persisted, live -> live ?: persisted }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    // Actions
    fun toggleTaskDone(id: String, onDoneCallback: () -> Unit) {
        safeLaunch {
            val task = tasks.value.find { it.id == id }
            val wasDone = task?.done ?: false
            repository.toggleTaskDone(id)
            if (!wasDone) {
                onDoneCallback() // Trigger confetti
            }
        }
    }

    fun completeTaskAfterSavingSubtasks(task: Task, subtasks: List<Subtask>, onDoneCallback: () -> Unit) {
        safeLaunch {
            repository.upsertTask(task.copy(subtasks = subtasks), notify = false, resyncReminder = false)
            val latestTask = tasks.value.find { it.id == task.id }
            if (latestTask?.done != true) {
                repository.toggleTaskDone(task.id)
                onDoneCallback()
            }
        }
    }

    fun skipTaskOccurrence(id: String) {
        safeLaunch {
            repository.skipTaskOccurrence(id)
        }
    }

    // Multi-task orchestration lives in TaskOperations (domain/usecase) — these wrappers only
    // supply the coroutine scope, so screens keep their existing entry points.
    fun bulkCompleteTasks(ids: List<String>) {
        safeLaunch { taskOperations.bulkComplete(ids) }
    }

    fun bulkDeleteTasks(ids: List<String>) {
        safeLaunch { taskOperations.bulkDelete(ids) }
    }

    fun restoreTasks(previousTasks: List<Task>) {
        if (previousTasks.isEmpty()) return
        safeLaunch {
            repository.upsertTasks(previousTasks, notify = true, resyncReminder = true)
        }
    }

    fun bulkAddTag(ids: List<String>, tagId: String) {
        safeLaunch { taskOperations.bulkAddTag(ids, tagId) }
    }

    suspend fun applyBulkTagChanges(ids: List<String>, edit: com.mj.yata.domain.usecase.BulkTagEdit): Boolean = try {
        withContext(Dispatchers.IO) { com.mj.yata.domain.usecase.applyBulkTagEdit(repository, ids, edit) }
        true
    } catch (e: CancellationException) { throw e }
    catch (e: Exception) { Log.e("MainViewModel", "Bulk tag edit failed", e); errorBus.emit(R.string.error_action_failed); false }

    fun bulkRemoveTag(ids: List<String>, tagId: String) {
        safeLaunch { com.mj.yata.domain.usecase.removeBulkTag(repository, ids, tagId) }
    }

    fun bulkCreateAndAddTag(ids: List<String>, name: String, color: String) {
        safeLaunch { taskOperations.bulkCreateAndAddTag(ids, name, color) }
    }

    fun bulkSetProject(ids: List<String>, projectId: String?) {
        safeLaunch { taskOperations.bulkSetProject(ids, projectId) }
    }

    fun bulkSetList(ids: List<String>, listId: String?) {
        safeLaunch { taskOperations.bulkSetList(ids, listId) }
    }

    fun duplicateTask(
        taskId: String,
        dueAdjustment: (LocalDate) -> LocalDate = { it },
        onDuplicated: (Task) -> Unit = {}
    ) {
        safeLaunch {
            val duplicated = taskOperations.duplicate(taskId, dueAdjustment)
            if (duplicated != null) {
                withContext(Dispatchers.Main) {
                    onDuplicated(duplicated)
                }
            }
        }
    }

    fun rolloverProjectTasks(projectId: String) {
        safeLaunch { taskOperations.rolloverProjectTasks(projectId) }
    }

    fun rolloverOverdueProjectTasks(projectId: String) {
        safeLaunch { taskOperations.rolloverOverdueProjectTasks(projectId) }
    }

    fun bulkDuplicateTasks(
        ids: List<String>,
        onDuplicatedSingle: (Task) -> Unit = {}
    ) {
        safeLaunch {
            val duplicated = taskOperations.bulkDuplicate(ids)
            if (duplicated.size == 1) {
                withContext(Dispatchers.Main) {
                    onDuplicatedSingle(duplicated.first())
                }
            }
        }
    }

    fun commitTaskOrder(orderedTasks: List<Task>) {
        safeLaunch { taskOperations.commitTaskOrder(orderedTasks) }
    }

    /** Persists a drag-and-drop reorder of the whole Projects tab (a single flat list). */
    fun commitProjectOrder(orderedProjects: List<Project>) {
        safeLaunch {
            orderedProjects.forEachIndexed { index, project ->
                if (project.sortOrder != index) {
                    repository.upsertProject(project.copy(sortOrder = index))
                }
            }
        }
    }

    /** Persists a drag-and-drop reorder of the nav drawer's Lists section (a single flat list). */
    fun commitListOrder(orderedLists: List<YataList>) {
        safeLaunch {
            orderedLists.forEachIndexed { index, list ->
                if (list.sortOrder != index) {
                    repository.upsertList(list.copy(sortOrder = index))
                }
            }
        }
    }

    fun moveTaskToList(taskId: String, targetListId: String?, targetProjectId: String? = null) {
        safeLaunch { taskOperations.moveTaskToList(taskId, targetListId, targetProjectId) }
    }

    fun bulkAssignPerson(ids: List<String>, personId: String) {
        safeLaunch { taskOperations.bulkAssignPerson(ids, personId) }
    }

    fun bulkSetPriority(ids: List<String>, priority: String) {
        safeLaunch { taskOperations.bulkSetPriority(ids, priority) }
    }

    fun bulkSetFlag(ids: List<String>, flag: Boolean) {
        safeLaunch { taskOperations.bulkSetFlag(ids, flag) }
    }

    fun toggleTaskFlag(id: String) {
        safeLaunch {
            val task = tasks.value.find { it.id == id } ?: return@safeLaunch
            repository.setTaskFlag(id, !task.flag)
        }
    }

    fun cycleTaskPriority(id: String) {
        safeLaunch {
            val task = tasks.value.find { it.id == id } ?: return@safeLaunch
            val nextPriority = when (task.priority) {
                "none" -> "low"
                "low" -> "med"
                "med" -> "high"
                "high" -> "none"
                else -> "none"
            }
            repository.setTaskPriority(id, nextPriority)
        }
    }

    private val _markdownImportStatus = MutableStateFlow<MarkdownImportStatus?>(null)
    val markdownImportStatus = _markdownImportStatus.asStateFlow()

    val markdownReferenceMemory = userPreferences.markdownReferenceMemoryFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    fun rememberMarkdownMappings(enabled: Boolean) { safeLaunch { userPreferences.setMarkdownRememberMappings(enabled) } }
    fun saveMarkdownReference(token: String, id: String?) { safeLaunch { userPreferences.setMarkdownReference(token, id) } }

    private val markdownReviews = linkedMapOf<String, MutableStateFlow<com.mj.yata.util.MarkdownImportReview>>()
    fun markdownReview(sessionId: String): StateFlow<com.mj.yata.util.MarkdownImportReview> =
        markdownReviews.getOrPut(sessionId) {
            if (markdownReviews.size >= 3) markdownReviews.remove(markdownReviews.keys.first())
            MutableStateFlow(com.mj.yata.util.MarkdownImportReview())
        }.asStateFlow()

    fun setMarkdownReview(sessionId: String, review: com.mj.yata.util.MarkdownImportReview) {
        markdownReview(sessionId)
        markdownReviews.getValue(sessionId).value = review
    }

    private val _markdownReferencePending = MutableStateFlow(0)
    val markdownReferencePending = _markdownReferencePending.asStateFlow()
    private val markdownReferenceMutex = kotlinx.coroutines.sync.Mutex()
    fun createMarkdownReference(token: String, requestedId: String? = null, color: String = "accentA", onResult: (String?) -> Unit) {
        _markdownReferencePending.value++
        safeLaunch {
            try {
                markdownReferenceMutex.lock()
                val id = try {
                    withContext(Dispatchers.IO) {
                        com.mj.yata.domain.usecase.createMarkdownReference(repository, token, requestedId, color)
                    }
                } finally { markdownReferenceMutex.unlock() }
                onResult(id)
            } catch (e: Exception) { onResult(null); throw e }
            finally { _markdownReferencePending.value-- }
        }
    }

    fun importMarkdownTasks(
        sessionId: String,
        preparedTasks: List<Task>,
        selectedIndices: Set<Int>,
        updateTargets: Map<Int, String> = emptyMap()
    ) {
        val previous = _markdownImportStatus.value
        if (previous?.running == true || (previous?.sessionId == sessionId && previous.imported)) return
        _markdownImportStatus.value = MarkdownImportStatus(sessionId, running = true)
        safeLaunch {
            try {
                val batch = withContext(Dispatchers.IO) {
                    com.mj.yata.domain.usecase.applyMarkdownImport(repository, preparedTasks, selectedIndices, updateTargets)
                }
                _markdownImportStatus.value = MarkdownImportStatus(sessionId, imported = true)
                if (batch.count > 0) undoBus.offer(com.mj.yata.ui.undo.UndoRequest(R.plurals.markdown_tasks_imported, batch.count) {
                    safeLaunch {
                        withContext(Dispatchers.IO) { com.mj.yata.domain.usecase.undoMarkdownImport(repository, batch) }
                    }
                })
                markdownReviews.remove(sessionId)
            } catch (t: Throwable) {
                _markdownImportStatus.value = MarkdownImportStatus(sessionId, failed = true)
                throw t
            }
        }
    }

    /** Creates the task a [NewTaskDraft] describes. The one place the sheet's collected fields are
     * mapped onto the domain model, so a new field on the draft lands here and nowhere else. */
    fun addTask(draft: NewTaskDraft) = addTask(
        title = draft.title,
        listId = draft.listId,
        priority = draft.priority,
        assigneeIds = draft.assigneeIds,
        tagIds = draft.tagIds,
        recurrence = draft.recurrence,
        notes = draft.notes,
        due = draft.due,
        startDate = draft.startDate,
        receivedDate = draft.receivedDate,
        time = draft.time,
        reminder = draft.reminder,
        section = draft.section,
        projectId = draft.projectId,
        subtasks = draft.subtasks,
        flag = draft.flag,
        estimateMinutes = draft.estimateMinutes
    )

    fun addTask(
        title: String,
        listId: String?,
        priority: String,
        assigneeIds: List<String>,
        tagIds: List<String>,
        recurrence: Recurrence?,
        notes: String? = null,
        due: String? = LocalDate.now().toString(),
        startDate: String? = null,
        time: String? = null,
        reminder: String? = null,
        section: String = "",
        projectId: String? = null,
        subtasks: List<Subtask> = emptyList(),
        flag: Boolean = false,
        estimateMinutes: Int? = null,
        receivedDate: String? = null
    ) {
        safeLaunch {
            val newTask = Task(
                id = "t_" + UUID.randomUUID().toString(),
                title = capitalizeTaskSentence(title),
                listId = listId,
                projectId = projectId,
                section = section,
                due = due,
                startDate = startDate,
                receivedDate = receivedDate.takeIf { projects.value.receivedDateEnabledFor(projectId) },
                time = time,
                reminder = reminder,
                priority = priority,
                flag = flag,
                done = false,
                assigneeIds = assigneeIds,
                tagIds = tagIds,
                recurrence = recurrence,
                subtasks = subtasks,
                notes = notes,
                estimateMinutes = estimateMinutes
            )
            repository.upsertTask(newTask)
        }
    }

    /** [skipRescheduleWarning] lets a caller that already warned the user before this save — e.g.
     * [DueDateCalendarDialog], which warns immediately when a holiday/weekend day is tapped and
     * only calls back here once the user confirmed "use anyway" — skip the redundant save-time
     * weekend/holiday snackbar for that same due-date change. Postponement-count warning is
     * unrelated (it has no equivalent "moment of choice" to warn at) and always still applies. */
    fun upsertTask(task: Task, skipRescheduleWarning: Boolean = false) {
        safeLaunch {
            val previous = tasks.value.find { it.id == task.id }
            val updated = previous?.let {
                task.copy(
                    postponementCount = nextPostponementCount(
                        previousDue = it.due,
                        nextDue = task.due,
                        previousCount = it.postponementCount
                    )
                )
            } ?: task
            repository.upsertTask(updated)
            if (updated.postponementCount > (previous?.postponementCount ?: 0)) {
                warnIfPostponedOften(updated)
            }
            if (!skipRescheduleWarning) {
                warnIfRescheduledToWeekend(previous?.due, updated)
            }
        }
    }

    fun renameTask(id: String, title: String) {
        val trimmed = title.trim()
        if (trimmed.isBlank()) return
        safeLaunch {
            val task = tasks.value.find { it.id == id } ?: return@safeLaunch
            // A saved title may contain literals whose escape markers were removed on creation.
            // Saving the unchanged dialog must not reinterpret those words as fresh metadata.
            if (trimmed == task.title.trim()) return@safeLaunch
            val parsed = NaturalLanguageParser.parse(trimmed)
            val parsedTitle = parsed.title.ifBlank { trimmed }
            val updated = task.copy(title = parsedTitle).withParsedQuickAdd(
                quickAdd = parsed,
                lists = lists.value,
                projects = projects.value,
                people = people.value,
                tags = tags.value,
                projectsEnabled = projectsFeatureEnabled.value,
                tagsEnabled = tagsFeatureEnabled.value,
                peopleEnabled = peopleFeatureEnabled.value
            )
            repository.upsertTask(
                updated,
                resyncReminder = updated.due != task.due || updated.time != task.time || updated.reminder != task.reminder
            )
            userPreferences.recordRecentTask(id)
        }
    }

    /** Sets or clears the "waiting on" follow-up date on a delegated task — see
     * [com.mj.yata.domain.model.isWaitingOn] for what this does to Today. Pass null to clear. */
    fun setTaskFollowUp(id: String, followUpAt: Long?) {
        safeLaunch {
            val task = tasks.value.find { it.id == id } ?: return@safeLaunch
            repository.upsertTask(task.copy(followUpAt = followUpAt), resyncReminder = false)
        }
    }

    /** Sets or clears a task's planned effort in minutes. Pass null to clear back to unestimated. */
    fun setTaskEstimate(id: String, estimateMinutes: Int?) {
        safeLaunch {
            val task = tasks.value.find { it.id == id } ?: return@safeLaunch
            repository.upsertTask(task.copy(estimateMinutes = estimateMinutes), resyncReminder = false)
        }
    }

    fun setLastHomeTab(tab: Int) {
        val safeTab = tab.coerceIn(0, 4)
        liveHomeTab.value = safeTab
        safeLaunch {
            userPreferences.setLastHomeTab(safeTab)
        }
    }

    fun recordTaskViewed(id: String) {
        safeLaunch {
            userPreferences.recordRecentTask(id)
        }
    }

    fun quickSnoozeTask(id: String, preset: QuickSnoozePreset) {
        safeLaunch {
            taskOperations.quickSnooze(id, preset)?.let { change ->
                offerRescheduleUndo(listOf(change))
                warnAfterReschedule(change)
            }
            userPreferences.recordRecentTask(id)
        }
    }

    fun bulkRescheduleTasks(ids: List<String>, preset: QuickSnoozePreset, keepExistingTime: Boolean = false) {
        safeLaunch {
            val changes = taskOperations.bulkReschedule(ids, preset, keepExistingTime)
            offerRescheduleUndo(changes)
            changes.forEach { warnAfterReschedule(it) }
            ids.take(8).forEach { userPreferences.recordRecentTask(it) }
        }
    }

    /** Offered before the postponement/weekend warnings below so the Undo, which is the
     * time-limited one, reaches the snackbar host first instead of queueing behind them. */
    private fun offerRescheduleUndo(changes: List<com.mj.yata.domain.usecase.Rescheduled>) {
        val undoable = changes.filter { it.changedSchedule }
        if (undoable.isEmpty()) return
        undoBus.offer(
            com.mj.yata.ui.undo.UndoRequest(R.plurals.tasks_rescheduled, undoable.size) {
                safeLaunch { taskOperations.undoReschedule(undoable) }
            }
        )
    }

    private suspend fun warnAfterReschedule(change: com.mj.yata.domain.usecase.Rescheduled) {
        if (change.updated.postponementCount > change.previous.postponementCount) {
            warnIfPostponedOften(change.updated)
        }
        warnIfRescheduledToWeekend(change.previous.due, change.updated)
    }

    private suspend fun warnIfPostponedOften(task: Task) {
        val normalThreshold = userPreferences.postponementWarningThresholdFlow.first()
        val effectiveThreshold = postponementWarningThresholdFor(task.priority, normalThreshold)
        if (task.postponementCount >= effectiveThreshold) {
            _postponementWarnings.emit(PostponementWarning(task.title, task.postponementCount))
        }
    }

    /** Independent of [warnIfPostponedOften] — this fires on where the task landed, not on
     * whether the move counted as a postponement, so a reschedule to an *earlier* weekend/holiday
     * date still warns even though it never touches the postponement counter. Holiday takes
     * priority over weekend when a date is both, since naming the holiday is more useful than
     * just saying "weekend". */
    private suspend fun warnIfRescheduledToWeekend(previousDue: String?, task: Task) {
        val holidays = userPreferences.holidaysFlow.first().mapNotNull(Holiday::decode)
        val holidayLabel = rescheduledHolidayLabel(previousDue, task.due, holidays)
        if (holidayLabel != null) {
            _weekendRescheduleWarnings.emit(WeekendRescheduleWarning(task.title, holidayLabel, isHoliday = true))
            return
        }
        val weekendDays = userPreferences.weekendDaysFlow.first()
        if (!isRescheduledToWeekend(previousDue, task.due, weekendDays)) return
        val date = java.time.LocalDate.parse(task.due)
        val dayLabel = date.dayOfWeek.getDisplayName(
            java.time.format.TextStyle.FULL,
            java.util.Locale.getDefault()
        )
        _weekendRescheduleWarnings.emit(WeekendRescheduleWarning(task.title, dayLabel))
    }

    fun deleteTask(task: Task) {
        safeLaunch {
            repository.deleteTask(task)
        }
    }

    // Trash
    val deletedTasks: StateFlow<List<Task>> = repository.getDeletedTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun restoreTask(id: String) = bulkRestoreTasks(listOf(id))

    fun bulkRestoreTasks(ids: List<String>) {
        if (ids.isEmpty()) return
        safeLaunch {
            repository.restoreTasks(ids)
        }
    }

    // Archive — shelved but intact, separate from Trash (see YataRepository.getArchivedTasks).
    val archivedTasks: StateFlow<List<Task>> = repository.getArchivedTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setTaskArchived(id: String, archived: Boolean) = bulkArchiveTasks(listOf(id), archived)

    fun bulkArchiveTasks(ids: List<String>, archived: Boolean) {
        if (ids.isEmpty()) return
        safeLaunch {
            repository.setTasksArchived(ids, archived)
        }
    }

    fun permanentlyDeleteTask(task: Task) = bulkPermanentlyDeleteTasks(listOf(task))

    fun bulkPermanentlyDeleteTasks(tasks: List<Task>) {
        if (tasks.isEmpty()) return
        safeLaunch {
            repository.permanentlyDeleteTasks(tasks.map { it.id })
        }
    }

    fun emptyTrash() {
        safeLaunch {
            repository.emptyTrash()
        }
    }

    // Cached by taskId — without this, every call created its own independent stateIn()
    // subscriber tied to viewModelScope, so a caller that invoked this per-recomposition
    // instead of hoisting the result (e.g. via remember) would leak one hot flow per call.
    private val commentsFlowCache = mutableMapOf<String, StateFlow<List<TaskComment>>>()

    fun getCommentsForTask(taskId: String): StateFlow<List<TaskComment>> =
        commentsFlowCache.getOrPut(taskId) {
            repository.getCommentsForTask(taskId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
        }

    fun addComment(taskId: String, body: String) {
        safeLaunch {
            val authorId = people.value.find { it.isMe }?.id
            repository.addComment(taskId, body, authorId)
        }
    }

    fun deleteComment(comment: TaskComment) {
        safeLaunch {
            repository.deleteComment(comment)
        }
    }

    fun addProject(name: String, color: String, icon: String = "layers", due: String? = null, commonTagIds: List<String> = emptyList(), defaultReminder: String? = null, description: String? = null, excludeFromToday: Boolean = false, groupId: String? = null, receivedDateEnabled: Boolean = true, titleHint: String? = null, taskTypes: List<String> = emptyList()) {
        safeLaunch {
            val pid = "pr_" + UUID.randomUUID().toString()
            val project = Project(
                id = pid,
                name = name,
                color = color,
                icon = icon,
                due = due,
                commonTagIds = commonTagIds,
                defaultReminder = defaultReminder,
                description = description,
                excludeFromToday = excludeFromToday,
                groupId = groupId,
                receivedDateEnabled = receivedDateEnabled,
                titleHint = titleHint,
                taskTypes = taskTypes
            )
            repository.upsertProject(project)
        }
    }

    fun applyWelcomeSetupPreset(preset: WelcomeSetupPreset) {
        safeLaunch {
            suspend fun ensureList(
                id: String,
                name: String,
                color: String,
                icon: String,
                starred: Boolean = false,
                excludeFromToday: Boolean = false
            ): YataList {
                val existing = lists.value.firstOrNull { it.id == id }
                    ?: lists.value.firstOrNull { it.name.equals(name, ignoreCase = true) }
                val row = existing?.copy(
                    starred = existing.starred || starred,
                    excludeFromToday = existing.excludeFromToday || excludeFromToday
                ) ?: YataList(
                    id = id,
                    name = name,
                    color = color,
                    icon = icon,
                    starred = starred,
                    excludeFromToday = excludeFromToday
                )
                repository.upsertList(row)
                return row
            }

            suspend fun ensureProject(
                id: String,
                name: String,
                color: String,
                icon: String,
                starred: Boolean = false,
                excludeFromToday: Boolean = false
            ): Project {
                val existing = projects.value.firstOrNull { it.id == id }
                    ?: projects.value.firstOrNull { it.name.equals(name, ignoreCase = true) }
                val row = existing?.copy(
                    starred = existing.starred || starred,
                    excludeFromToday = existing.excludeFromToday || excludeFromToday
                ) ?: Project(
                    id = id,
                    name = name,
                    color = color,
                    icon = icon,
                    starred = starred,
                    excludeFromToday = excludeFromToday
                )
                repository.upsertProject(row)
                return row
            }

            suspend fun ensurePerson(
                id: String,
                name: String,
                color: String,
                starred: Boolean = false
            ): Person {
                val existing = people.value.firstOrNull { it.id == id }
                    ?: people.value.firstOrNull { it.name.equals(name, ignoreCase = true) }
                val row = existing?.copy(starred = existing.starred || starred) ?: Person(
                    id = id,
                    name = name,
                    initials = initialsFor(name).takeUnless { it == "?" } ?: "P",
                    color = color,
                    starred = starred
                )
                repository.upsertPerson(row)
                return row
            }

            when (preset) {
                WelcomeSetupPreset.SIMPLE_LIST -> {
                    val personal = ensureList(
                        id = "welcome-list-personal",
                        name = "Personal",
                        color = "accentA",
                        icon = "taskalt",
                        starred = true
                    )
                    userPreferences.setPeopleFeatureEnabled(false)
                    userPreferences.setTagsFeatureEnabled(false)
                    userPreferences.setProjectsFeatureEnabled(false)
                    userPreferences.setTodayTabEnabled(true)
                    userPreferences.setUpcomingTabEnabled(true)
                    userPreferences.setDefaultListId(personal.id)
                    userPreferences.setDefaultProjectId("")
                    userPreferences.setDefaultDueDate(DefaultDueDate.TODAY)
                    userPreferences.setDefaultPriority("none")
                    userPreferences.setDefaultEstimateMinutes(null)
                    userPreferences.setAutoAssignToMe(false)
                }
                WelcomeSetupPreset.PERSONAL_PRODUCTIVITY -> {
                    ensureList(
                        id = "welcome-list-today",
                        name = "Today",
                        color = "accentA",
                        icon = "event",
                        starred = true
                    )
                    ensureList(
                        id = "welcome-list-someday",
                        name = "Someday",
                        color = "accentK",
                        icon = "bookmark",
                        starred = true,
                        excludeFromToday = true
                    )
                    val goals = ensureProject(
                        id = "welcome-project-goals",
                        name = "Goals",
                        color = "accentE",
                        icon = "flag",
                        starred = true
                    )
                    userPreferences.setPeopleFeatureEnabled(false)
                    userPreferences.setTagsFeatureEnabled(true)
                    userPreferences.setProjectsFeatureEnabled(true)
                    userPreferences.setTodayTabEnabled(true)
                    userPreferences.setUpcomingTabEnabled(true)
                    userPreferences.setDefaultListId("")
                    userPreferences.setDefaultProjectId(goals.id)
                    userPreferences.setDefaultDueDate(DefaultDueDate.TODAY)
                    userPreferences.setDefaultPriority("none")
                    userPreferences.setDefaultEstimateMinutes(30)
                    userPreferences.setAutoAssignToMe(false)
                    userPreferences.setDailyAgendaEnabled(true)
                    userPreferences.setOverdueNudgesEnabled(true)
                }
                WelcomeSetupPreset.TEAM_PROJECTS -> {
                    ensureList(
                        id = "welcome-list-work",
                        name = "Work",
                        color = "accentB",
                        icon = "work",
                        starred = true
                    )
                    val launch = ensureProject(
                        id = "welcome-project-launch",
                        name = "Launch",
                        color = "accentC",
                        icon = "campaign",
                        starred = true
                    )
                    ensureProject(
                        id = "welcome-project-backlog",
                        name = "Backlog",
                        color = "accentK",
                        icon = "inventory",
                        starred = true,
                        excludeFromToday = true
                    )
                    val profileName = userPreferences.userNameFlow.first().ifBlank { "You" }
                    val profilePhotoUri = userPreferences.userPhotoUriFlow.first()
                    val existingMe = people.value.firstOrNull { it.isMe }
                    if (existingMe != null) {
                        repository.upsertPerson(
                            existingMe.copy(
                                name = profileName,
                                initials = initialsFor(profileName).takeUnless { it == "?" } ?: existingMe.initials,
                                starred = true,
                                photoUri = profilePhotoUri
                            )
                        )
                    }
                    ensurePerson("welcome-person-teammate", "Teammate", "accentD", starred = true)
                    userPreferences.setPeopleFeatureEnabled(true)
                    userPreferences.setTagsFeatureEnabled(true)
                    userPreferences.setProjectsFeatureEnabled(true)
                    userPreferences.setTodayTabEnabled(true)
                    userPreferences.setUpcomingTabEnabled(true)
                    userPreferences.setDefaultListId("")
                    userPreferences.setDefaultProjectId(launch.id)
                    userPreferences.setDefaultDueDate(DefaultDueDate.NONE)
                    userPreferences.setDefaultPriority("none")
                    userPreferences.setDefaultEstimateMinutes(30)
                    userPreferences.setAutoAssignToMe(true)
                    userPreferences.setDailyAgendaEnabled(true)
                    userPreferences.setOverdueNudgesEnabled(true)
                }
            }
        }
    }

    fun upsertProject(project: Project) {
        safeLaunch {
            repository.upsertProject(project)
        }
    }

    fun toggleProjectStarred(id: String) {
        safeLaunch {
            val project = projects.value.find { it.id == id } ?: return@safeLaunch
            repository.upsertProject(project.copy(starred = !project.starred))
        }
    }

    fun deleteProject(project: Project) {
        safeLaunch {
            repository.deleteProject(project)
        }
    }

    fun deleteProjectOnly(project: Project) {
        safeLaunch {
            repository.deleteProjectOnly(project)
        }
    }

    /** Archiving hides a project from active project surfaces while keeping its tasks linked. */
    fun setProjectArchived(project: Project, archived: Boolean) {
        safeLaunch {
            repository.upsertProject(project.copy(archived = archived))
        }
    }

    fun bulkArchiveProjects(ids: List<String>) {
        safeLaunch {
            repository.setProjectsArchived(ids, true)
        }
    }

    fun bulkRestoreProjects(ids: List<String>) {
        safeLaunch {
            repository.setProjectsArchived(ids, false)
        }
    }

    fun addPerson(name: String, color: String, groupId: String? = null, photoUri: String? = null) {
        safeLaunch {
            val initials = name.split(" ")
                .mapNotNull { it.firstOrNull()?.toString() }
                .take(2)
                .joinToString("")
                .uppercase()

            val person = Person(
                id = "p_" + UUID.randomUUID().toString(),
                name = name,
                initials = if (initials.isEmpty()) "P" else initials,
                color = color,
                isMe = false,
                groupId = groupId,
                photoUri = photoUri
            )
            repository.upsertPerson(person)
        }
    }

    fun upsertPerson(person: Person) {
        safeLaunch {
            repository.upsertPerson(person)
        }
    }

    fun deletePerson(person: Person) {
        safeLaunch {
            repository.deletePerson(person)
        }
    }

    /** Archiving (rather than deleting) a person keeps their historical assigned-task stats
     * intact in Analytics/PersonDetail — used when a team member leaves. */
    fun setPersonArchived(person: Person, archived: Boolean) {
        safeLaunch {
            repository.upsertPerson(person.copy(archived = archived))
        }
    }

    fun togglePersonStarred(id: String) {
        safeLaunch {
            val person = people.value.find { it.id == id } ?: return@safeLaunch
            repository.upsertPerson(person.copy(starred = !person.starred))
        }
    }

    fun setPeopleGroup(personIds: List<String>, groupId: String?) {
        safeLaunch {
            val byId = people.value.associateBy { it.id }
            personIds.forEach { id ->
                byId[id]?.let { repository.upsertPerson(it.copy(groupId = groupId)) }
            }
        }
    }

    fun addPersonGroup(name: String, color: String) {
        safeLaunch {
            repository.upsertPersonGroup(PersonGroup(id = "pg_" + UUID.randomUUID().toString(), name = name, color = color))
        }
    }

    fun upsertPersonGroup(group: PersonGroup) {
        safeLaunch {
            repository.upsertPersonGroup(group)
        }
    }

    fun deletePersonGroup(group: PersonGroup) {
        safeLaunch {
            repository.deletePersonGroup(group)
        }
    }

    fun addTag(
        name: String,
        color: String,
        groupId: String? = null,
        hideCompletedByDefault: Boolean = false,
        description: String? = null,
        pendingGroup: TagGroup? = null
    ) {
        safeLaunch {
            val tag = Tag(
                id = "tag_" + UUID.randomUUID().toString(),
                name = name.trim(),
                color = color,
                groupId = groupId,
                hideCompletedByDefault = hideCompletedByDefault,
                description = description?.trim()?.ifBlank { null }
            )
            repository.upsertTags(listOf(tag), pendingGroup)
        }
    }

    fun upsertTag(tag: Tag) {
        safeLaunch {
            repository.upsertTag(tag)
        }
    }

    fun upsertTag(tag: Tag, pendingGroup: TagGroup?) {
        safeLaunch {
            repository.upsertTags(listOf(tag), pendingGroup)
        }
    }

    fun deleteTag(tag: Tag) {
        safeLaunch {
            repository.deleteTag(tag)
        }
    }

    fun bulkDeleteTags(ids: List<String>) {
        safeLaunch {
            val byId = tags.value.associateBy { it.id }
            ids.forEach { id -> byId[id]?.let { repository.deleteTag(it) } }
        }
    }

    fun setTagsGroup(tagIds: List<String>, groupId: String?) {
        safeLaunch {
            repository.setTagsGroup(tagIds, groupId, pendingGroup = null)
        }
    }

    fun createTagGroupAndAssign(group: TagGroup, tagIds: List<String>) {
        safeLaunch {
            repository.setTagsGroup(tagIds, group.id, pendingGroup = group)
        }
    }

    fun toggleTagStarred(id: String) {
        safeLaunch {
            val tag = tags.value.find { it.id == id } ?: return@safeLaunch
            repository.upsertTag(tag.copy(starred = !tag.starred))
        }
    }

    fun upsertTagGroup(group: TagGroup) {
        safeLaunch {
            repository.upsertTagGroup(group)
        }
    }

    fun deleteTagGroup(group: TagGroup) {
        safeLaunch {
            repository.deleteTagGroup(group)
        }
    }

    fun setProjectsGroup(projectIds: List<String>, groupId: String?) {
        safeLaunch {
            repository.setProjectsGroup(projectIds, groupId, pendingGroup = null)
        }
    }

    fun createProjectGroupAndAssign(group: ProjectGroup, projectIds: List<String>) {
        safeLaunch {
            repository.setProjectsGroup(projectIds, group.id, pendingGroup = group)
        }
    }

    fun upsertProjectGroup(group: ProjectGroup) {
        safeLaunch {
            repository.upsertProjectGroup(group)
        }
    }

    fun deleteProjectGroup(group: ProjectGroup) {
        safeLaunch {
            repository.deleteProjectGroup(group)
        }
    }

    fun addList(name: String, color: String, icon: String, excludeFromToday: Boolean = false, titleHint: String? = null, taskTypes: List<String> = emptyList()) {
        safeLaunch {
            val yataList = YataList(
                id = "l_" + UUID.randomUUID().toString(),
                name = name,
                color = color,
                icon = icon,
                excludeFromToday = excludeFromToday,
                titleHint = titleHint,
                taskTypes = taskTypes
            )
            repository.upsertList(yataList)
        }
    }

    fun upsertList(list: YataList) {
        safeLaunch {
            repository.upsertList(list)
        }
    }

    fun toggleListStarred(id: String) {
        safeLaunch {
            val list = lists.value.find { it.id == id } ?: return@safeLaunch
            repository.upsertList(list.copy(starred = !list.starred))
        }
    }

    fun deleteList(list: YataList) {
        safeLaunch {
            repository.deleteList(list)
        }
    }

    fun deleteListOnly(list: YataList) {
        safeLaunch {
            repository.deleteListOnly(list)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        safeLaunch {
            userPreferences.setThemeMode(mode)
        }
    }

    fun setColorIntensity(intensity: com.mj.yata.domain.model.ColorIntensity) {
        safeLaunch { userPreferences.setColorIntensity(intensity) }
    }

    fun setBackgroundTint(tint: com.mj.yata.domain.model.BackgroundTint) {
        safeLaunch { userPreferences.setBackgroundTint(tint) }
    }

    fun setTaskCardBackground(enabled: Boolean) {
        safeLaunch { userPreferences.setTaskCardBackground(enabled) }
    }

    fun setAppFont(font: AppFont) {
        safeLaunch {
            userPreferences.setAppFont(font)
        }
    }

    fun setReduceMotionEnabled(enabled: Boolean) {
        safeLaunch {
            userPreferences.setReduceMotionEnabled(enabled)
        }
    }

    fun setMotionMode(mode: MotionMode) {
        safeLaunch {
            userPreferences.setMotionMode(mode)
        }
    }

    fun setEnhancedM3ThemingEnabled(enabled: Boolean) {
        safeLaunch {
            userPreferences.setEnhancedM3ThemingEnabled(enabled)
        }
    }

    /** Pass null to clear back to the app's default warm coral palette. Only takes visual effect
     * while Material You dynamic color is off. */
    fun setCustomThemeSeedColor(argb: Int?) {
        safeLaunch {
            userPreferences.setCustomThemeSeedColor(argb)
        }
    }

    fun addDateAlias(alias: String, target: DateAliasTarget) {
        val normalized = alias.trim().lowercase()
        if (normalized.isBlank()) return
        safeLaunch {
            userPreferences.addDateAlias(DateAliasDefinition(normalized, target))
        }
    }

    fun removeDateAlias(encodedDefinition: String) {
        safeLaunch {
            userPreferences.removeDateAlias(encodedDefinition)
        }
    }

    fun saveCurrentThemePreset(
        name: String,
        themeMode: ThemeMode,
        seedColorArgb: Int?,
        colorIntensity: ColorIntensity,
        backgroundTint: BackgroundTint,
        appFont: AppFont,
        dynamicColorEnabled: Boolean
    ) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        safeLaunch {
            userPreferences.saveThemePreset(
                SavedThemePreset(
                    name = trimmed,
                    themeMode = themeMode,
                    seedColorArgb = seedColorArgb,
                    colorIntensity = colorIntensity,
                    backgroundTint = backgroundTint,
                    appFont = appFont,
                    dynamicColorEnabled = dynamicColorEnabled
                )
            )
        }
    }

    fun applyThemePreset(encodedPreset: String) {
        val preset = SavedThemePreset.decode(encodedPreset) ?: return
        safeLaunch {
            userPreferences.applyThemePreset(preset)
        }
    }

    fun removeThemePreset(encodedPreset: String) {
        safeLaunch {
            userPreferences.removeThemePreset(encodedPreset)
        }
    }

    fun setTaskerIntegrationEnabled(enabled: Boolean) {
        safeLaunch {
            userPreferences.setTaskerIntegrationEnabled(enabled)
        }
    }

    fun setFloatingBottomNavEnabled(enabled: Boolean) {
        safeLaunch {
            userPreferences.setFloatingBottomNavEnabled(enabled)
        }
    }

    fun setBottomNavLabelsEnabled(enabled: Boolean) {
        safeLaunch {
            userPreferences.setBottomNavLabelsEnabled(enabled)
        }
    }

    /** Toggled by tapping the logo on the Help & About screen. Demo mode swaps every screen's
     * data source to an in-memory sample dataset (see RoutingYataRepository) for taking store
     * screenshots — the real database is never read from or written to while it's active. */
    fun toggleDemoMode() {
        backupOperations.cancelDebouncedBackup()
        safeLaunch {
            userPreferences.setDemoModeEnabled(!demoModeEnabled.value)
        }
    }

    fun setTextScale(scale: Float) {
        safeLaunch {
            userPreferences.setTextScale(scale)
        }
    }

    fun setTaskRowDensity(density: com.mj.yata.domain.model.TaskRowDensity) {
        safeLaunch {
            userPreferences.setTaskRowDensity(density)
        }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        safeLaunch {
            userPreferences.setHapticsEnabled(enabled)
        }
    }

    fun setTaskSwipeActionsEnabled(enabled: Boolean) {
        safeLaunch {
            userPreferences.setTaskSwipeActionsEnabled(enabled)
        }
    }

    fun setCompletionSoundEnabled(enabled: Boolean) {
        safeLaunch {
            userPreferences.setCompletionSoundEnabled(enabled)
        }
    }

    fun setAppLockEnabled(enabled: Boolean) {
        safeLaunch {
            userPreferences.setAppLockEnabled(enabled)
        }
    }

    fun setAppLockPin(pin: String?) {
        safeLaunch {
            userPreferences.setAppLockPin(pin)
        }
    }

    fun setAppLockTimeoutMinutes(minutes: Int) {
        safeLaunch {
            userPreferences.setAppLockTimeoutMinutes(minutes)
        }
    }

    fun setTodayTabEnabled(enabled: Boolean) {
        safeLaunch {
            userPreferences.setTodayTabEnabled(enabled)
        }
    }

    fun setUpcomingTabEnabled(enabled: Boolean) {
        safeLaunch {
            userPreferences.setUpcomingTabEnabled(enabled)
        }
    }

    fun setFabPosition(position: com.mj.yata.domain.model.FabPosition) {
        safeLaunch {
            userPreferences.setFabPosition(position)
        }
    }

    fun backupThenDeleteAllData(onResult: (backupFilename: String?) -> Unit) {
        safeLaunch { onResult(backupOperations.backupThenDeleteAllData()) }
    }

    fun setUserName(name: String) {
        safeLaunch {
            userPreferences.setUserName(name)
        }
    }

    fun setUserEmail(email: String) {
        safeLaunch {
            userPreferences.setUserEmail(email)
        }
    }

    fun setUserPhotoUri(uri: String?) {
        safeLaunch {
            userPreferences.setUserPhotoUri(uri)
            // Keeps the "me" Person's avatar (shown wherever a task is assigned to you) in sync
            // with the profile photo — see syncMePersonPhotoWithProfile for why this can't be
            // skipped in favor of a one-time backfill alone.
            val me = repository.getPeople().first().find { it.isMe }
            if (me != null && me.photoUri != uri) {
                repository.upsertPerson(me.copy(photoUri = uri))
            }
        }
    }

    fun setDefaultListId(id: String) {
        safeLaunch {
            userPreferences.setDefaultListId(id)
        }
    }

    fun setStartOfWeekSunday(sunday: Boolean) {
        safeLaunch {
            userPreferences.setStartOfWeekSunday(sunday)
        }
    }

    fun setDefaultReminderTime(hour: Int, minute: Int) {
        safeLaunch {
            reminderSettingsOperations.setDefaultReminderTime(hour, minute)
        }
    }

    fun setUiScale(scale: Float) {
        safeLaunch {
            userPreferences.setUiScale(scale)
        }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        safeLaunch {
            userPreferences.setDynamicColorEnabled(enabled)
        }
    }

    fun setHideCompletedToday(hide: Boolean) {
        safeLaunch {
            userPreferences.setHideCompletedToday(hide)
        }
    }

    fun setHideCompletedNextDays(hide: Boolean) {
        safeLaunch {
            userPreferences.setHideCompletedNextDays(hide)
        }
    }

    fun setHideCompletedProject(hide: Boolean) {
        safeLaunch {
            userPreferences.setHideCompletedProject(hide)
        }
    }

    fun setHideCompletedList(hide: Boolean) {
        safeLaunch {
            userPreferences.setHideCompletedList(hide)
        }
    }

    fun setHideCompletedPerson(hide: Boolean) {
        safeLaunch {
            userPreferences.setHideCompletedPerson(hide)
        }
    }

    fun setSortModeToday(mode: com.mj.yata.util.TaskSortMode) {
        safeLaunch { userPreferences.setSortModeToday(mode) }
    }

    fun setSortModeProject(mode: com.mj.yata.util.TaskSortMode) {
        safeLaunch { userPreferences.setSortModeProject(mode) }
    }

    fun setSortModeList(mode: com.mj.yata.util.TaskSortMode) {
        safeLaunch { userPreferences.setSortModeList(mode) }
    }

    fun setSortModePerson(mode: com.mj.yata.util.TaskSortMode) {
        safeLaunch { userPreferences.setSortModePerson(mode) }
    }

    fun setSortModeTagDetail(mode: com.mj.yata.util.TaskSortMode) {
        safeLaunch { userPreferences.setSortModeTagDetail(mode) }
    }

    fun setSortModeTagsTab(mode: com.mj.yata.util.EntitySortMode) {
        safeLaunch { userPreferences.setSortModeTagsTab(mode) }
    }

    fun setSortModePeopleTab(mode: com.mj.yata.util.EntitySortMode) {
        safeLaunch { userPreferences.setSortModePeopleTab(mode) }
    }

    fun setHasSeenWelcome() {
        safeLaunch {
            userPreferences.setHasSeenWelcome(true)
        }
    }

    fun setPeopleFeatureEnabled(enabled: Boolean) {
        safeLaunch {
            userPreferences.setPeopleFeatureEnabled(enabled)
        }
    }

    fun setTagsFeatureEnabled(enabled: Boolean) {
        safeLaunch {
            userPreferences.setTagsFeatureEnabled(enabled)
        }
    }

    fun setProjectsFeatureEnabled(enabled: Boolean) {
        safeLaunch {
            userPreferences.setProjectsFeatureEnabled(enabled)
        }
    }

    fun saveSmartFilterSet(encodedFilters: String) {
        safeLaunch {
            userPreferences.addSavedSmartFilterSet(encodedFilters)
        }
    }

    fun removeSmartFilterSet(encodedFilters: String) {
        safeLaunch {
            userPreferences.removeSavedSmartFilterSet(encodedFilters)
        }
    }

    val showCalendarEvents: StateFlow<Boolean> = userPreferences.showCalendarEventsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun setShowCalendarEvents(enabled: Boolean) {
        safeLaunch { userPreferences.setShowCalendarEvents(enabled) }
    }

    val focusTimer: StateFlow<FocusTimer?> = userPreferences.focusTimerFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** See [com.mj.yata.domain.usecase.FocusTimerOperations.start]. */
    fun startFocusTimer(task: Task) {
        safeLaunch { focusTimerOperations.start(task) }
    }

    fun stopFocusTimer() {
        safeLaunch { focusTimerOperations.stop() }
    }

    val taskTemplates: StateFlow<List<TaskTemplate>> = userPreferences.taskTemplatesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * Saves [task] as a template named [name]. Dates are dropped, since a template is used on other
     * days, along with everything a share link already leaves out (reminder, people, done state).
     * The link is parsed back before saving, so a task too large for the link format fails here,
     * through the usual error snackbar, rather than later when the template is used.
     */
    fun saveTaskTemplate(name: String, task: Task, onSaved: () -> Unit) {
        safeLaunch {
            val link = com.mj.yata.util.export.buildTaskTransferLink(
                title = name,
                tasks = listOf(task.copy(due = null, startDate = null)),
                listsById = listsSource.first().associateBy { it.id },
                projectsById = projectsSource.first().associateBy { it.id },
                tagsById = tagsSource.first().associateBy { it.id },
                peopleById = emptyMap(),
                includeStructure = true,
                includeNotes = true
            ).uri
            com.mj.yata.util.export.parseTransferLink(android.net.Uri.parse(link))
            userPreferences.saveTaskTemplate(TaskTemplate.create(name, link))
            onSaved()
        }
    }

    fun removeTaskTemplate(template: TaskTemplate) {
        safeLaunch {
            userPreferences.removeTaskTemplate(template)
        }
    }

    fun setLocalBackupEnabled(enabled: Boolean) {
        safeLaunch {
            userPreferences.setLocalBackupEnabled(enabled)
        }
    }

    fun backupLocalNow() {
        safeLaunch { backupOperations.backupLocalNow() }
    }

    fun restoreLocalBackup(onResult: (Boolean) -> Unit) {
        safeLaunch { onResult(backupOperations.restoreLatestLocalBackup()) }
    }

    fun setSftpBackupEnabled(enabled: Boolean) {
        safeLaunch {
            userPreferences.setSftpBackupEnabled(enabled)
            // Disabling clears the saved secrets rather than leaving them sitting encrypted on
            // disk for a feature the user just turned off — matches "delete, don't just hide."
            if (!enabled) remoteBackupCredentialsStore.clear()
        }
    }

    fun setSftpHost(host: String) {
        safeLaunch { userPreferences.setSftpHost(host) }
    }

    fun setSftpPort(port: Int) {
        safeLaunch { userPreferences.setSftpPort(port) }
    }

    fun setSftpUsername(username: String) {
        safeLaunch { userPreferences.setSftpUsername(username) }
    }

    fun setSftpAuthMethod(method: String) {
        safeLaunch { userPreferences.setSftpAuthMethod(method) }
    }

    fun setSftpRemoteDir(dir: String) {
        safeLaunch { userPreferences.setSftpRemoteDir(dir) }
    }

    fun setSftpIntervalMinutes(minutes: Long) {
        safeLaunch { userPreferences.setSftpIntervalMinutes(minutes) }
    }

    fun setRemoteBackupProtocol(protocol: com.mj.yata.domain.model.RemoteBackupProtocol) {
        safeLaunch { userPreferences.setRemoteBackupProtocol(protocol) }
    }

    fun setSftpKeepCount(count: Int) {
        safeLaunch { userPreferences.setSftpKeepCount(count) }
    }

    /** Backs up every enabled destination; one result per attempted destination. */
    fun backupAllNow(
        allowInitialJoinMerge: Boolean = false,
        allowEmptyLocalOverwrite: Boolean = false,
        onResult: (List<com.mj.yata.domain.model.BackupRunResult>) -> Unit
    ) {
        backupOperations.cancelDebouncedBackup()
        safeLaunch {
            onResult(
                backupOperations.backupAllConfigured(
                    allowInitialJoinMerge = allowInitialJoinMerge,
                    allowEmptyLocalOverwrite = allowEmptyLocalOverwrite,
                    remoteSyncRunReason = "Manual sync & backup started by user"
                )
            )
        }
    }

    fun setBackupIntervalMinutes(minutes: Long) {
        safeLaunch {
            userPreferences.setBackupIntervalMinutes(minutes)
            backupOperations.updateBackupInterval(minutes)
        }
    }

    fun setFtpUseTls(useTls: Boolean) {
        safeLaunch { userPreferences.setFtpUseTls(useTls) }
    }

    fun setGitHubToken(token: String) {
        remoteBackupCredentialsStore.githubToken = token.ifBlank { null }
    }

    fun hasGitHubToken(): Boolean = remoteBackupCredentialsStore.githubToken != null

    suspend fun exportGitHubConfiguration(password: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val owner = userPreferences.githubOwnerFlow.first().trim()
            val repo = userPreferences.githubRepoFlow.first().trim()
            val branch = userPreferences.githubBranchFlow.first().trim().ifBlank { "main" }
            val apiBase = userPreferences.githubApiBaseFlow.first().trim().ifBlank { "https://api.github.com" }
            val token = remoteBackupCredentialsStore.githubToken.orEmpty()
            val backupPassphrase = remoteBackupCredentialsStore.backupPassphrase
                ?: error("Set a backup passphrase before exporting GitHub sync configuration")
            GitHubConfigTransfer.encryptToJson(
                GitHubConfigTransferPayload(
                    owner = owner,
                    repo = repo,
                    branch = branch,
                    apiBase = apiBase,
                    token = token,
                    tokenExpiresAt = userPreferences.githubTokenExpiresAtFlow.first(),
                    backupPassphrase = backupPassphrase
                ),
                password
            )
        }
    }

    suspend fun importGitHubConfiguration(
        exportText: String,
        password: String
    ): Result<GitHubConfigTransferSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = GitHubConfigTransfer.decryptFromJson(exportText, password)
            remoteBackupCredentialsStore.githubToken = payload.token
            remoteBackupCredentialsStore.backupPassphrase = payload.backupPassphrase
            userPreferences.setGitHubConfiguration(
                owner = payload.owner,
                repo = payload.repo,
                branch = payload.branch,
                apiBase = payload.apiBase
            )
            userPreferences.setGitHubTokenExpiresAt(payload.tokenExpiresAt)
            GitHubConfigTransferSummary(
                owner = payload.owner,
                repo = payload.repo,
                branch = payload.branch,
                apiBase = payload.apiBase,
                hasBackupPassphrase = payload.backupPassphrase != null
            )
        }
    }

    fun saveGitHubConfiguration(
        owner: String,
        repo: String,
        branch: String,
        apiBase: String = "https://api.github.com",
        onSaved: () -> Unit = {},
        onError: (Throwable) -> Unit = {}
    ) {
        safeLaunch {
            try {
                userPreferences.setGitHubConfiguration(
                    owner = owner,
                    repo = repo,
                    branch = branch,
                    apiBase = apiBase
                )
                onSaved()
            } catch (error: Exception) {
                onError(error)
                throw error
            }
        }
    }

    fun connectGitHubConfiguration(
        repoText: String,
        token: String,
        apiBase: String = "https://api.github.com",
        onResult: (Result<Unit>) -> Unit
    ) {
        safeLaunch {
            val result = runCatching {
                val normalizedApiBase = GitHubApiBase.validate(apiBase)
                val tokenToUse = token.ifBlank { remoteBackupCredentialsStore.githubToken.orEmpty() }
                check(tokenToUse.isNotBlank()) { "GitHub token is required" }
                val api = HttpGitHubApi(
                    tokenProvider = { tokenToUse },
                    apiBaseProvider = { normalizedApiBase }
                )
                val parsed = parseGitHubRepo(repoText)
                val (owner, repo) = withContext(Dispatchers.IO) {
                    if (parsed.first != null) {
                        parsed.first!! to parsed.second
                    } else {
                        api.getUser().login to parsed.second
                    }
                }
                withContext(Dispatchers.IO) {
                    val remoteRepo = try {
                        api.getRepo(owner, repo)
                    } catch (e: GitHubNotFoundException) {
                        val userLogin = api.getUser().login
                        if (owner == userLogin) {
                            api.createRepo(repo, private = true)
                        } else {
                            throw e
                        }
                    }
                    remoteRepo.requirePrivateWriteAccess()
                    // Check the branch before saving a connection that cannot complete first sync.
                    // Empty repositories return a distinct error with README instructions.
                    api.getRef(remoteRepo.owner, remoteRepo.name, remoteRepo.defaultBranch)
                    remoteBackupCredentialsStore.githubToken = tokenToUse
                    userPreferences.setGitHubConfiguration(
                        // The API's own owner login, not the possibly-stale one the user typed or
                        // parsed from the repo text - if the repo was renamed/transferred since,
                        // this is the canonical value sync should track going forward.
                        owner = remoteRepo.owner,
                        repo = remoteRepo.name,
                        branch = remoteRepo.defaultBranch,
                        apiBase = normalizedApiBase
                    )
                    userPreferences.setGitHubTokenExpiresAt(api.tokenExpiresAtEpochMillis)
                }
            }
            onResult(result)
        }
    }

    private fun parseGitHubRepo(repoText: String): Pair<String?, String> {
        val trimmed = repoText.trim()
        require(trimmed.isNotBlank()) { "GitHub repo is required" }
        val parts = trimmed.split("/", limit = 2)
        return if (parts.size == 2) {
            val owner = parts[0].trim()
            val repo = parts[1].trim()
            require(owner.isNotBlank() && repo.isNotBlank()) { "Enter the repo as owner/name" }
            owner to repo
        } else {
            null to trimmed
        }
    }

    fun saveRemoteBackupConfiguration(
        protocol: com.mj.yata.domain.model.RemoteBackupProtocol,
        useTls: Boolean,
        strictTls: Boolean,
        host: String,
        port: Int,
        username: String,
        remoteDir: String,
        authMethod: String,
        onSaved: () -> Unit = {},
        onError: (Throwable) -> Unit = {}
    ) {
        safeLaunch {
            try {
                userPreferences.setRemoteBackupConfiguration(
                    protocol = protocol,
                    useTls = useTls,
                    strictTls = strictTls,
                    host = host,
                    port = port,
                    username = username,
                    remoteDir = remoteDir,
                    authMethod = authMethod
                )
                onSaved()
            } catch (error: Exception) {
                onError(error)
                throw error
            }
        }
    }

    fun setSftpPassword(password: String) {
        remoteBackupCredentialsStore.password = password.ifBlank { null }
    }

    fun hasRemoteBackupPassword(): Boolean = remoteBackupCredentialsStore.password != null

    /** Passphrase the uploaded backup file is encrypted with; blank clears the remote backup setup. */
    fun setRemoteBackupPassphrase(passphrase: String) {
        remoteBackupCredentialsStore.backupPassphrase = passphrase.ifBlank { null }
    }

    /** Only whether one is set — the value itself is never read back into the UI. */
    fun hasRemoteBackupPassphrase(): Boolean = remoteBackupCredentialsStore.backupPassphrase != null

    /** The actual passphrase, for RemoteSyncScreen's explicit "reveal" action — losing this value
     * (e.g. an uninstall, which wipes the Keystore key `EncryptedSharedPreferences` decrypts with)
     * makes every encrypted remote backup already uploaded permanently unreadable, so the user
     * needs a deliberate way to copy it out to their own password manager. */
    fun getRemoteBackupPassphrase(): String? = remoteBackupCredentialsStore.backupPassphrase

    fun setSftpPrivateKey(pem: String, passphrase: String) {
        remoteBackupCredentialsStore.privateKeyPem = pem.ifBlank { null }
        remoteBackupCredentialsStore.passphrase = passphrase.ifBlank { null }
    }

    fun hasSftpKeyPassphrase(): Boolean = remoteBackupCredentialsStore.passphrase != null

    /** Host key isn't pinned here — the caller (Settings) decides whether to call
     * [pinSftpHostKey] with the returned fingerprint, since a first connection needs the user to
     * see and confirm it, and a changed one needs an explicit "trust anyway." */
    fun testSftpConnection(onResult: (SftpConnectionTestResult) -> Unit) {
        safeLaunch { onResult(backupOperations.testSftpConnection()) }
    }

    fun pinSftpHostKey(fingerprint: String) {
        safeLaunch { backupOperations.pinSftpHostKey(fingerprint) }
    }

    /** Persists an explicitly confirmed key, then performs the credential-authenticated test.
     * Keeping both operations in one coroutine prevents the test from racing the DataStore write. */
    fun pinAndTestSftpConnection(
        fingerprint: String,
        onResult: (SftpConnectionTestResult) -> Unit
    ) {
        safeLaunch {
            backupOperations.pinSftpHostKey(fingerprint)
            onResult(backupOperations.testSftpConnection())
        }
    }

    fun sftpBackupNow(onResult: (Result<Unit>) -> Unit) {
        backupOperations.cancelDebouncedBackup()
        safeLaunch { onResult(backupOperations.sftpBackupNow()) }
    }

    fun listSftpBackups(onResult: (Result<List<String>>) -> Unit) {
        safeLaunch { onResult(backupOperations.listSftpBackups()) }
    }

    fun restoreSftpBackup(filename: String, onResult: (Result<Unit>) -> Unit) {
        safeLaunch { onResult(backupOperations.restoreSftpBackup(filename)) }
    }

    fun listRemoteRestorePoints(limit: Int = Int.MAX_VALUE, forceRefresh: Boolean = false, onResult: (Result<List<RestorePoint>>) -> Unit) {
        safeLaunch { onResult(backupOperations.listRemoteRestorePoints(limit, forceRefresh)) }
    }

    fun restoreRemoteSnapshot(id: String, onResult: (Result<Unit>) -> Unit) {
        safeLaunch { onResult(backupOperations.restoreRemoteSnapshot(id)) }
    }

    fun restoreLatestRemoteSnapshot(onResult: (Result<RestorePoint>) -> Unit) {
        backupOperations.cancelDebouncedBackup()
        safeLaunch { onResult(backupOperations.restoreLatestRemoteSnapshot()) }
    }

    fun inspectRemoteSnapshot(id: String, onResult: (Result<com.mj.yata.domain.model.BackupSummary>) -> Unit) {
        safeLaunch { onResult(backupOperations.inspectRemoteSnapshot(id)) }
    }

    fun testFtpConnection(onResult: (Result<Unit>) -> Unit) {
        safeLaunch { onResult(backupOperations.testFtpConnection()) }
    }

    fun clearSelfHostedSyncLock(onResult: (Result<Unit>) -> Unit) {
        safeLaunch { onResult(backupOperations.clearSelfHostedSyncLock()) }
    }

    fun ftpBackupNow(onResult: (Result<Unit>) -> Unit) {
        backupOperations.cancelDebouncedBackup()
        safeLaunch { onResult(backupOperations.ftpBackupNow()) }
    }

    fun listFtpBackups(onResult: (Result<List<String>>) -> Unit) {
        safeLaunch { onResult(backupOperations.listFtpBackups()) }
    }

    fun restoreFtpBackup(filename: String, onResult: (Result<Unit>) -> Unit) {
        safeLaunch { onResult(backupOperations.restoreFtpBackup(filename)) }
    }

    fun inspectFtpBackup(filename: String, onResult: (Result<com.mj.yata.domain.model.BackupSummary>) -> Unit) {
        safeLaunch { onResult(backupOperations.inspectFtpBackup(filename)) }
    }

    fun inspectSftpBackup(filename: String, onResult: (Result<com.mj.yata.domain.model.BackupSummary>) -> Unit) {
        safeLaunch { onResult(backupOperations.inspectSftpBackup(filename)) }
    }

    fun seriesCompletionsFor(taskId: String, onResult: (List<Task>) -> Unit) {
        safeLaunch {
            onResult(repository.getSeriesCompletions(taskId))
        }
    }

    /**
     * The one backup schedule, covering every enabled destination. Still writes the old legacy
     * key so a downgrade to a build with per-destination schedules keeps the user's chosen cadence
     * rather than silently reverting to the default.
     */
    /** One visible retention setting for every off-device backup destination. */
    fun setRemoteBackupKeepCount(count: Int) {
        safeLaunch {
            userPreferences.setSftpKeepCount(count)
        }
    }

    fun compareWithLastSelfHostedBackup(onResult: (Result<BackupDiff>) -> Unit) {
        safeLaunch { onResult(backupOperations.compareWithLastSelfHostedBackup(tasks.value)) }
    }
}
