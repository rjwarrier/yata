# Settings redesign inventory

Branch: `codex/settings-redesign`. Reference: Vayana's `docs/SETTINGS_REARRANGEMENT_GUIDE.md` (8 December 2026).

The checkpoint before redesign is `1dd33cb` on `master`, pushed to origin. It contains all previously untracked reports and release/store artifacts.

## User-facing organization

| Purpose | Category | Groups / controls |
|---|---|---|
| Tasks & planning | Tasks & quick add | Task behavior (Today fallback, countdown, Undo, swipe actions, confetti, subtask completion); new-task defaults (assignee, due date, priority, estimate, list, project, tags, reminder time, postponement warning); quick-add date aliases |
| Tasks & planning | Navigation & features | Bottom panel, labels, quick-add button, startup tab; visible tabs with last-tab protection; links to enabled project/people/tag managers |
| Tasks & planning | Notifications | Permission health and system settings; daily agenda and time; overdue nudges; quiet hours and times; quick snooze times |
| Personalization | Appearance & display | Style and colors (theme modes, enhanced theming, Material You, seed previews, saved presets, intensity, tint); text and display (font, interface size, text size, row-density preview, cards); motion |
| Personalization | Language & region | App language; date and time format, week start, holiday calendar; voice recognition language |
| Personalization | Sound & feedback | Completion sound and haptics |
| Data & privacy | Privacy & security | Existing app lock, PIN authentication/setup and timeout |
| Data & privacy | Data management | CSV/text and Markdown imports; CSV/calendar exports; Trash, retention, archive and auto-archive; confirmed deletion |
| Data & privacy | Backup & sync | Remote configuration and restore tools; local backup and restore; backup to file and restore from file |
| Data & privacy | Integrations | Tasker access and permission-gated device calendar events |
| Help & app | Help & about | Guide, crash logs, welcome tour, app details, existing demo controls, sharing and other apps |

Profile name, email and photo stay on Settings home. There is one file-restore editor under Backup & sync; data management retains task imports. Existing distinct remote/local restore flows are preserved.

## Persistence and interaction contract

The redesign preserves DataStore keys, enum values, defaults, databases, permission policies and migrations. The follow-up audit fixes incomplete reset coverage and reconciliation, makes theme application atomic and enforces last-tab protection in persistence. Existing setters continue to own validation; `UserPreferences.kt` remains the source of defaults and reset behavior. Root reset and existing confirmations remain available. Hiding swipe, agenda, quiet-hour, feature-specific or lock controls retains their values.

Toggles apply immediately through one accessible row target. Choices retain their existing selectors and apply callbacks. Interface/text scale and intensity/tint now open focused editors with local, saveable drafts, Save and Cancel. Dismissal cancels; unchanged Save skips the callback. Discrete scale values snap using double-precision arithmetic; continuous values retain precision. Profile and theme-name drafts and their dialog visibility restore together. Credential handling is unchanged.

The resource-backed search inventory is `SettingsSearchIndex.kt`. Every section has a stable list key; search includes localized labels, descriptions and option labels, including dependent settings. Search targets a containing section without enabling hidden controls. Remote configuration, holiday configuration and crash logs open their existing pages directly. Search queries and list positions restore when returning. Existing route segments and aliases remain compatible.

## Implementation record

The following existing setting callbacks remain in their canonical groups. Keys shown are extracted from the existing preference setters; delegated validation remains in those setters. Actions and secondary pages are listed above and in the search index.

| Existing callback | Existing key / owner | Destination | Section anchor |
|---|---|---|---|
| `setAppLanguage` | Existing ViewModel setter / delegation | `LANGUAGE_REGION` | `language_app` |
| `setTimeFormat` | `time_format` | `LANGUAGE_REGION` | `language_formats` |
| `setDateFormat` | `date_format` | `LANGUAGE_REGION` | `language_formats` |
| `setStartOfWeekSunday` | `start_of_week_sunday` | `LANGUAGE_REGION` | `language_formats` |
| `setVoiceRecognitionLanguage` | `voice_recognition_language` | `LANGUAGE_REGION` | `language_voice` |
| `setThemeMode` | `theme_mode` | `APPEARANCE_DISPLAY` | `appearance_display_0` |
| `setEnhancedM3ThemingEnabled` | Existing setter / validation | `APPEARANCE_DISPLAY` | `appearance_display_0` |
| `setDynamicColorEnabled` | `dynamic_color_enabled` | `APPEARANCE_DISPLAY` | `appearance_display_0` |
| `setCustomThemeSeedColor` | `custom_theme_seed_color` | `APPEARANCE_DISPLAY` | `appearance_display_0` |
| `setColorIntensity` | `color_intensity` | `APPEARANCE_DISPLAY` | `appearance_display_0` |
| `setBackgroundTint` | `background_tint` | `APPEARANCE_DISPLAY` | `appearance_display_0` |
| `setAppFont` | `app_font` | `APPEARANCE_DISPLAY` | `appearance_display_1` |
| `setUiScale` | `ui_scale` | `APPEARANCE_DISPLAY` | `appearance_display_1` |
| `setTextScale` | `text_scale` | `APPEARANCE_DISPLAY` | `appearance_display_1` |
| `setTaskRowDensity` | `task_row_density` | `APPEARANCE_DISPLAY` | `appearance_display_1` |
| `setTaskCardBackground` | `task_card_background` | `APPEARANCE_DISPLAY` | `appearance_display_1` |
| `setMotionMode` | `motion_mode`, `reduce_motion_enabled` | `APPEARANCE_DISPLAY` | `appearance_motion` |
| `setFloatingBottomNavEnabled` | `floating_bottom_nav_enabled` | `NAVIGATION_FEATURES` | `navigation_features_0` |
| `setBottomNavLabelsEnabled` | `bottom_nav_labels_enabled` | `NAVIGATION_FEATURES` | `navigation_features_0` |
| `setFabPosition` | `fab_position` | `NAVIGATION_FEATURES` | `navigation_features_0` |
| `setStartupTab` | `startup_tab` | `NAVIGATION_FEATURES` | `navigation_features_0` |
| `setTaskerIntegrationEnabled` | `tasker_integration_enabled` | `INTEGRATIONS` | `integrations_0` |
| `setShowCalendarEvents` | `show_calendar_events` | `INTEGRATIONS` | `integrations_0` |
| `setCompletionSoundEnabled` | `completion_sound_enabled` | `SOUND_FEEDBACK` | `sound_feedback_0` |
| `setHapticsEnabled` | `haptics_enabled` | `SOUND_FEEDBACK` | `sound_feedback_0` |
| `setAutoAssignToMe` | `auto_assign_to_me` | `TASK_DEFAULTS` | `task_defaults_0` |
| `setTodayShowUpcomingWhenEmpty` | `today_show_upcoming_when_empty` | `TASK_DEFAULTS` | `task_defaults_0` |
| `setDueCountdownEnabled` | `due_countdown_enabled` | `TASK_DEFAULTS` | `task_defaults_0` |
| `setUndoWindowSeconds` | `undo_window_seconds` | `TASK_DEFAULTS` | `task_defaults_0` |
| `setTaskSwipeActionsEnabled` | `task_swipe_actions_enabled` | `TASK_DEFAULTS` | `task_defaults_0` |
| `setSwipeRightAction` | `swipe_right_action` | `TASK_DEFAULTS` | `task_defaults_0` |
| `setSwipeLeftAction` | `swipe_left_action` | `TASK_DEFAULTS` | `task_defaults_0` |
| `setConfettiEnabled` | `confetti_enabled` | `TASK_DEFAULTS` | `task_defaults_0` |
| `setSubtaskCompletionAction` | `subtask_completion_action` | `TASK_DEFAULTS` | `task_defaults_0` |
| `setDefaultDueDate` | `default_due_date` | `TASK_DEFAULTS` | `task_defaults_values` |
| `setDefaultPriority` | `default_priority` | `TASK_DEFAULTS` | `task_defaults_values` |
| `setDefaultEstimateMinutes` | `default_estimate_minutes` | `TASK_DEFAULTS` | `task_defaults_values` |
| `setDefaultListId` | `default_list_id` | `TASK_DEFAULTS` | `task_defaults_values` |
| `setDefaultProjectId` | `default_project_id` | `TASK_DEFAULTS` | `task_defaults_values` |
| `setDefaultTagIds` | `default_tag_ids` | `TASK_DEFAULTS` | `task_defaults_values` |
| `setPostponementWarningThreshold` | `postponement_warning_threshold` | `TASK_DEFAULTS` | `task_defaults_values` |
| `setDailyAgendaEnabled` | `daily_agenda_enabled` | `NOTIFICATIONS` | `notifications_0` |
| `setOverdueNudgesEnabled` | `overdue_nudges_enabled` | `NOTIFICATIONS` | `notifications_0` |
| `setQuietHoursEnabled` | `quiet_hours_enabled` | `NOTIFICATIONS` | `notifications_0` |
| `setTodayTabEnabled` | `today_tab_enabled` | `NAVIGATION_FEATURES` | `navigation_features_1` |
| `setUpcomingTabEnabled` | `upcoming_tab_enabled` | `NAVIGATION_FEATURES` | `navigation_features_1` |
| `setProjectsFeatureEnabled` | `projects_feature_enabled` | `NAVIGATION_FEATURES` | `navigation_features_1` |
| `setPeopleFeatureEnabled` | `people_feature_enabled` | `NAVIGATION_FEATURES` | `navigation_features_1` |
| `setTagsFeatureEnabled` | `tags_feature_enabled` | `NAVIGATION_FEATURES` | `navigation_features_1` |
| `setAppLockEnabled` | `app_lock_enabled` | `PRIVACY_SECURITY` | `privacy_security_0` |
| `setAppLockPin` | `app_lock_pin_salt`, `app_lock_pin_hash`, `app_lock_pin_length` | `PRIVACY_SECURITY` | `privacy_security_0` |
| `setAppLockTimeoutMinutes` | `app_lock_timeout_minutes` | `PRIVACY_SECURITY` | `privacy_security_0` |
| `setTrashRetentionDays` | `trash_retention_days` | `DATA_MANAGEMENT` | `data_management_1` |
| `setAutoArchiveDays` | `auto_archive_days` | `DATA_MANAGEMENT` | `data_management_1` |
| `setSftpBackupEnabled` | `sftp_backup_enabled` | `BACKUP_SYNC` | `backup_sync_1` |
| `setRemoteBackupKeepCount` | Existing ViewModel setter / delegation | `BACKUP_SYNC` | `backup_sync_1` |
| `setLocalBackupEnabled` | `local_backup_enabled` | `BACKUP_SYNC` | `backup_sync_2` |

## Verification record

The initial redesign checks below are supplemented by the broader [settings audit](SETTINGS_AUDIT.md), which records isolated persistence checks, the complete JVM regression suite, optimizations and remaining integration limits.

- Source audit: all existing ViewModel callbacks and navigation/actions remain; duplicate scale write sites and the duplicate file-restore callback were intentionally consolidated.
- Native reference: Pixel 9 Pro XL, 1008 × 2244, density override 294 dpi. Inspected unlocked Display & touch detail page and its connected rows; app colors/font remain theme-driven.
- `:app:testDebugUnitTest --tests com.mj.yata.SettingsRedesignTest`: 4 tests passed, covering legacy routes, searchable anchors, conditional backup/language offsets, fractional/integer slider grids, bounds and continuous precision.
- `:app:assembleDebug`: passed. APK certificate matched the installed debug certificate before a successful `adb install -r`; app data was retained.
- Static inventory check: all 29 actual lazy-list anchors match the indexed order within their 11 destination pages; keys are unique. `git diff --check` passed.
- Device checks: Settings home groups; Language & region reachability and layout; Appearance controls; UI-size draft changed from 100% to 130% and cancelled back to 100%; voice search destination; date-alias search revealing the final section; Back preserving the typed query and results. Fresh screenshots confirmed the search checks after accessibility snapshots proved unreliable during part of the session.
- A notification-shade tap briefly disabled Wi-Fi during verification; Wi-Fi was immediately re-enabled and the shade closed. No destructive app-data operations were performed.
- Not separately exercised: successful changed-value saves to live preferences, process-death/editor recreation, other locales/RTL, synthetic narrow-screen/font-scale configurations, notification delivery, last-tab interaction, and real import/restore/credential flows. Their existing callbacks and constraints were preserved; pure slider and route/search behavior is covered by the focused tests above.
- Live imports, restores, storage changes, credential changes, destructive reset/deletion and demo mode are not exercised on the user's data. No instrumented test suite is run on the phone.
