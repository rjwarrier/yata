package com.mj.yata.data.local.datastore

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.mj.yata.domain.model.AppFont
import com.mj.yata.domain.model.TaskTemplate
import com.mj.yata.domain.model.FocusTimer
import com.mj.yata.domain.model.BackgroundTint
import com.mj.yata.domain.model.ColorIntensity
import com.mj.yata.domain.model.DateAliasDefinition
import com.mj.yata.domain.model.DefaultDueDate
import com.mj.yata.domain.model.Holiday
import com.mj.yata.domain.model.QuickSnoozeSettings
import com.mj.yata.domain.model.MotionMode
import com.mj.yata.domain.model.SavedThemePreset
import com.mj.yata.domain.model.SubtaskCompletionAction
import com.mj.yata.domain.model.ThemeMode
import com.mj.yata.domain.model.DEFAULT_POSTPONEMENT_WARNING_THRESHOLD
import com.mj.yata.domain.model.MAX_POSTPONEMENT_WARNING_THRESHOLD
import com.mj.yata.domain.model.MIN_POSTPONEMENT_WARNING_THRESHOLD
import com.mj.yata.domain.model.DEFAULT_WEEKEND_DAYS
import com.mj.yata.util.decodeSalt
import com.mj.yata.util.encodeSalt
import com.mj.yata.util.EntitySortMode
import com.mj.yata.util.TaskSortMode
import com.mj.yata.util.generateSalt
import com.mj.yata.util.hashPin
import com.mj.yata.util.needsRehash
import com.mj.yata.util.verifyPin
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

interface TaskListPreferences {
    val defaultListIdFlow: Flow<String>
}

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "user_settings",
    corruptionHandler = ReplaceFileCorruptionHandler {
        Log.e("UserPreferences", "Preferences file was corrupt; replacing with defaults", it)
        emptyPreferences()
    }
)

data class UserPreferencesSnapshot(
    val themeMode: ThemeMode,
    val dynamicColorEnabled: Boolean
)

/**
 * One preference, in a form a backup file can carry. The type tag travels with the value because
 * DataStore keys are typed: rebuilding `booleanPreferencesKey("x")` vs `intPreferencesKey("x")` on
 * restore needs to know which, and JSON alone can't distinguish Int from Long from Float.
 */
data class PortableSetting(val name: String, val type: String, val value: Any)

@Singleton
class UserPreferences private constructor(
    private val context: Context,
    private val demoDataSafetyGate: com.mj.yata.data.demo.DemoDataSafetyGate,
    private val dataStore: DataStore<Preferences>
) : TaskListPreferences {

    @Inject constructor(
        @ApplicationContext context: Context,
        demoDataSafetyGate: com.mj.yata.data.demo.DemoDataSafetyGate = com.mj.yata.data.demo.DemoDataSafetyGate()
    ) : this(context, demoDataSafetyGate, context.dataStore)

    /** Isolated stores exercise the production persistence code without sharing app preferences. */
    internal constructor(context: Context, dataStore: DataStore<Preferences>) :
        this(context, com.mj.yata.data.demo.DemoDataSafetyGate(), dataStore)

    internal val focusTimerMutex = kotlinx.coroutines.sync.Mutex()

    /**
     * Every read below goes through this rather than `dataStore.data` directly. DataStore
     * surfaces a corrupted or unreadable prefs file as an IOException thrown *into the
     * collector*, which — since these flows back the theme, the feature flags and most of
     * Settings — would crash the UI on collection with no way for the user to recover. Falling
     * back to an empty Preferences means every `?:` default below applies instead, so a corrupt
     * file degrades to first-launch settings rather than an unopenable app. Only reads are
     * wrapped: a failing write should still surface to its caller.
     */
    private val prefsFlow: Flow<Preferences> = dataStore.data.catch { e ->
        if (e is IOException) {
            Log.e("UserPreferences", "Could not read preferences; falling back to defaults", e)
            emit(emptyPreferences())
        } else {
            throw e
        }
    }

    /**
     * Every per-setting flow below is derived from the one shared [prefsFlow], which emits a new
     * Preferences for a write to *any* key. Without the dedupe, changing one setting (or a sync
     * stamping its last-run time) re-emitted all of them, re-running every combine downstream —
     * the Today badge count and the Analytics rollup each re-walk the full task list — and
     * restarting collectLatest consumers such as the due-countdown minute ticker in
     * YataApplication. Only a change to the value a flow actually reads gets through now.
     */
    private inline fun <T> Flow<Preferences>.mapDistinct(
        crossinline transform: suspend (Preferences) -> T
    ): Flow<T> = map { transform(it) }.distinctUntilChanged()

    val markdownReferenceMemoryFlow: Flow<com.mj.yata.util.MarkdownReferenceMemory> = prefsFlow.mapDistinct { prefs ->
        com.mj.yata.util.MarkdownReferenceMemory(prefs[MARKDOWN_REMEMBER_MAPPINGS] ?: true,
            com.mj.yata.util.MarkdownReferenceCodec.decode(prefs[MARKDOWN_REFERENCE_MAPPINGS].orEmpty()))
    }
    suspend fun setMarkdownRememberMappings(enabled: Boolean) { dataStore.edit { it[MARKDOWN_REMEMBER_MAPPINGS] = enabled } }
    suspend fun setMarkdownReference(token: String, id: String?) {
        dataStore.edit { prefs ->
            val key = token.trim().lowercase()
            val current = com.mj.yata.util.MarkdownReferenceCodec.decode(prefs[MARKDOWN_REFERENCE_MAPPINGS].orEmpty()) - key
            prefs[MARKDOWN_REFERENCE_MAPPINGS] = com.mj.yata.util.MarkdownReferenceCodec.encode(if (id == null) current else current + (key to id))
        }
    }

    val snapshotFlow: Flow<UserPreferencesSnapshot> = prefsFlow.mapDistinct { prefs ->
        UserPreferencesSnapshot(
            themeMode = when (prefs[THEME_MODE]) {
                ThemeMode.LIGHT.name     -> ThemeMode.LIGHT
                ThemeMode.DARK.name      -> ThemeMode.DARK
                ThemeMode.AMOLED.name    -> ThemeMode.AMOLED
                else                     -> ThemeMode.SYSTEM
            },
            dynamicColorEnabled = prefs[DYNAMIC_COLOR_ENABLED] ?: true
        )
    }

    companion object {
        val MARKDOWN_REFERENCE_MAPPINGS = stringSetPreferencesKey("markdown_reference_mappings")
        val MARKDOWN_REMEMBER_MAPPINGS = booleanPreferencesKey("markdown_remember_mappings")
        /**
         * Preferences deliberately left out of a backup, by key name.
         *
         * - The app-lock PIN hash and its salt: a backup file is not the place for an
         *   authentication credential, especially when it can travel off-device. Restoring leaves
         *   app lock off, to be set again.
         * - Legacy cloud account values: old OAuth grants were per-device, so restored values would
         *   name an account the install could not actually use.
         * - The cached primary colour: derived from the live theme on every start.
         * - The profile photo Uri: an absolute path into *this* install's filesDir, meaningless in
         *   another. `JsonExporter` carries the photo bytes and rewrites the Uri itself.
         */
        val NON_PORTABLE_KEYS = setOf(
            "demo_mode_enabled",
            "app_lock_enabled",
            "app_lock_pin_hash",
            "app_lock_pin_salt",
            "app_lock_timeout_minutes",
            "app_lock_pin_length",
            "app_lock_failed_attempts",
            "app_lock_locked_until",
            "cloud_backup_enabled",
            "cloud_backup_account_email",
            "cloud_backup_last_at",
            "cloud_backup_wifi_only",
            "cloud_backup_interval_minutes",
            "cloud_backup_archive_months",
            "cloud_backup_keep_count",
            "sftp_last_backup_at",
            "sftp_host_key_fingerprint",
            "github_token_expires_at",
            "github_last_head_sha",
            "github_last_canonical_hash",
            "auto_backup_last_fingerprint",
            "markdown_reference_mappings",
            "markdown_remember_mappings",
            "auto_backup_last_at",
            "last_primary_argb",
            "user_photo_uri",
            "focus_timer_task_id",
            "focus_timer_started_at",
            // Backed by a per-device runtime permission, so it can't follow a restore or sync.
            "show_calendar_events"
        )

        val AUTO_ASSIGN_TO_ME       = booleanPreferencesKey("auto_assign_to_me")
        val THEME_MODE              = stringPreferencesKey("theme_mode")
        val APP_FONT                = stringPreferencesKey("app_font")
        val COLOR_INTENSITY         = stringPreferencesKey("color_intensity")
        val BACKGROUND_TINT         = stringPreferencesKey("background_tint")
        val USER_NAME               = stringPreferencesKey("user_name")
        val USER_EMAIL              = stringPreferencesKey("user_email")
        val USER_PHOTO_URI          = stringPreferencesKey("user_photo_uri")
        val DEFAULT_LIST_ID         = stringPreferencesKey("default_list_id")
        val DEFAULT_PROJECT_ID      = stringPreferencesKey("default_project_id")
        val DEFAULT_TAG_IDS         = stringSetPreferencesKey("default_tag_ids")
        val DEFAULT_ESTIMATE_MINUTES = intPreferencesKey("default_estimate_minutes")
        val POSTPONEMENT_WARNING_THRESHOLD = intPreferencesKey("postponement_warning_threshold")
        val WEEKEND_DAYS            = stringSetPreferencesKey("weekend_days")
        val HOLIDAYS                = stringSetPreferencesKey("holidays")
        val OBSERVE_NON_WORKING_DAYS = booleanPreferencesKey("observe_non_working_days")
        val START_OF_WEEK_SUNDAY    = booleanPreferencesKey("start_of_week_sunday")
        val DEFAULT_REMINDER_HOUR   = intPreferencesKey("default_reminder_hour")
        val DEFAULT_REMINDER_MINUTE = intPreferencesKey("default_reminder_minute")
        val UI_SCALE                = floatPreferencesKey("ui_scale")
        val DYNAMIC_COLOR_ENABLED   = booleanPreferencesKey("dynamic_color_enabled")
        val PEOPLE_FEATURE_ENABLED   = booleanPreferencesKey("people_feature_enabled")
        val TAGS_FEATURE_ENABLED     = booleanPreferencesKey("tags_feature_enabled")
        val PROJECTS_FEATURE_ENABLED = booleanPreferencesKey("projects_feature_enabled")
        val CLOUD_BACKUP_INTERVAL_MINUTES = longPreferencesKey("cloud_backup_interval_minutes")
        // Legacy Drive-era keys are kept only so snapshot export/import can ignore them and old
        // installs can carry their chosen cadence forward.
        val LOCAL_BACKUP_ENABLED    = booleanPreferencesKey("local_backup_enabled")
        val LOCAL_BACKUP_LAST_AT    = longPreferencesKey("local_backup_last_at")
        val LOCAL_BACKUP_INTERVAL_MINUTES = longPreferencesKey("local_backup_interval_minutes")
        // Self-hosted backup (SFTP or FTP/FTPS) -- key names keep the "sftp" prefix from when
        // this was SFTP-only, but enabled/host/port/username/remoteDir/interval/lastBackupAt are
        // now shared by both protocols: a self-hosted user has one server, not two, and the
        // REMOTE_BACKUP_PROTOCOL choice below just picks which transport talks to it. authMethod
        // and hostKeyFingerprint stay SFTP-only -- FTP has no key-based auth and no host-key
        // concept. Only non-secret config lives here -- password/private key/passphrase are in
        // RemoteBackupCredentialsStore's EncryptedSharedPreferences instead, never in plain
        // DataStore. hostKeyFingerprint is TOFU-pinned on first successful SFTP connection (not
        // itself sensitive -- it's the server's public key fingerprint) and every later
        // connection must match it exactly or the connection is refused.
        val SFTP_BACKUP_ENABLED     = booleanPreferencesKey("sftp_backup_enabled")
        val SFTP_HOST               = stringPreferencesKey("sftp_host")
        val SFTP_PORT               = intPreferencesKey("sftp_port")
        val SFTP_USERNAME           = stringPreferencesKey("sftp_username")
        val SFTP_AUTH_METHOD        = stringPreferencesKey("sftp_auth_method")
        val SFTP_REMOTE_DIR         = stringPreferencesKey("sftp_remote_dir")
        val SFTP_INTERVAL_MINUTES   = longPreferencesKey("sftp_interval_minutes")
        val SFTP_LAST_BACKUP_AT     = longPreferencesKey("sftp_last_backup_at")
        val SFTP_KEEP_COUNT         = intPreferencesKey("sftp_keep_count")
        val BACKUP_INTERVAL_MINUTES = longPreferencesKey("backup_interval_minutes")
        val SFTP_HOST_KEY_FINGERPRINT = stringPreferencesKey("sftp_host_key_fingerprint")
        val REMOTE_BACKUP_PROTOCOL  = stringPreferencesKey("remote_backup_protocol")
        // Plain FTP sends the password and the whole backup in the clear -- defaults to true
        // (FTPS, explicit AUTH TLS) and is only ever false if the user deliberately opts out,
        // which the config dialog makes an explicit, warned choice rather than a quiet toggle.
        val FTP_USE_TLS             = booleanPreferencesKey("ftp_use_tls")
        // On by default for new FTPS configs: commons-net's FTPSClient only checks the
        // certificate chain unless this is enabled, so strict mode is the safe default. Existing
        // installs that explicitly saved false keep that compatibility setting.
        val FTP_STRICT_TLS          = booleanPreferencesKey("ftp_strict_tls")
        val GITHUB_OWNER            = stringPreferencesKey("github_owner")
        val GITHUB_REPO             = stringPreferencesKey("github_repo")
        val GITHUB_BRANCH           = stringPreferencesKey("github_branch")
        val GITHUB_API_BASE         = stringPreferencesKey("github_api_base")
        val GITHUB_TOKEN_EXPIRES_AT = longPreferencesKey("github_token_expires_at")
        val GITHUB_LAST_HEAD_SHA    = stringPreferencesKey("github_last_head_sha")
        val GITHUB_LAST_CANONICAL_HASH = stringPreferencesKey("github_last_canonical_hash")
        // Lets UnifiedBackupWorker's scheduled run skip entirely when nothing changed since the
        // last time it settled - see AutoBackupGate. Device-local, like the GitHub sync-state keys
        // above, so it's excluded from NON_PORTABLE_KEYS rather than carried into a backup/restore.
        val AUTO_BACKUP_LAST_FINGERPRINT = stringPreferencesKey("auto_backup_last_fingerprint")
        val AUTO_BACKUP_LAST_AT     = longPreferencesKey("auto_backup_last_at")
        // The theme_schedule_* keys that lived here went with the SCHEDULED theme mode. Any values
        // already written stay in the file harmlessly — nothing reads that name any more.
        val REDUCE_MOTION_ENABLED   = booleanPreferencesKey("reduce_motion_enabled")
        val ENHANCED_M3_THEMING_ENABLED = booleanPreferencesKey("enhanced_m3_theming_enabled")
        val FLOATING_BOTTOM_NAV_ENABLED = booleanPreferencesKey("floating_bottom_nav_enabled")
        val BOTTOM_NAV_LABELS_ENABLED = booleanPreferencesKey("bottom_nav_labels_enabled")
        val DEMO_MODE_ENABLED = booleanPreferencesKey("demo_mode_enabled")
        val CUSTOM_THEME_SEED_COLOR = intPreferencesKey("custom_theme_seed_color")
        val COMPLETION_SOUND_ENABLED = booleanPreferencesKey("completion_sound_enabled")
        val VOICE_RECOGNITION_LANGUAGE = stringPreferencesKey("voice_recognition_language")
        val TEXT_SCALE              = floatPreferencesKey("text_scale")
        val TASK_ROW_DENSITY        = stringPreferencesKey("task_row_density")
        val HAPTICS_ENABLED         = booleanPreferencesKey("haptics_enabled")
        val TASK_SWIPE_ACTIONS_ENABLED = booleanPreferencesKey("task_swipe_actions_enabled")
        val SWIPE_RIGHT_ACTION      = stringPreferencesKey("swipe_right_action")
        val SWIPE_LEFT_ACTION       = stringPreferencesKey("swipe_left_action")
        val STARTUP_TAB             = stringPreferencesKey("startup_tab")
        val CONFETTI_ENABLED        = booleanPreferencesKey("confetti_enabled")
        val TIME_FORMAT             = stringPreferencesKey("time_format")
        val DATE_FORMAT             = stringPreferencesKey("date_format")
        val TASK_CARD_BACKGROUND    = booleanPreferencesKey("task_card_background")
        val APP_LOCK_ENABLED        = booleanPreferencesKey("app_lock_enabled")
        val APP_LOCK_PIN_SALT       = stringPreferencesKey("app_lock_pin_salt")
        val APP_LOCK_PIN_HASH       = stringPreferencesKey("app_lock_pin_hash")
        val APP_LOCK_TIMEOUT_MINUTES = intPreferencesKey("app_lock_timeout_minutes")
        val APP_LOCK_PIN_LENGTH     = intPreferencesKey("app_lock_pin_length")
        val APP_LOCK_FAILED_ATTEMPTS = intPreferencesKey("app_lock_failed_attempts")
        val APP_LOCK_LOCKED_UNTIL   = longPreferencesKey("app_lock_locked_until")
        val TODAY_TAB_ENABLED       = booleanPreferencesKey("today_tab_enabled")
        val UPCOMING_TAB_ENABLED    = booleanPreferencesKey("upcoming_tab_enabled")
        val FAB_POSITION            = stringPreferencesKey("fab_position")
        val HIDE_COMPLETED_TODAY    = booleanPreferencesKey("hide_completed_today")
        val HIDE_COMPLETED_NEXT_DAYS = booleanPreferencesKey("hide_completed_next_days")
        val TODAY_SHOW_UPCOMING_WHEN_EMPTY = booleanPreferencesKey("today_show_upcoming_when_empty")
        val DUE_COUNTDOWN_ENABLED  = booleanPreferencesKey("due_countdown_enabled")
        val HIDE_COMPLETED_PROJECT  = booleanPreferencesKey("hide_completed_project")
        val HIDE_COMPLETED_LIST     = booleanPreferencesKey("hide_completed_list")
        val HIDE_COMPLETED_PERSON   = booleanPreferencesKey("hide_completed_person")
        val LAST_HOME_TAB           = intPreferencesKey("last_home_tab")
        val HAS_SEEN_WELCOME       = booleanPreferencesKey("has_seen_welcome")
        val LAST_PRIMARY_ARGB      = intPreferencesKey("last_primary_argb")
        val SAVED_SMART_FILTER_SETS = stringSetPreferencesKey("saved_smart_filter_sets")
        val TASK_TEMPLATES         = stringSetPreferencesKey("task_templates")
        val FOCUS_TIMER_TASK_ID    = stringPreferencesKey("focus_timer_task_id")
        val FOCUS_TIMER_STARTED_AT = longPreferencesKey("focus_timer_started_at")
        val SHOW_CALENDAR_EVENTS   = booleanPreferencesKey("show_calendar_events")
        val RECENT_TASK_IDS       = stringPreferencesKey("recent_task_ids")
        // Sort mode per screen, persisted alongside HIDE_COMPLETED_* above — both are
        // per-screen view state the user expects to survive navigating away and back.
        val SORT_MODE_TODAY       = stringPreferencesKey("sort_mode_today")
        val SORT_MODE_PROJECT     = stringPreferencesKey("sort_mode_project")
        val SORT_MODE_LIST        = stringPreferencesKey("sort_mode_list")
        val SORT_MODE_PERSON      = stringPreferencesKey("sort_mode_person")
        val DEFAULT_DUE_DATE      = stringPreferencesKey("default_due_date")
        val DEFAULT_PRIORITY      = stringPreferencesKey("default_priority")
        val SUBTASK_COMPLETION_ACTION = stringPreferencesKey("subtask_completion_action")
        // Days a soft-deleted task stays in Trash before purgeOldTrash removes it. 0 = keep
        // forever; the purge is skipped entirely rather than treating 0 as "delete immediately".
        val TRASH_RETENTION_DAYS  = intPreferencesKey("trash_retention_days")
        // Days after completion before a task is auto-archived. 0 = off (default),
        // so this never shelves anything unless the user opts in.
        val AUTO_ARCHIVE_DAYS     = intPreferencesKey("auto_archive_days")
        // Background notification controls. Both default to on, matching the behaviour before
        // they were configurable — these workers previously ran unconditionally.
        val DAILY_AGENDA_ENABLED  = booleanPreferencesKey("daily_agenda_enabled")
        val DAILY_AGENDA_HOUR     = intPreferencesKey("daily_agenda_hour")
        val DAILY_AGENDA_MINUTE   = intPreferencesKey("daily_agenda_minute")
        val OVERDUE_NUDGES_ENABLED = booleanPreferencesKey("overdue_nudges_enabled")
        // Off by default — deferring a reminder is a bigger behavioral change than the reminder
        // itself, so this needs an explicit opt-in rather than silently changing when notifications
        // land for every existing install. Defaults (22:00-07:00) only take effect once enabled.
        val QUIET_HOURS_ENABLED   = booleanPreferencesKey("quiet_hours_enabled")
        val QUIET_HOURS_START_HOUR = intPreferencesKey("quiet_hours_start_hour")
        val QUIET_HOURS_START_MINUTE = intPreferencesKey("quiet_hours_start_minute")
        val QUIET_HOURS_END_HOUR = intPreferencesKey("quiet_hours_end_hour")
        val QUIET_HOURS_END_MINUTE = intPreferencesKey("quiet_hours_end_minute")
        // Seconds an undo stays available after a delete. 4 matches the old SnackbarDuration.Short.
        val UNDO_WINDOW_SECONDS   = intPreferencesKey("undo_window_seconds")
        val SNOOZE_TONIGHT_HOUR   = intPreferencesKey("snooze_tonight_hour")
        val SNOOZE_TONIGHT_MINUTE = intPreferencesKey("snooze_tonight_minute")
        val SNOOZE_TOMORROW_HOUR  = intPreferencesKey("snooze_tomorrow_hour")
        val SNOOZE_TOMORROW_MINUTE = intPreferencesKey("snooze_tomorrow_minute")
        val SORT_MODE_TAG_DETAIL  = stringPreferencesKey("sort_mode_tag_detail")
        val SORT_MODE_TAGS_TAB    = stringPreferencesKey("sort_mode_tags_tab")
        val SORT_MODE_PEOPLE_TAB  = stringPreferencesKey("sort_mode_people_tab")
        val MOTION_MODE           = stringPreferencesKey("motion_mode")
        val DATE_ALIASES          = stringSetPreferencesKey("date_aliases")
        val SAVED_THEME_PRESETS   = stringSetPreferencesKey("saved_theme_presets")
        val TASKER_INTEGRATION_ENABLED = booleanPreferencesKey("tasker_integration_enabled")
    }

    /** Unknown/absent values fall back to the enum default rather than throwing — a persisted
     * name can go stale if an enum constant is ever renamed or removed. */
    private fun taskSortModeOf(raw: String?): TaskSortMode =
        TaskSortMode.entries.firstOrNull { it.name == raw } ?: TaskSortMode.MANUAL

    private fun entitySortModeOf(raw: String?): EntitySortMode =
        EntitySortMode.entries.firstOrNull { it.name == raw } ?: EntitySortMode.NAME_ASC

    val themeModeFlow: Flow<ThemeMode> = prefsFlow.mapDistinct { prefs ->
        when (prefs[THEME_MODE]) {
            ThemeMode.LIGHT.name     -> ThemeMode.LIGHT
            ThemeMode.DARK.name      -> ThemeMode.DARK
            ThemeMode.AMOLED.name    -> ThemeMode.AMOLED
            else                     -> ThemeMode.SYSTEM
        }
    }

    // Dark from 9pm to 7am by default.

    val motionModeFlow: Flow<MotionMode> = prefsFlow.mapDistinct { prefs ->
        MotionMode.entries.firstOrNull { it.name == prefs[MOTION_MODE] }
            ?: if (prefs[REDUCE_MOTION_ENABLED] == true) MotionMode.REDUCED else MotionMode.FULL
    }
    val reduceMotionEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { prefs ->
        val mode = MotionMode.entries.firstOrNull { it.name == prefs[MOTION_MODE] }
        when (mode) {
            MotionMode.REDUCED, MotionMode.OFF -> true
            MotionMode.FULL -> false
            null -> prefs[REDUCE_MOTION_ENABLED] ?: false
        }
    }
    val enhancedM3ThemingEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[ENHANCED_M3_THEMING_ENABLED] ?: false }
    val floatingBottomNavEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[FLOATING_BOTTOM_NAV_ENABLED] ?: false }
    val bottomNavLabelsEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[BOTTOM_NAV_LABELS_ENABLED] ?: true }
    val demoModeEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[DEMO_MODE_ENABLED] ?: false }

    /** Non-null means a seed-color theme (preset or custom) is active; null means the app's
     * default warm coral palette. Ignored entirely when Material You dynamic color is on. */
    val customThemeSeedColorFlow: Flow<Int?> = prefsFlow.mapDistinct { it[CUSTOM_THEME_SEED_COLOR] }
    val completionSoundEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[COMPLETION_SOUND_ENABLED] ?: true }
    val voiceRecognitionLanguageFlow: Flow<String> = prefsFlow.mapDistinct { it[VOICE_RECOGNITION_LANGUAGE] ?: "default" }
    val textScaleFlow: Flow<Float> = prefsFlow.mapDistinct { it[TEXT_SCALE] ?: 1.0f }
    val taskRowDensityFlow: Flow<com.mj.yata.domain.model.TaskRowDensity> = prefsFlow.mapDistinct { prefs ->
        when (prefs[TASK_ROW_DENSITY]) {
            com.mj.yata.domain.model.TaskRowDensity.COMPACT.name -> com.mj.yata.domain.model.TaskRowDensity.COMPACT
            com.mj.yata.domain.model.TaskRowDensity.SPACIOUS.name -> com.mj.yata.domain.model.TaskRowDensity.SPACIOUS
            else -> com.mj.yata.domain.model.TaskRowDensity.COMFORTABLE
        }
    }
    val hapticsEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[HAPTICS_ENABLED] ?: true }
    val taskSwipeActionsEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[TASK_SWIPE_ACTIONS_ENABLED] ?: true }
    // Defaults reproduce the behaviour from before the directions were configurable.
    val swipeRightActionFlow: Flow<com.mj.yata.domain.model.SwipeAction> = prefsFlow.mapDistinct { prefs ->
        com.mj.yata.domain.model.SwipeAction.entries.firstOrNull { it.name == prefs[SWIPE_RIGHT_ACTION] }
            ?: com.mj.yata.domain.model.SwipeAction.COMPLETE
    }
    val swipeLeftActionFlow: Flow<com.mj.yata.domain.model.SwipeAction> = prefsFlow.mapDistinct { prefs ->
        com.mj.yata.domain.model.SwipeAction.entries.firstOrNull { it.name == prefs[SWIPE_LEFT_ACTION] }
            ?: com.mj.yata.domain.model.SwipeAction.DELETE
    }
    val startupTabFlow: Flow<com.mj.yata.domain.model.StartupTab> = prefsFlow.mapDistinct { prefs ->
        com.mj.yata.domain.model.StartupTab.entries.firstOrNull { it.name == prefs[STARTUP_TAB] }
            ?: com.mj.yata.domain.model.StartupTab.LAST_USED
    }
    // Separate from Reduce Motion on purpose: turning the confetti off shouldn't cost you every
    // other animation in the app, which is the only way it could be done before.
    val confettiEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[CONFETTI_ENABLED] ?: true }
    val timeFormatFlow: Flow<com.mj.yata.domain.model.TimeFormat> = prefsFlow.mapDistinct { prefs ->
        com.mj.yata.domain.model.TimeFormat.entries.firstOrNull { it.name == prefs[TIME_FORMAT] }
            ?: com.mj.yata.domain.model.TimeFormat.SYSTEM
    }
    val dateFormatFlow: Flow<com.mj.yata.domain.model.DateFormat> = prefsFlow.mapDistinct { prefs ->
        com.mj.yata.domain.model.DateFormat.entries.firstOrNull { it.name == prefs[DATE_FORMAT] }
            ?: com.mj.yata.domain.model.DateFormat.SYSTEM
    }
    val dateAliasDefinitionsFlow: Flow<Set<String>> = prefsFlow.mapDistinct { it[DATE_ALIASES] ?: emptySet() }
    val savedThemePresetsFlow: Flow<Set<String>> = prefsFlow.mapDistinct { it[SAVED_THEME_PRESETS] ?: emptySet() }
    // Off by default: the plugin's FIRE_SETTING receiver (CreateTaskRunner, via
    // taskerpluginlibrary) is exported with no permission requirement -- inherent to how the
    // Locale/Tasker plugin API works, not something an app can enforce on the sender -- so any
    // other app on the device can trigger it while this is on. Defaulting off means that exposure
    // requires an explicit, informed choice rather than existing for everyone who never opened
    // this setting.
    val taskerIntegrationEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[TASKER_INTEGRATION_ENABLED] ?: false }

    // Off by default: the flat list is the app's existing look, and this changes every task list
    // at once, so it has to be something a user opts into rather than finds applied after update.
    val taskCardBackgroundFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[TASK_CARD_BACKGROUND] ?: false }
    val appLockEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[APP_LOCK_ENABLED] ?: false }
    val appLockPinSetFlow: Flow<Boolean> = prefsFlow.mapDistinct { !it[APP_LOCK_PIN_HASH].isNullOrBlank() }
    val appLockTimeoutMinutesFlow: Flow<Int> = prefsFlow.mapDistinct { it[APP_LOCK_TIMEOUT_MINUTES] ?: 0 }
    val todayTabEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[TODAY_TAB_ENABLED] ?: true }
    val upcomingTabEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[UPCOMING_TAB_ENABLED] ?: true }
    val fabPositionFlow: Flow<com.mj.yata.domain.model.FabPosition> = prefsFlow.mapDistinct { prefs ->
        when (prefs[FAB_POSITION]) {
            com.mj.yata.domain.model.FabPosition.LEFT.name -> com.mj.yata.domain.model.FabPosition.LEFT
            com.mj.yata.domain.model.FabPosition.HIDDEN.name -> com.mj.yata.domain.model.FabPosition.HIDDEN
            else -> com.mj.yata.domain.model.FabPosition.RIGHT
        }
    }

    val appFontFlow: Flow<AppFont> = prefsFlow.mapDistinct { prefs ->
        when (prefs[APP_FONT]) {
            AppFont.JETBRAINS_MONO.name -> AppFont.JETBRAINS_MONO
            else                        -> AppFont.INTER
        }
    }

    // Both default to their no-op stop, so an existing install looks identical until the slider
    // is actually moved. Unknown names fall back the same way every other enum preference here
    // does, rather than throwing on a value written by a newer build.
    val colorIntensityFlow: Flow<ColorIntensity> = prefsFlow.mapDistinct { prefs ->
        ColorIntensity.entries.firstOrNull { it.name == prefs[COLOR_INTENSITY] } ?: ColorIntensity.NORMAL
    }

    val backgroundTintFlow: Flow<BackgroundTint> = prefsFlow.mapDistinct { prefs ->
        BackgroundTint.entries.firstOrNull { it.name == prefs[BACKGROUND_TINT] } ?: BackgroundTint.SOFT
    }

    val userNameFlow: Flow<String> = prefsFlow.mapDistinct { it[USER_NAME] ?: "" }
    val userEmailFlow: Flow<String> = prefsFlow.mapDistinct { it[USER_EMAIL] ?: "" }
    val userPhotoUriFlow: Flow<String?> = prefsFlow.mapDistinct { it[USER_PHOTO_URI] }

    override val defaultListIdFlow: Flow<String> = prefsFlow.mapDistinct { it[DEFAULT_LIST_ID] ?: "" }

    val startOfWeekSundayFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[START_OF_WEEK_SUNDAY] ?: true }
    val defaultReminderHourFlow: Flow<Int> = prefsFlow.mapDistinct { it[DEFAULT_REMINDER_HOUR] ?: 9 }
    val defaultReminderMinuteFlow: Flow<Int> = prefsFlow.mapDistinct { it[DEFAULT_REMINDER_MINUTE] ?: 0 }
    val uiScaleFlow: Flow<Float> = prefsFlow.mapDistinct { it[UI_SCALE] ?: 1.0f }
    val dynamicColorEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[DYNAMIC_COLOR_ENABLED] ?: true }
    val peopleFeatureEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[PEOPLE_FEATURE_ENABLED] ?: true }
    val tagsFeatureEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[TAGS_FEATURE_ENABLED] ?: true }
    val projectsFeatureEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[PROJECTS_FEATURE_ENABLED] ?: true }
    // Default matches the old periodic backup schedule (1 day) — WorkManager enforces a
    // 15-minute floor on periodic work, so this is clamped the same way on write.
    val localBackupEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[LOCAL_BACKUP_ENABLED] ?: false }
    val localBackupLastAtFlow: Flow<Long?> = prefsFlow.mapDistinct { it[LOCAL_BACKUP_LAST_AT] }
    val localBackupIntervalMinutesFlow: Flow<Long> = prefsFlow.mapDistinct { it[LOCAL_BACKUP_INTERVAL_MINUTES] ?: (24 * 60L) }
    val sftpBackupEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[SFTP_BACKUP_ENABLED] ?: false }
    val sftpHostFlow: Flow<String> = prefsFlow.mapDistinct { it[SFTP_HOST] ?: "" }
    val sftpPortFlow: Flow<Int> = prefsFlow.mapDistinct { it[SFTP_PORT] ?: 22 }
    val sftpUsernameFlow: Flow<String> = prefsFlow.mapDistinct { it[SFTP_USERNAME] ?: "" }
    val sftpAuthMethodFlow: Flow<String> = prefsFlow.mapDistinct { it[SFTP_AUTH_METHOD]?.takeIf { m -> m == "PASSWORD" || m == "PRIVATE_KEY" } ?: "PASSWORD" }
    val sftpRemoteDirFlow: Flow<String> = prefsFlow.mapDistinct { it[SFTP_REMOTE_DIR] ?: "/yata-backups" }
    val sftpIntervalMinutesFlow: Flow<Long> = prefsFlow.mapDistinct { it[SFTP_INTERVAL_MINUTES] ?: (24 * 60L) }
    val sftpLastBackupAtFlow: Flow<Long?> = prefsFlow.mapDistinct { it[SFTP_LAST_BACKUP_AT] }
    /** Shared by both self-hosted protocols. Clamped on
     * read so a corrupt or hand-edited value can't prune every backup off the server. */
    val sftpKeepCountFlow: Flow<Int> = prefsFlow.mapDistinct { (it[SFTP_KEEP_COUNT] ?: 5).coerceIn(2, 15) }

    /**
     * How often the single scheduled backup runs, covering every enabled destination.
     *
     * Falls back to whatever the legacy remote schedule was set to before the schedules
     * were merged, so an existing user's backups carry on at the cadence they chose rather than
     * silently resetting to the default.
     */
    val backupIntervalMinutesFlow: Flow<Long> = prefsFlow.mapDistinct { prefs ->
        prefs[BACKUP_INTERVAL_MINUTES]
            ?: prefs[CLOUD_BACKUP_INTERVAL_MINUTES]
            ?: (24 * 60L)
    }
    val sftpHostKeyFingerprintFlow: Flow<String?> = prefsFlow.mapDistinct { it[SFTP_HOST_KEY_FINGERPRINT] }
    val remoteBackupProtocolFlow: Flow<com.mj.yata.domain.model.RemoteBackupProtocol> = prefsFlow.mapDistinct { prefs ->
        when (prefs[REMOTE_BACKUP_PROTOCOL]) {
            com.mj.yata.domain.model.RemoteBackupProtocol.FTP.name -> com.mj.yata.domain.model.RemoteBackupProtocol.FTP
            com.mj.yata.domain.model.RemoteBackupProtocol.GITHUB.name -> com.mj.yata.domain.model.RemoteBackupProtocol.GITHUB
            else -> com.mj.yata.domain.model.RemoteBackupProtocol.SFTP
        }
    }
    val ftpUseTlsFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[FTP_USE_TLS] ?: true }
    val ftpStrictTlsFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[FTP_STRICT_TLS] ?: true }
    val githubOwnerFlow: Flow<String> = prefsFlow.mapDistinct { it[GITHUB_OWNER] ?: "" }
    val githubRepoFlow: Flow<String> = prefsFlow.mapDistinct { it[GITHUB_REPO] ?: "" }
    val githubBranchFlow: Flow<String> = prefsFlow.mapDistinct { it[GITHUB_BRANCH] ?: "" }
    val githubApiBaseFlow: Flow<String> = prefsFlow.mapDistinct { it[GITHUB_API_BASE] ?: "https://api.github.com" }
    val githubTokenExpiresAtFlow: Flow<Long?> = prefsFlow.mapDistinct { it[GITHUB_TOKEN_EXPIRES_AT] }
    val githubLastHeadShaFlow: Flow<String?> = prefsFlow.mapDistinct { it[GITHUB_LAST_HEAD_SHA] }
    val githubLastCanonicalHashFlow: Flow<String?> = prefsFlow.mapDistinct { it[GITHUB_LAST_CANONICAL_HASH] }
    val autoBackupLastFingerprintFlow: Flow<String?> = prefsFlow.mapDistinct { it[AUTO_BACKUP_LAST_FINGERPRINT] }
    val autoBackupLastAtFlow: Flow<Long?> = prefsFlow.mapDistinct { it[AUTO_BACKUP_LAST_AT] }
    val hideCompletedTodayFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[HIDE_COMPLETED_TODAY] ?: false }
    val hideCompletedNextDaysFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[HIDE_COMPLETED_NEXT_DAYS] ?: false }
    val todayShowUpcomingWhenEmptyFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[TODAY_SHOW_UPCOMING_WHEN_EMPTY] ?: false }
    val dueCountdownEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[DUE_COUNTDOWN_ENABLED] ?: true }
    val hideCompletedProjectFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[HIDE_COMPLETED_PROJECT] ?: false }
    val hideCompletedListFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[HIDE_COMPLETED_LIST] ?: false }
    val hideCompletedPersonFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[HIDE_COMPLETED_PERSON] ?: false }
    val sortModeTodayFlow: Flow<TaskSortMode> = prefsFlow.mapDistinct { taskSortModeOf(it[SORT_MODE_TODAY]) }
    val sortModeProjectFlow: Flow<TaskSortMode> = prefsFlow.mapDistinct { taskSortModeOf(it[SORT_MODE_PROJECT]) }
    val sortModeListFlow: Flow<TaskSortMode> = prefsFlow.mapDistinct { taskSortModeOf(it[SORT_MODE_LIST]) }
    val sortModePersonFlow: Flow<TaskSortMode> = prefsFlow.mapDistinct { taskSortModeOf(it[SORT_MODE_PERSON]) }
    /** Defaults applied to a newly created task. TODAY preserves the previous hardcoded behavior. */
    val defaultDueDateFlow: Flow<DefaultDueDate> = prefsFlow.mapDistinct { prefs ->
        DefaultDueDate.entries.firstOrNull { it.name == prefs[DEFAULT_DUE_DATE] } ?: DefaultDueDate.TODAY
    }
    /** One of Task.priority's values: "none" | "low" | "med" | "high". */
    val defaultPriorityFlow: Flow<String> = prefsFlow.mapDistinct { prefs ->
        prefs[DEFAULT_PRIORITY]?.takeIf { it in setOf("none", "low", "med", "high") } ?: "none"
    }
    val defaultProjectIdFlow: Flow<String> = prefsFlow.mapDistinct { prefs -> prefs[DEFAULT_PROJECT_ID] ?: "" }
    val defaultTagIdsFlow: Flow<Set<String>> = prefsFlow.mapDistinct { prefs -> prefs[DEFAULT_TAG_IDS] ?: emptySet() }
    val defaultEstimateMinutesFlow: Flow<Int?> = prefsFlow.mapDistinct { prefs ->
        prefs[DEFAULT_ESTIMATE_MINUTES]?.takeIf { it > 0 }
    }
    val postponementWarningThresholdFlow: Flow<Int> = prefsFlow.mapDistinct { prefs ->
        (prefs[POSTPONEMENT_WARNING_THRESHOLD] ?: DEFAULT_POSTPONEMENT_WARNING_THRESHOLD)
            .coerceIn(MIN_POSTPONEMENT_WARNING_THRESHOLD, MAX_POSTPONEMENT_WARNING_THRESHOLD)
    }
    val weekendDaysFlow: Flow<Set<String>> = prefsFlow.mapDistinct { prefs ->
        prefs[WEEKEND_DAYS] ?: DEFAULT_WEEKEND_DAYS
    }
    val holidaysFlow: Flow<Set<String>> = prefsFlow.mapDistinct { prefs -> prefs[HOLIDAYS] ?: emptySet() }
    /** Off by default — shifting what counts as "due" is a bigger behavioral change than the
     * weekend/holiday reschedule *warning*, which only ever informs and never alters filtering,
     * overdue counts, or notifications on its own. */
    val observeNonWorkingDaysFlow: Flow<Boolean> = prefsFlow.mapDistinct { prefs -> prefs[OBSERVE_NON_WORKING_DAYS] ?: false }
    val subtaskCompletionActionFlow: Flow<SubtaskCompletionAction> = prefsFlow.mapDistinct { prefs ->
        SubtaskCompletionAction.entries.firstOrNull { it.name == prefs[SUBTASK_COMPLETION_ACTION] }
            ?: SubtaskCompletionAction.ASK
    }
    val trashRetentionDaysFlow: Flow<Int> = prefsFlow.mapDistinct { it[TRASH_RETENTION_DAYS] ?: 30 }
    val autoArchiveDaysFlow: Flow<Int> = prefsFlow.mapDistinct { it[AUTO_ARCHIVE_DAYS] ?: 0 }
    val dailyAgendaEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[DAILY_AGENDA_ENABLED] ?: true }
    val dailyAgendaHourFlow: Flow<Int> = prefsFlow.mapDistinct { it[DAILY_AGENDA_HOUR] ?: 7 }
    val dailyAgendaMinuteFlow: Flow<Int> = prefsFlow.mapDistinct { it[DAILY_AGENDA_MINUTE] ?: 30 }
    val overdueNudgesEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[OVERDUE_NUDGES_ENABLED] ?: true }
    val quietHoursEnabledFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[QUIET_HOURS_ENABLED] ?: false }
    val quietHoursStartHourFlow: Flow<Int> = prefsFlow.mapDistinct { it[QUIET_HOURS_START_HOUR] ?: 22 }
    val quietHoursStartMinuteFlow: Flow<Int> = prefsFlow.mapDistinct { it[QUIET_HOURS_START_MINUTE] ?: 0 }
    val quietHoursEndHourFlow: Flow<Int> = prefsFlow.mapDistinct { it[QUIET_HOURS_END_HOUR] ?: 7 }
    val quietHoursEndMinuteFlow: Flow<Int> = prefsFlow.mapDistinct { it[QUIET_HOURS_END_MINUTE] ?: 0 }
    val undoWindowSecondsFlow: Flow<Int> = prefsFlow.mapDistinct { it[UNDO_WINDOW_SECONDS] ?: 4 }
    val snoozeTonightHourFlow: Flow<Int> = prefsFlow.mapDistinct { it[SNOOZE_TONIGHT_HOUR] ?: 18 }
    val snoozeTonightMinuteFlow: Flow<Int> = prefsFlow.mapDistinct { it[SNOOZE_TONIGHT_MINUTE] ?: 0 }
    val snoozeTomorrowHourFlow: Flow<Int> = prefsFlow.mapDistinct { it[SNOOZE_TOMORROW_HOUR] ?: 9 }
    val snoozeTomorrowMinuteFlow: Flow<Int> = prefsFlow.mapDistinct { it[SNOOZE_TOMORROW_MINUTE] ?: 0 }

    /** Everything [com.mj.yata.domain.model.resolve] needs to turn a quick-snooze preset into a
     * concrete date and time — read together so the snooze write and the menus previewing it see
     * one consistent set of values. */
    val quickSnoozeSettingsFlow: Flow<QuickSnoozeSettings> = prefsFlow.mapDistinct { prefs ->
        QuickSnoozeSettings(
            tonightHour = prefs[SNOOZE_TONIGHT_HOUR] ?: QuickSnoozeSettings.DEFAULT_TONIGHT_HOUR,
            tonightMinute = prefs[SNOOZE_TONIGHT_MINUTE] ?: 0,
            tomorrowHour = prefs[SNOOZE_TOMORROW_HOUR] ?: QuickSnoozeSettings.DEFAULT_TOMORROW_HOUR,
            tomorrowMinute = prefs[SNOOZE_TOMORROW_MINUTE] ?: 0,
            weekendDays = prefs[WEEKEND_DAYS] ?: DEFAULT_WEEKEND_DAYS,
            holidays = (prefs[HOLIDAYS] ?: emptySet()).mapNotNull(Holiday::decode)
        )
    }
    val sortModeTagDetailFlow: Flow<TaskSortMode> = prefsFlow.mapDistinct { taskSortModeOf(it[SORT_MODE_TAG_DETAIL]) }
    val sortModeTagsTabFlow: Flow<EntitySortMode> = prefsFlow.mapDistinct { entitySortModeOf(it[SORT_MODE_TAGS_TAB]) }
    val sortModePeopleTabFlow: Flow<EntitySortMode> = prefsFlow.mapDistinct { entitySortModeOf(it[SORT_MODE_PEOPLE_TAB]) }
    val lastHomeTabFlow: Flow<Int> = prefsFlow.mapDistinct { (it[LAST_HOME_TAB] ?: 0).coerceIn(0, 4) }
    val hasSeenWelcomeFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[HAS_SEEN_WELCOME] ?: false }
    val savedSmartFilterSetsFlow: Flow<Set<String>> = prefsFlow.mapDistinct { it[SAVED_SMART_FILTER_SETS] ?: emptySet() }
    val showCalendarEventsFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[SHOW_CALENDAR_EVENTS] ?: false }
    val focusTimerFlow: Flow<FocusTimer?> = prefsFlow.mapDistinct { prefs ->
        val taskId = prefs[FOCUS_TIMER_TASK_ID]
        val startedAt = prefs[FOCUS_TIMER_STARTED_AT]
        if (taskId != null && startedAt != null) FocusTimer(taskId, startedAt) else null
    }
    val taskTemplatesFlow: Flow<List<TaskTemplate>> = prefsFlow.mapDistinct { prefs ->
        (prefs[TASK_TEMPLATES] ?: emptySet()).mapNotNull(TaskTemplate::decode).sortedBy { it.name.lowercase() }
    }
    val recentTaskIdsFlow: Flow<List<String>> = prefsFlow.mapDistinct { prefs ->
        prefs[RECENT_TASK_IDS]?.split(",")?.filter { it.isNotBlank() } ?: emptyList()
    }
    /** Last `MaterialTheme.colorScheme.primary` actually rendered by the foreground Activity —
     * background notification/widget code reads this instead of re-deriving dynamic color in a
     * receiver/worker context, where it can resolve differently than in the live Activity. Null
     * (no cached value yet) until the app has been opened at least once. */
    val lastPrimaryArgbFlow: Flow<Int?> = prefsFlow.mapDistinct { it[LAST_PRIMARY_ARGB] }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[THEME_MODE] = mode.name }
    }

    suspend fun setAppFont(font: AppFont) {
        dataStore.edit { it[APP_FONT] = font.name }
    }

    suspend fun setColorIntensity(intensity: ColorIntensity) {
        dataStore.edit { it[COLOR_INTENSITY] = intensity.name }
    }

    suspend fun setBackgroundTint(tint: BackgroundTint) {
        dataStore.edit { it[BACKGROUND_TINT] = tint.name }
    }

    /**
     * Every preference worth carrying to another install, read straight off the DataStore map
     * rather than from a hand-written list of the 74 keys. A per-key list would be correct today
     * and silently incomplete the first time someone adds a setting without remembering to add it
     * here — the whole point being that a restore shouldn't quietly drop half the user's config.
     *
     * See [NON_PORTABLE_KEYS] for the deliberate omissions.
     */
    suspend fun exportPortableSettings(): List<PortableSetting> {
        val prefs = prefsFlow.first()
        return prefs.asMap().mapNotNull { (key, value) ->
            if (key.name in NON_PORTABLE_KEYS) return@mapNotNull null
            val type = when (value) {
                is Boolean -> "bool"
                is Int -> "int"
                is Long -> "long"
                is Float -> "float"
                is Double -> "double"
                is String -> "string"
                is Set<*> -> "stringSet"
                else -> return@mapNotNull null
            }
            PortableSetting(key.name, type, value)
        }.sortedBy { it.name }
    }

    /**
     * Applies settings from a backup. Unknown names are written anyway — a key retired in a later
     * version costs nothing sitting unread in DataStore, whereas skipping unknown names would mean
     * a backup taken on a *newer* build silently loses settings when restored on an older one.
     *
     * Numbers are coerced through [Number] because JSON parsing collapses integral types: a Long
     * written as 1440 reads back as an Int, and a typed key would reject it.
     */
    suspend fun importPortableSettings(settings: List<PortableSetting>) {
        if (settings.isEmpty()) return
        dataStore.edit { prefs ->
            settings.forEach { setting ->
                if (setting.name in NON_PORTABLE_KEYS) return@forEach
                val v = setting.value
                when (setting.type) {
                    "bool" -> (v as? Boolean)?.let { prefs[booleanPreferencesKey(setting.name)] = it }
                    "int" -> (v as? Number)?.let { prefs[intPreferencesKey(setting.name)] = it.toInt() }
                    "long" -> (v as? Number)?.let { prefs[longPreferencesKey(setting.name)] = it.toLong() }
                    "float" -> (v as? Number)?.let { prefs[floatPreferencesKey(setting.name)] = it.toFloat() }
                    "double" -> (v as? Number)?.let { prefs[doublePreferencesKey(setting.name)] = it.toDouble() }
                    "string" -> (v as? String)?.let { prefs[stringPreferencesKey(setting.name)] = it }
                    "stringSet" -> {
                        @Suppress("UNCHECKED_CAST")
                        (v as? Collection<*>)?.let { raw ->
                            prefs[stringSetPreferencesKey(setting.name)] = raw.filterIsInstance<String>().toSet()
                        }
                    }
                }
            }
        }
    }

    /**
     * Replaces the portable portion of DataStore with [settings], while leaving explicitly
     * preserved and inherently non-portable keys untouched. Unlike [importPortableSettings], this
     * removes portable values that are absent from the incoming snapshot so a synchronized delete
     * does not leave stale device state behind.
     */
    suspend fun replacePortableSettings(
        settings: List<PortableSetting>,
        preservedNames: Set<String>,
        preservedPrefixes: Set<String>
    ) {
        val targetNames = settings.asSequence()
            .map { it.name }
            .filterNot { it in NON_PORTABLE_KEYS }
            .toSet()

        dataStore.edit { prefs ->
            prefs.asMap().toList().forEach { (storedKey, storedValue) ->
                val name = storedKey.name
                val preserved = name in NON_PORTABLE_KEYS ||
                    name in preservedNames ||
                    preservedPrefixes.any(name::startsWith)
                if (name !in targetNames && !preserved) {
                    when (storedValue) {
                        is Boolean -> prefs.remove(booleanPreferencesKey(name))
                        is Int -> prefs.remove(intPreferencesKey(name))
                        is Long -> prefs.remove(longPreferencesKey(name))
                        is Float -> prefs.remove(floatPreferencesKey(name))
                        is Double -> prefs.remove(doublePreferencesKey(name))
                        is String -> prefs.remove(stringPreferencesKey(name))
                        is Set<*> -> prefs.remove(stringSetPreferencesKey(name))
                    }
                }
            }

            settings.forEach { setting ->
                if (setting.name in NON_PORTABLE_KEYS) return@forEach
                val v = setting.value
                when (setting.type) {
                    "bool" -> (v as? Boolean)?.let { prefs[booleanPreferencesKey(setting.name)] = it }
                    "int" -> (v as? Number)?.let { prefs[intPreferencesKey(setting.name)] = it.toInt() }
                    "long" -> (v as? Number)?.let { prefs[longPreferencesKey(setting.name)] = it.toLong() }
                    "float" -> (v as? Number)?.let { prefs[floatPreferencesKey(setting.name)] = it.toFloat() }
                    "double" -> (v as? Number)?.let { prefs[doublePreferencesKey(setting.name)] = it.toDouble() }
                    "string" -> (v as? String)?.let { prefs[stringPreferencesKey(setting.name)] = it }
                    "stringSet" -> {
                        @Suppress("UNCHECKED_CAST")
                        (v as? Collection<*>)?.let { raw ->
                            prefs[stringSetPreferencesKey(setting.name)] = raw.filterIsInstance<String>().toSet()
                        }
                    }
                }
            }
        }
    }

    /** Default true: new tasks were unconditionally assigned to the user before this existed, so
     * anything else would silently change behaviour for everyone on upgrade. */
    val autoAssignToMeFlow: Flow<Boolean> = prefsFlow.mapDistinct { it[AUTO_ASSIGN_TO_ME] ?: true }

    suspend fun setAutoAssignToMe(enabled: Boolean) {
        dataStore.edit { it[AUTO_ASSIGN_TO_ME] = enabled }
    }

    suspend fun setUserName(name: String) {
        dataStore.edit { it[USER_NAME] = name }
    }

    suspend fun setUserEmail(email: String) {
        dataStore.edit { it[USER_EMAIL] = email }
    }

    suspend fun setUserPhotoUri(uri: String?) {
        dataStore.edit {
            if (uri != null) it[USER_PHOTO_URI] = uri else it.remove(USER_PHOTO_URI)
        }
    }

    suspend fun setDefaultListId(id: String) {
        dataStore.edit { it[DEFAULT_LIST_ID] = id }
    }

    suspend fun setDefaultProjectId(id: String) {
        dataStore.edit { it[DEFAULT_PROJECT_ID] = id }
    }

    suspend fun setDefaultTagIds(ids: Set<String>) {
        dataStore.edit { prefs ->
            if (ids.isEmpty()) prefs.remove(DEFAULT_TAG_IDS) else prefs[DEFAULT_TAG_IDS] = ids
        }
    }

    suspend fun setDefaultEstimateMinutes(minutes: Int?) {
        dataStore.edit { prefs ->
            if (minutes == null || minutes <= 0) {
                prefs.remove(DEFAULT_ESTIMATE_MINUTES)
            } else {
                prefs[DEFAULT_ESTIMATE_MINUTES] = minutes.coerceAtMost(24 * 60)
            }
        }
    }

    suspend fun setStartOfWeekSunday(sunday: Boolean) {
        dataStore.edit { it[START_OF_WEEK_SUNDAY] = sunday }
    }

    suspend fun setDefaultReminderTime(hour: Int, minute: Int) {
        dataStore.edit {
            it[DEFAULT_REMINDER_HOUR] = hour
            it[DEFAULT_REMINDER_MINUTE] = minute
        }
    }

    suspend fun setUiScale(scale: Float) {
        dataStore.edit { it[UI_SCALE] = scale }
    }

    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        dataStore.edit { it[DYNAMIC_COLOR_ENABLED] = enabled }
    }

    suspend fun setPeopleFeatureEnabled(enabled: Boolean) {
        setNavigationTabEnabled(PEOPLE_FEATURE_ENABLED, enabled)
    }

    suspend fun setTagsFeatureEnabled(enabled: Boolean) {
        setNavigationTabEnabled(TAGS_FEATURE_ENABLED, enabled)
    }

    suspend fun setProjectsFeatureEnabled(enabled: Boolean) {
        setNavigationTabEnabled(PROJECTS_FEATURE_ENABLED, enabled)
    }

    suspend fun setHideCompletedToday(hide: Boolean) {
        dataStore.edit { it[HIDE_COMPLETED_TODAY] = hide }
    }

    suspend fun setHideCompletedNextDays(hide: Boolean) {
        dataStore.edit { it[HIDE_COMPLETED_NEXT_DAYS] = hide }
    }

    suspend fun setTodayShowUpcomingWhenEmpty(enabled: Boolean) {
        dataStore.edit { it[TODAY_SHOW_UPCOMING_WHEN_EMPTY] = enabled }
    }

    suspend fun setDueCountdownEnabled(enabled: Boolean) {
        dataStore.edit { it[DUE_COUNTDOWN_ENABLED] = enabled }
    }

    suspend fun setHideCompletedProject(hide: Boolean) {
        dataStore.edit { it[HIDE_COMPLETED_PROJECT] = hide }
    }

    suspend fun setHideCompletedList(hide: Boolean) {
        dataStore.edit { it[HIDE_COMPLETED_LIST] = hide }
    }

    suspend fun setHideCompletedPerson(hide: Boolean) {
        dataStore.edit { it[HIDE_COMPLETED_PERSON] = hide }
    }

    suspend fun setSortModeToday(mode: TaskSortMode) {
        dataStore.edit { it[SORT_MODE_TODAY] = mode.name }
    }

    suspend fun setSortModeProject(mode: TaskSortMode) {
        dataStore.edit { it[SORT_MODE_PROJECT] = mode.name }
    }

    suspend fun setSortModeList(mode: TaskSortMode) {
        dataStore.edit { it[SORT_MODE_LIST] = mode.name }
    }

    suspend fun setSortModePerson(mode: TaskSortMode) {
        dataStore.edit { it[SORT_MODE_PERSON] = mode.name }
    }

    suspend fun setDefaultDueDate(mode: DefaultDueDate) {
        dataStore.edit { it[DEFAULT_DUE_DATE] = mode.name }
    }

    suspend fun setDefaultPriority(priority: String) {
        dataStore.edit { it[DEFAULT_PRIORITY] = priority }
    }

    suspend fun setPostponementWarningThreshold(threshold: Int) {
        dataStore.edit {
            it[POSTPONEMENT_WARNING_THRESHOLD] = threshold.coerceIn(
                MIN_POSTPONEMENT_WARNING_THRESHOLD,
                MAX_POSTPONEMENT_WARNING_THRESHOLD
            )
        }
    }

    suspend fun setWeekendDays(days: Set<String>) {
        dataStore.edit { it[WEEKEND_DAYS] = days }
    }

    suspend fun setObserveNonWorkingDays(enabled: Boolean) {
        dataStore.edit { it[OBSERVE_NON_WORKING_DAYS] = enabled }
    }

    /** Rejects a [holiday] with a blank label/date or an unparseable date outright, rather than
     * persisting it and relying on [Holiday.decode] to filter it back out on every future read. */
    suspend fun addHoliday(holiday: Holiday) {
        if (holiday.date.isBlank() || holiday.label.isBlank()) return
        if (runCatching { java.time.LocalDate.parse(holiday.date) }.isFailure) return
        val encoded = holiday.encode()
        dataStore.edit { prefs ->
            val existing = prefs[HOLIDAYS] ?: emptySet()
            val withoutConflicts = existing.filterNot { raw ->
                Holiday.decode(raw)?.conflictsWith(holiday) == true
            }.toSet()
            prefs[HOLIDAYS] = withoutConflicts + encoded
        }
    }

    suspend fun removeHoliday(encodedHoliday: String) {
        dataStore.edit { prefs ->
            val updated = (prefs[HOLIDAYS] ?: emptySet()) - encodedHoliday
            if (updated.isEmpty()) prefs.remove(HOLIDAYS) else prefs[HOLIDAYS] = updated
        }
    }

    suspend fun setSubtaskCompletionAction(action: SubtaskCompletionAction) {
        dataStore.edit { it[SUBTASK_COMPLETION_ACTION] = action.name }
    }

    suspend fun setDailyAgendaEnabled(enabled: Boolean) {
        dataStore.edit { it[DAILY_AGENDA_ENABLED] = enabled }
    }

    suspend fun setDailyAgendaTime(hour: Int, minute: Int) {
        dataStore.edit { it[DAILY_AGENDA_HOUR] = hour; it[DAILY_AGENDA_MINUTE] = minute }
    }

    suspend fun setUndoWindowSeconds(seconds: Int) {
        dataStore.edit { it[UNDO_WINDOW_SECONDS] = seconds }
    }

    suspend fun setSnoozeTonightTime(hour: Int, minute: Int) {
        dataStore.edit { it[SNOOZE_TONIGHT_HOUR] = hour; it[SNOOZE_TONIGHT_MINUTE] = minute }
    }

    suspend fun setSnoozeTomorrowTime(hour: Int, minute: Int) {
        dataStore.edit { it[SNOOZE_TOMORROW_HOUR] = hour; it[SNOOZE_TOMORROW_MINUTE] = minute }
    }

    suspend fun setOverdueNudgesEnabled(enabled: Boolean) {
        dataStore.edit { it[OVERDUE_NUDGES_ENABLED] = enabled }
    }

    suspend fun setQuietHoursEnabled(enabled: Boolean) {
        dataStore.edit { it[QUIET_HOURS_ENABLED] = enabled }
    }

    suspend fun setQuietHoursStart(hour: Int, minute: Int) {
        dataStore.edit { it[QUIET_HOURS_START_HOUR] = hour; it[QUIET_HOURS_START_MINUTE] = minute }
    }

    suspend fun setQuietHoursEnd(hour: Int, minute: Int) {
        dataStore.edit { it[QUIET_HOURS_END_HOUR] = hour; it[QUIET_HOURS_END_MINUTE] = minute }
    }

    suspend fun setAutoArchiveDays(days: Int) {
        dataStore.edit { it[AUTO_ARCHIVE_DAYS] = days }
    }

    suspend fun setTrashRetentionDays(days: Int) {
        dataStore.edit { it[TRASH_RETENTION_DAYS] = days }
    }

    suspend fun setSortModeTagDetail(mode: TaskSortMode) {
        dataStore.edit { it[SORT_MODE_TAG_DETAIL] = mode.name }
    }

    suspend fun setSortModeTagsTab(mode: EntitySortMode) {
        dataStore.edit { it[SORT_MODE_TAGS_TAB] = mode.name }
    }

    suspend fun setSortModePeopleTab(mode: EntitySortMode) {
        dataStore.edit { it[SORT_MODE_PEOPLE_TAB] = mode.name }
    }

    suspend fun setLastHomeTab(tab: Int) {
        dataStore.edit { it[LAST_HOME_TAB] = tab.coerceIn(0, 4) }
    }

    suspend fun setHasSeenWelcome(seen: Boolean) {
        dataStore.edit { it[HAS_SEEN_WELCOME] = seen }
    }

    suspend fun setLastPrimaryArgb(argb: Int) {
        dataStore.edit { it[LAST_PRIMARY_ARGB] = argb }
    }

    suspend fun addSavedSmartFilterSet(encodedFilters: String) {
        if (encodedFilters.isBlank()) return
        dataStore.edit { prefs ->
            prefs[SAVED_SMART_FILTER_SETS] = (prefs[SAVED_SMART_FILTER_SETS] ?: emptySet()) + encodedFilters
        }
    }

    suspend fun setShowCalendarEvents(enabled: Boolean) {
        dataStore.edit { it[SHOW_CALENDAR_EVENTS] = enabled }
    }

    /** Sets the running focus timer, or clears it when [timer] is null. */
    suspend fun setFocusTimer(timer: FocusTimer?) {
        dataStore.edit { prefs ->
            if (timer == null) {
                prefs.remove(FOCUS_TIMER_TASK_ID)
                prefs.remove(FOCUS_TIMER_STARTED_AT)
            } else {
                prefs[FOCUS_TIMER_TASK_ID] = timer.taskId
                prefs[FOCUS_TIMER_STARTED_AT] = timer.startedAt
            }
        }
        if (timer == null) com.mj.yata.notification.NotificationHelper.cancelFocusTimer(context)
    }

    /** Saves [template], replacing any template with the same name (case-insensitively). */
    suspend fun saveTaskTemplate(template: TaskTemplate) {
        dataStore.edit { prefs ->
            val others = (prefs[TASK_TEMPLATES] ?: emptySet()).filterNot {
                TaskTemplate.decode(it)?.name.equals(template.name, ignoreCase = true)
            }
            prefs[TASK_TEMPLATES] = others.toSet() + template.encode()
        }
    }

    suspend fun removeTaskTemplate(template: TaskTemplate) {
        dataStore.edit { prefs ->
            val updated = (prefs[TASK_TEMPLATES] ?: emptySet()) - template.encode()
            if (updated.isEmpty()) prefs.remove(TASK_TEMPLATES) else prefs[TASK_TEMPLATES] = updated
        }
    }

    suspend fun removeSavedSmartFilterSet(encodedFilters: String) {
        dataStore.edit { prefs ->
            val updated = (prefs[SAVED_SMART_FILTER_SETS] ?: emptySet()) - encodedFilters
            if (updated.isEmpty()) {
                prefs.remove(SAVED_SMART_FILTER_SETS)
            } else {
                prefs[SAVED_SMART_FILTER_SETS] = updated
            }
        }
    }

    suspend fun recordRecentTask(id: String) {
        if (id.isBlank()) return
        dataStore.edit { prefs ->
            val existing = prefs[RECENT_TASK_IDS]?.split(",")?.filter { it.isNotBlank() } ?: emptyList()
            prefs[RECENT_TASK_IDS] = (listOf(id) + existing.filterNot { it == id }).take(8).joinToString(",")
        }
    }

    suspend fun setLocalBackupEnabled(enabled: Boolean) {
        dataStore.edit { it[LOCAL_BACKUP_ENABLED] = enabled }
    }

    suspend fun setLocalBackupLastAt(epochMillis: Long) {
        dataStore.edit { it[LOCAL_BACKUP_LAST_AT] = epochMillis }
    }

    suspend fun setLocalBackupIntervalMinutes(minutes: Long) {
        dataStore.edit { it[LOCAL_BACKUP_INTERVAL_MINUTES] = minutes.coerceAtLeast(15L) }
    }

    suspend fun setSftpBackupEnabled(enabled: Boolean) {
        dataStore.edit { it[SFTP_BACKUP_ENABLED] = enabled }
    }

    suspend fun setSftpHost(host: String) {
        dataStore.edit { it[SFTP_HOST] = host.trim() }
    }

    suspend fun setSftpPort(port: Int) {
        dataStore.edit { it[SFTP_PORT] = port.coerceIn(1, 65535) }
    }

    suspend fun setSftpUsername(username: String) {
        dataStore.edit { it[SFTP_USERNAME] = username.trim() }
    }

    suspend fun setSftpAuthMethod(method: String) {
        dataStore.edit { it[SFTP_AUTH_METHOD] = if (method == "PRIVATE_KEY") "PRIVATE_KEY" else "PASSWORD" }
    }

    suspend fun setSftpRemoteDir(dir: String) {
        val trimmed = dir.trim().ifBlank { "/yata-backups" }
        dataStore.edit { it[SFTP_REMOTE_DIR] = if (trimmed.startsWith("/")) trimmed else "/$trimmed" }
    }

    /** Persists one coherent server configuration. Connection tests call this once and await it,
     * rather than racing a group of independent DataStore edits and reading a hybrid config. */
    suspend fun setRemoteBackupConfiguration(
        protocol: com.mj.yata.domain.model.RemoteBackupProtocol,
        useTls: Boolean,
        strictTls: Boolean,
        host: String,
        port: Int,
        username: String,
        remoteDir: String,
        authMethod: String
    ) {
        val normalizedHost = host.trim()
        val normalizedPort = port.coerceIn(1, 65535)
        val normalizedDir = remoteDir.trim().ifBlank { "/yata-backups" }.let {
            if (it.startsWith("/")) it else "/$it"
        }
        dataStore.edit { prefs ->
            val identityChanged = prefs[SFTP_HOST] != normalizedHost ||
                prefs[SFTP_PORT] != normalizedPort
            prefs[REMOTE_BACKUP_PROTOCOL] = protocol.name
            prefs[FTP_USE_TLS] = useTls
            prefs[FTP_STRICT_TLS] = strictTls
            prefs[SFTP_HOST] = normalizedHost
            prefs[SFTP_PORT] = normalizedPort
            prefs[SFTP_USERNAME] = username.trim()
            prefs[SFTP_REMOTE_DIR] = normalizedDir
            prefs[SFTP_AUTH_METHOD] = if (authMethod == "PRIVATE_KEY") "PRIVATE_KEY" else "PASSWORD"
            if (identityChanged) prefs.remove(SFTP_HOST_KEY_FINGERPRINT)
        }
    }

    suspend fun setSftpIntervalMinutes(minutes: Long) {
        dataStore.edit { it[SFTP_INTERVAL_MINUTES] = minutes.coerceAtLeast(15L) }
    }

    suspend fun setSftpLastBackupAt(epochMillis: Long) {
        dataStore.edit { it[SFTP_LAST_BACKUP_AT] = epochMillis }
    }

    suspend fun setSftpKeepCount(count: Int) {
        dataStore.edit { it[SFTP_KEEP_COUNT] = count.coerceIn(2, 15) }
    }

    suspend fun setBackupIntervalMinutes(minutes: Long) {
        dataStore.edit { it[BACKUP_INTERVAL_MINUTES] = minutes }
    }

    /** Pass null to un-pin -- used when the user deliberately accepts a changed host key, or
     * clears the SFTP configuration entirely. */
    suspend fun setSftpHostKeyFingerprint(fingerprint: String?) {
        dataStore.edit {
            if (fingerprint != null) it[SFTP_HOST_KEY_FINGERPRINT] = fingerprint else it.remove(SFTP_HOST_KEY_FINGERPRINT)
        }
    }

    suspend fun setRemoteBackupProtocol(protocol: com.mj.yata.domain.model.RemoteBackupProtocol) {
        dataStore.edit { it[REMOTE_BACKUP_PROTOCOL] = protocol.name }
    }

    suspend fun setFtpUseTls(useTls: Boolean) {
        dataStore.edit { it[FTP_USE_TLS] = useTls }
    }

    suspend fun setFtpStrictTls(strict: Boolean) {
        dataStore.edit { it[FTP_STRICT_TLS] = strict }
    }

    suspend fun setGitHubConfiguration(
        owner: String,
        repo: String,
        branch: String,
        apiBase: String = "https://api.github.com"
    ) {
        dataStore.edit { prefs ->
            val normalizedOwner = owner.trim()
            val normalizedRepo = repo.trim()
            val normalizedBranch = branch.trim().ifBlank { "main" }
            val normalizedApiBase = com.mj.yata.data.github.GitHubApiBase.validate(apiBase)
            val identityChanged = prefs[GITHUB_OWNER] != normalizedOwner ||
                prefs[GITHUB_REPO] != normalizedRepo ||
                prefs[GITHUB_BRANCH] != normalizedBranch ||
                prefs[GITHUB_API_BASE] != normalizedApiBase ||
                prefs[REMOTE_BACKUP_PROTOCOL] != com.mj.yata.domain.model.RemoteBackupProtocol.GITHUB.name
            prefs[GITHUB_OWNER] = normalizedOwner
            prefs[GITHUB_REPO] = normalizedRepo
            prefs[GITHUB_BRANCH] = normalizedBranch
            prefs[GITHUB_API_BASE] = normalizedApiBase
            prefs[REMOTE_BACKUP_PROTOCOL] = com.mj.yata.domain.model.RemoteBackupProtocol.GITHUB.name
            if (identityChanged) {
                prefs.remove(GITHUB_LAST_HEAD_SHA)
                prefs.remove(GITHUB_LAST_CANONICAL_HASH)
            }
        }
    }

    suspend fun setGitHubTokenExpiresAt(epochMillis: Long?) {
        dataStore.edit { prefs ->
            if (epochMillis != null) prefs[GITHUB_TOKEN_EXPIRES_AT] = epochMillis else prefs.remove(GITHUB_TOKEN_EXPIRES_AT)
        }
    }

    suspend fun setGitHubLastHeadSha(sha: String?) {
        dataStore.edit { prefs ->
            if (!sha.isNullOrBlank()) prefs[GITHUB_LAST_HEAD_SHA] = sha else prefs.remove(GITHUB_LAST_HEAD_SHA)
        }
    }

    suspend fun setGitHubLastCanonicalHash(hash: String?) {
        dataStore.edit { prefs ->
            if (!hash.isNullOrBlank()) prefs[GITHUB_LAST_CANONICAL_HASH] = hash else prefs.remove(GITHUB_LAST_CANONICAL_HASH)
        }
    }

    suspend fun setGitHubSyncedState(headSha: String?, canonicalHash: String?) {
        dataStore.edit { prefs ->
            if (!headSha.isNullOrBlank()) prefs[GITHUB_LAST_HEAD_SHA] = headSha else prefs.remove(GITHUB_LAST_HEAD_SHA)
            if (!canonicalHash.isNullOrBlank()) {
                prefs[GITHUB_LAST_CANONICAL_HASH] = canonicalHash
            } else {
                prefs.remove(GITHUB_LAST_CANONICAL_HASH)
            }
        }
    }

    /** Records the fingerprint UnifiedBackupWorker's scheduled run last settled on, and when -
     * see [AutoBackupGate]. */
    suspend fun setAutoBackupSettledState(fingerprint: String, atMillis: Long) {
        dataStore.edit { prefs ->
            prefs[AUTO_BACKUP_LAST_FINGERPRINT] = fingerprint
            prefs[AUTO_BACKUP_LAST_AT] = atMillis
        }
    }

    suspend fun setReduceMotionEnabled(enabled: Boolean) {
        dataStore.edit {
            it[REDUCE_MOTION_ENABLED] = enabled
            it[MOTION_MODE] = if (enabled) MotionMode.REDUCED.name else MotionMode.FULL.name
        }
    }

    suspend fun setMotionMode(mode: MotionMode) {
        dataStore.edit {
            it[MOTION_MODE] = mode.name
            it[REDUCE_MOTION_ENABLED] = mode != MotionMode.FULL
        }
    }

    suspend fun setEnhancedM3ThemingEnabled(enabled: Boolean) {
        dataStore.edit { it[ENHANCED_M3_THEMING_ENABLED] = enabled }
    }

    suspend fun setFloatingBottomNavEnabled(enabled: Boolean) {
        dataStore.edit { it[FLOATING_BOTTOM_NAV_ENABLED] = enabled }
    }

    suspend fun setBottomNavLabelsEnabled(enabled: Boolean) {
        dataStore.edit { it[BOTTOM_NAV_LABELS_ENABLED] = enabled }
    }

    suspend fun setDemoModeEnabled(enabled: Boolean) {
        demoDataSafetyGate.changeMode {
            dataStore.edit { it[DEMO_MODE_ENABLED] = enabled }
        }
    }

    suspend fun <T> withRealData(block: suspend () -> T): T = demoDataSafetyGate.withRealData(
        isDemoMode = { demoModeEnabledFlow.first() },
        blockedMessage = { context.getString(com.mj.yata.R.string.demo_mode_sync_disabled) },
        block = block
    )

    suspend fun <T> realDataResult(block: suspend () -> Result<T>): Result<T> = try {
        withRealData(block)
    } catch (e: com.mj.yata.data.demo.DemoModeDataAccessException) {
        Result.failure(e)
    }

    suspend fun setCustomThemeSeedColor(argb: Int?) {
        dataStore.edit {
            if (argb == null) it.remove(CUSTOM_THEME_SEED_COLOR) else it[CUSTOM_THEME_SEED_COLOR] = argb
        }
    }

    suspend fun addDateAlias(definition: DateAliasDefinition) {
        val encoded = definition.encode()
        if (encoded.substringBefore("|").isBlank()) return
        dataStore.edit { prefs ->
            val existing = prefs[DATE_ALIASES] ?: emptySet()
            val withoutSameAlias = existing.filterNot {
                DateAliasDefinition.decode(it)?.alias == definition.alias.trim().lowercase()
            }.toSet()
            prefs[DATE_ALIASES] = withoutSameAlias + encoded
        }
    }

    suspend fun removeDateAlias(encodedDefinition: String) {
        dataStore.edit { prefs ->
            val updated = (prefs[DATE_ALIASES] ?: emptySet()) - encodedDefinition
            if (updated.isEmpty()) prefs.remove(DATE_ALIASES) else prefs[DATE_ALIASES] = updated
        }
    }

    suspend fun saveThemePreset(preset: SavedThemePreset) {
        val encoded = preset.encode()
        if (preset.name.isBlank()) return
        dataStore.edit { prefs ->
            val existing = prefs[SAVED_THEME_PRESETS] ?: emptySet()
            val withoutSameName = existing.filterNot {
                SavedThemePreset.decode(it)?.name.equals(preset.name, ignoreCase = true)
            }.toSet()
            prefs[SAVED_THEME_PRESETS] = withoutSameName + encoded
        }
    }

    suspend fun removeThemePreset(encodedPreset: String) {
        dataStore.edit { prefs ->
            val updated = (prefs[SAVED_THEME_PRESETS] ?: emptySet()) - encodedPreset
            if (updated.isEmpty()) prefs.remove(SAVED_THEME_PRESETS) else prefs[SAVED_THEME_PRESETS] = updated
        }
    }

    suspend fun setTaskerIntegrationEnabled(enabled: Boolean) {
        dataStore.edit { it[TASKER_INTEGRATION_ENABLED] = enabled }
    }

    suspend fun setCompletionSoundEnabled(enabled: Boolean) {
        dataStore.edit { it[COMPLETION_SOUND_ENABLED] = enabled }
    }

    suspend fun setVoiceRecognitionLanguage(lang: String) {
        dataStore.edit { it[VOICE_RECOGNITION_LANGUAGE] = lang }
    }

    suspend fun setTextScale(scale: Float) {
        dataStore.edit { it[TEXT_SCALE] = scale }
    }

    suspend fun setTaskRowDensity(density: com.mj.yata.domain.model.TaskRowDensity) {
        dataStore.edit { it[TASK_ROW_DENSITY] = density.name }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        dataStore.edit { it[HAPTICS_ENABLED] = enabled }
    }

    suspend fun setTaskSwipeActionsEnabled(enabled: Boolean) {
        dataStore.edit { it[TASK_SWIPE_ACTIONS_ENABLED] = enabled }
    }

    suspend fun setSwipeRightAction(action: com.mj.yata.domain.model.SwipeAction) {
        dataStore.edit { it[SWIPE_RIGHT_ACTION] = action.name }
    }

    suspend fun setSwipeLeftAction(action: com.mj.yata.domain.model.SwipeAction) {
        dataStore.edit { it[SWIPE_LEFT_ACTION] = action.name }
    }

    suspend fun setStartupTab(tab: com.mj.yata.domain.model.StartupTab) {
        dataStore.edit { it[STARTUP_TAB] = tab.name }
    }

    suspend fun setConfettiEnabled(enabled: Boolean) {
        dataStore.edit { it[CONFETTI_ENABLED] = enabled }
    }

    suspend fun setTimeFormat(format: com.mj.yata.domain.model.TimeFormat) {
        dataStore.edit { it[TIME_FORMAT] = format.name }
    }

    suspend fun setDateFormat(format: com.mj.yata.domain.model.DateFormat) {
        dataStore.edit { it[DATE_FORMAT] = format.name }
    }

    suspend fun setTaskCardBackground(enabled: Boolean) {
        dataStore.edit { it[TASK_CARD_BACKGROUND] = enabled }
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        dataStore.edit { it[APP_LOCK_ENABLED] = enabled }
    }

    suspend fun setAppLockTimeoutMinutes(minutes: Int) {
        dataStore.edit { it[APP_LOCK_TIMEOUT_MINUTES] = minutes }
    }

    /** [pin] null or blank clears the PIN (removes both keys); otherwise generates a fresh salt
     * and stores only the salted hash, never the plaintext PIN. */
    suspend fun setAppLockPin(pin: String?) {
        if (pin.isNullOrBlank()) {
            dataStore.edit {
                it.remove(APP_LOCK_PIN_SALT)
                it.remove(APP_LOCK_PIN_HASH)
                it.remove(APP_LOCK_PIN_LENGTH)
                it.remove(APP_LOCK_FAILED_ATTEMPTS)
                it.remove(APP_LOCK_LOCKED_UNTIL)
            }
        } else {
            val salt = generateSalt()
            val hashed = hashPin(pin, salt)
            dataStore.edit {
                it[APP_LOCK_PIN_SALT] = encodeSalt(salt)
                it[APP_LOCK_PIN_HASH] = hashed
                // Stored so the lock screen knows when the PIN is complete and can verify without
                // a confirm key. A dot count gives the length away on any lock screen anyway.
                it[APP_LOCK_PIN_LENGTH] = pin.length
                it.remove(APP_LOCK_FAILED_ATTEMPTS)
                it.remove(APP_LOCK_LOCKED_UNTIL)
            }
        }
    }

    /**
     * Checks [pin], and on success clears the failure count and quietly upgrades a legacy hash.
     *
     * The re-hash happens here rather than at set-time because this is the only moment the plain
     * PIN is known for an already-configured lock. It runs after the match, so a wrong guess never
     * touches what's stored.
     */
    suspend fun verifyAppLockPin(pin: String): Boolean {
        val prefs = prefsFlow.first()
        val saltEncoded = prefs[APP_LOCK_PIN_SALT] ?: return false
        val storedHash = prefs[APP_LOCK_PIN_HASH] ?: return false
        val matches = verifyPin(pin, storedHash, decodeSalt(saltEncoded))
        if (matches) {
            val upgraded = if (needsRehash(storedHash)) {
                val salt = generateSalt()
                encodeSalt(salt) to hashPin(pin, salt)
            } else null
            dataStore.edit {
                it.remove(APP_LOCK_FAILED_ATTEMPTS)
                it.remove(APP_LOCK_LOCKED_UNTIL)
                if (upgraded != null) {
                    it[APP_LOCK_PIN_SALT] = upgraded.first
                    it[APP_LOCK_PIN_HASH] = upgraded.second
                }
                // Backfills the length for a PIN set before it was recorded.
                if (it[APP_LOCK_PIN_LENGTH] == null) it[APP_LOCK_PIN_LENGTH] = pin.length
            }
        }
        return matches
    }

    /**
     * Records a wrong PIN and returns when entry unlocks again (epoch millis), or null if it's
     * still open.
     *
     * The backoff is persisted rather than held in memory because in-memory state resets when the
     * process dies — and force-stopping the app is neither difficult nor unusual, which would make
     * an in-memory limit no limit at all. The first few attempts are free: a mistyped digit is far
     * more common than an attack, and punishing it immediately would only annoy the owner.
     */
    suspend fun registerFailedAppLockAttempt(): Long? {
        var lockedUntil: Long? = null
        dataStore.edit { prefs ->
            val attempts = (prefs[APP_LOCK_FAILED_ATTEMPTS] ?: 0) + 1
            prefs[APP_LOCK_FAILED_ATTEMPTS] = attempts
            val delaySeconds = when {
                attempts < 5 -> 0L
                attempts < 8 -> 30L
                attempts < 11 -> 60L
                else -> 300L
            }
            if (delaySeconds > 0) {
                val until = System.currentTimeMillis() + delaySeconds * 1000L
                prefs[APP_LOCK_LOCKED_UNTIL] = until
                lockedUntil = until
            }
        }
        return lockedUntil
    }

    val appLockPinLengthFlow: Flow<Int> = prefsFlow.mapDistinct { it[APP_LOCK_PIN_LENGTH] ?: 0 }
    val appLockLockedUntilFlow: Flow<Long> = prefsFlow.mapDistinct { it[APP_LOCK_LOCKED_UNTIL] ?: 0L }
    val appLockFailedAttemptsFlow: Flow<Int> = prefsFlow.mapDistinct { it[APP_LOCK_FAILED_ATTEMPTS] ?: 0 }

    suspend fun setTodayTabEnabled(enabled: Boolean) {
        setNavigationTabEnabled(TODAY_TAB_ENABLED, enabled)
    }

    suspend fun setUpcomingTabEnabled(enabled: Boolean) {
        setNavigationTabEnabled(UPCOMING_TAB_ENABLED, enabled)
    }

    /** Check inside the transaction: rapid/concurrent toggles must not hide every tab. */
    private suspend fun setNavigationTabEnabled(key: Preferences.Key<Boolean>, enabled: Boolean) {
        dataStore.edit { prefs ->
            val tabs = listOf(TODAY_TAB_ENABLED, UPCOMING_TAB_ENABLED,
                PROJECTS_FEATURE_ENABLED, PEOPLE_FEATURE_ENABLED, TAGS_FEATURE_ENABLED)
            if (enabled || tabs.any { it != key && (prefs[it] ?: true) }) prefs[key] = enabled
        }
    }

    /** One persistence transaction prevents partially applied themes and repeated disk writes. */
    suspend fun applyThemePreset(preset: SavedThemePreset) {
        dataStore.edit { prefs ->
            prefs[THEME_MODE] = preset.themeMode.name
            prefs[DYNAMIC_COLOR_ENABLED] = preset.dynamicColorEnabled
            preset.seedColorArgb?.let { prefs[CUSTOM_THEME_SEED_COLOR] = it }
                ?: prefs.remove(CUSTOM_THEME_SEED_COLOR)
            prefs[COLOR_INTENSITY] = preset.colorIntensity.name
            prefs[BACKGROUND_TINT] = preset.backgroundTint.name
            prefs[APP_FONT] = preset.appFont.name
        }
    }

    suspend fun setFabPosition(position: com.mj.yata.domain.model.FabPosition) {
        dataStore.edit { it[FAB_POSITION] = position.name }
    }

    /** Restores user-facing behavior defaults while preserving profile identity, app-lock
     * credentials, backup accounts/history, saved searches, and all task data. */
    suspend fun resetAppSettings() {
        dataStore.edit { prefs ->
            prefs.remove(THEME_MODE); prefs.remove(APP_FONT); prefs.remove(DEFAULT_LIST_ID)
            prefs.remove(DEFAULT_PROJECT_ID); prefs.remove(DEFAULT_TAG_IDS); prefs.remove(DEFAULT_ESTIMATE_MINUTES)
            prefs.remove(COLOR_INTENSITY); prefs.remove(BACKGROUND_TINT)
            prefs.remove(START_OF_WEEK_SUNDAY); prefs.remove(DEFAULT_REMINDER_HOUR); prefs.remove(DEFAULT_REMINDER_MINUTE)
            prefs.remove(UI_SCALE); prefs.remove(TEXT_SCALE); prefs.remove(DYNAMIC_COLOR_ENABLED)
            prefs.remove(CUSTOM_THEME_SEED_COLOR); prefs.remove(REDUCE_MOTION_ENABLED); prefs.remove(ENHANCED_M3_THEMING_ENABLED)
            prefs.remove(MOTION_MODE); prefs.remove(DATE_ALIASES)
            prefs.remove(FLOATING_BOTTOM_NAV_ENABLED); prefs.remove(BOTTOM_NAV_LABELS_ENABLED); prefs.remove(COMPLETION_SOUND_ENABLED)
            prefs.remove(HAPTICS_ENABLED); prefs.remove(TASK_SWIPE_ACTIONS_ENABLED); prefs.remove(TASK_ROW_DENSITY)
            prefs.remove(TASK_CARD_BACKGROUND)
            prefs.remove(TODAY_TAB_ENABLED); prefs.remove(UPCOMING_TAB_ENABLED); prefs.remove(FAB_POSITION)
            prefs.remove(DEFAULT_DUE_DATE); prefs.remove(DEFAULT_PRIORITY); prefs.remove(SUBTASK_COMPLETION_ACTION); prefs.remove(DAILY_AGENDA_ENABLED)
            prefs.remove(DAILY_AGENDA_HOUR); prefs.remove(DAILY_AGENDA_MINUTE); prefs.remove(OVERDUE_NUDGES_ENABLED)
            prefs.remove(QUIET_HOURS_ENABLED); prefs.remove(QUIET_HOURS_START_HOUR); prefs.remove(QUIET_HOURS_START_MINUTE)
            prefs.remove(QUIET_HOURS_END_HOUR); prefs.remove(QUIET_HOURS_END_MINUTE)
            prefs.remove(UNDO_WINDOW_SECONDS); prefs.remove(TRASH_RETENTION_DAYS); prefs.remove(AUTO_ARCHIVE_DAYS)
            prefs.remove(SNOOZE_TONIGHT_HOUR); prefs.remove(SNOOZE_TONIGHT_MINUTE)
            prefs.remove(SNOOZE_TOMORROW_HOUR); prefs.remove(SNOOZE_TOMORROW_MINUTE)
            prefs.remove(SWIPE_RIGHT_ACTION); prefs.remove(SWIPE_LEFT_ACTION); prefs.remove(STARTUP_TAB)
            prefs.remove(CONFETTI_ENABLED); prefs.remove(TIME_FORMAT); prefs.remove(DATE_FORMAT)
            prefs.remove(VOICE_RECOGNITION_LANGUAGE); prefs.remove(TASKER_INTEGRATION_ENABLED)
            prefs.remove(AUTO_ASSIGN_TO_ME); prefs.remove(TODAY_SHOW_UPCOMING_WHEN_EMPTY)
            prefs.remove(DUE_COUNTDOWN_ENABLED); prefs.remove(POSTPONEMENT_WARNING_THRESHOLD)
            prefs.remove(PROJECTS_FEATURE_ENABLED); prefs.remove(PEOPLE_FEATURE_ENABLED); prefs.remove(TAGS_FEATURE_ENABLED)
        }
    }
}
