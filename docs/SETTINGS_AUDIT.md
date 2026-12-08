# Settings audit and optimization

Date: 8 December 2026. Branch: `codex/settings-redesign`.

## Scope and method

Audited the 11 settings categories, their 29 list destinations, existing callbacks, and linked remote configuration, holiday/calendar and diagnostics pages. Ordinary preferences are exercised through the real `UserPreferences` code against private temporary DataStore files. Each choice is written and read, then the store is closed and reopened to check persistence. No test uses the connected phone's preference file or task database.

The `SettingsPersistenceTest` matrix below covers 69 ordinary preference controls. Additional cases cover six time pairs, hidden dependent values, theme transactions, concurrent tab changes, reset preservation, PIN verification/removal, aliases, holidays, saved themes, remote configuration identity changes and reminder scheduling. App language remains owned by Android/AppCompat rather than DataStore; its picker callback and translated resource coverage were inspected separately.

## Findings fixed

| Area | Finding | Change / evidence |
|---|---|---|
| Reset | Auto-assignment, Today fallback, countdown, postponement threshold and project/people/tag visibility were omitted | Reset removes those preference overrides while preserving profile, PIN, backups and task data; isolated assertions cover both sides |
| Reminders | UI could schedule jobs before an asynchronous save finished; reset did not reconcile already-scheduled task alarms | One serialized operations layer persists first, schedules from saved values and reconciles alarms after reset; a fake scheduler asserts the saved values at callback time and the existing alarm integration test checks actual AlarmManager times |
| Unchanged edits | Reminder setters rebuilt alarms even if their values had not changed | Unchanged settings skip both persistence and scheduling; unchanged estimate saves are skipped too |
| Saved themes | Applying a preset performed six separate preference edits | One atomic DataStore transaction; the write-count test records exactly one changed update and zero for reapplying the same preset |
| Tabs | Only the UI prevented hiding the final tab | The invariant is checked inside each DataStore transaction; five concurrent disable requests leave one visible tab |
| Cold start | Remembered editors could initialize from temporary StateFlow defaults | Settings and remote editors wait until the saved aggregate has loaded before initializing drafts or accepting input |
| Remote Save | Save navigated away before persistence succeeded and could be tapped repeatedly | Navigate only in the successful-save callback, disable duplicate Save/connection actions while saving and clear busy state on failure |
| Sync efficiency | Re-saving an unchanged GitHub server identity cleared the head/hash cursor | Preserve cursors on unchanged configuration; changing owner/repo/branch/API/provider invalidates them; SFTP pin preservation/invalidation is checked too |
| Drafts | Ordinary remote fields and holiday date/name drafts were lost on recreation | Saveable state for non-secret values, month/date restoration and date-keyed holiday drafts; credentials retain their existing memory-only handling |
| Search | Linked configuration labels were missing; each query rebuilt normalized haystacks | Index linked server/calendar/diagnostic labels once, normalize each document once and split each query once; matching tests cover accents, whitespace, multiple terms and Turkish casing while retaining Indic vowel signs |
| Permissions | Calendar and device-lock availability could stay stale after an Android Settings visit | Refresh external status on resume without repeatedly querying the platform during ordinary recomposition |
| Localization | 25 new labels were absent from all translated resources | Added translations in all 24 locales; locale parity is verified by the project task |
| Regression suite | Two migration fixtures seeded a disabled project flag but expected an enabled value | Fixtures now explicitly seed the intended state, with additional disabled-value preservation cases; production migrations and database schema are unchanged |

## Preference persistence matrix

Every row below is written through its existing setter, read from its flow, and checked after a real store reload. Enum entries exercise every declared choice. Remote hostnames and profile details are synthetic.

| Preference | Setter | Exercised values |
|---|---|---|
| `themeMode` | `setThemeMode` | `ThemeMode.entries` |
| `appFont` | `setAppFont` | `AppFont.entries` |
| `colorIntensity` | `setColorIntensity` | `ColorIntensity.entries` |
| `backgroundTint` | `setBackgroundTint` | `BackgroundTint.entries` |
| `motionMode` | `setMotionMode` | `MotionMode.entries` |
| `taskRowDensity` | `setTaskRowDensity` | `TaskRowDensity.entries` |
| `swipeRightAction` | `setSwipeRightAction` | `SwipeAction.entries` |
| `swipeLeftAction` | `setSwipeLeftAction` | `SwipeAction.entries` |
| `startupTab` | `setStartupTab` | `StartupTab.entries` |
| `fabPosition` | `setFabPosition` | `FabPosition.entries` |
| `timeFormat` | `setTimeFormat` | `TimeFormat.entries` |
| `dateFormat` | `setDateFormat` | `DateFormat.entries` |
| `defaultDueDate` | `setDefaultDueDate` | `DefaultDueDate.entries` |
| `subtaskCompletionAction` | `setSubtaskCompletionAction` | `SubtaskCompletionAction.entries` |
| `defaultPriority` | `setDefaultPriority` | `listOf("none", "low", "med", "high")` |
| `uiScale` | `setUiScale` | `listOf(0.85f, 1f, 1.3f)` |
| `textScale` | `setTextScale` | `listOf(0.85f, 1f, 1.3f)` |
| `undoWindowSeconds` | `setUndoWindowSeconds` | `listOf(4, 8, 15)` |
| `postponementWarningThreshold` | `setPostponementWarningThreshold` | `listOf(1, 3, 10)` |
| `appLockTimeoutMinutes` | `setAppLockTimeoutMinutes` | `listOf(0, 1, 5, 15)` |
| `voiceRecognitionLanguage` | `setVoiceRecognitionLanguage` | `listOf("default", "en-IN", "hi-IN")` |
| `defaultEstimateMinutes` | `setDefaultEstimateMinutes` | `listOf(1, 60, 1440, null)` |
| `defaultListId` | `setDefaultListId` | `listOf("isolated-list", "")` |
| `defaultProjectId` | `setDefaultProjectId` | `listOf("isolated-project", "")` |
| `defaultTagIds` | `setDefaultTagIds` | `listOf(setOf("tag-a", "tag-b"), emptySet())` |
| `userName` | `setUserName` | `listOf("Synthetic person", "")` |
| `userEmail` | `setUserEmail` | `listOf("synthetic@example.invalid", "")` |
| `userPhotoUri` | `setUserPhotoUri` | `listOf("content://isolated/avatar", null)` |
| `customThemeSeedColor` | `setCustomThemeSeedColor` | `listOf(0xff136c70.toInt(), null)` |
| `trashRetentionDays` | `setTrashRetentionDays` | `listOf(7, 30, 90)` |
| `autoArchiveDays` | `setAutoArchiveDays` | `listOf(0, 7, 30)` |
| `weekendDays` | `setWeekendDays` | `listOf(setOf("SA", "SU"), setOf("FR"))` |
| `backupIntervalMinutes` | `setBackupIntervalMinutes` | `listOf(15L, 60L, 1440L)` |
| `sftpKeepCount` | `setSftpKeepCount` | `listOf(2, 5, 15)` |
| `remoteBackupProtocol` | `setRemoteBackupProtocol` | `RemoteBackupProtocol.entries` |
| `sftpPort` | `setSftpPort` | `listOf(22, 2222)` |
| `sftpHost` | `setSftpHost` | `listOf("synthetic.invalid", "")` |
| `sftpUsername` | `setSftpUsername` | `listOf("synthetic", "")` |
| `sftpAuthMethod` | `setSftpAuthMethod` | `listOf("PASSWORD", "PRIVATE_KEY")` |
| `sftpRemoteDir` | `setSftpRemoteDir` | `listOf("/isolated", "/yata-backups")` |
| `enhancedM3ThemingEnabled` | `setEnhancedM3ThemingEnabled` | `listOf(false, true)` |
| `floatingBottomNavEnabled` | `setFloatingBottomNavEnabled` | `listOf(false, true)` |
| `bottomNavLabelsEnabled` | `setBottomNavLabelsEnabled` | `listOf(false, true)` |
| `dynamicColorEnabled` | `setDynamicColorEnabled` | `listOf(false, true)` |
| `completionSoundEnabled` | `setCompletionSoundEnabled` | `listOf(false, true)` |
| `hapticsEnabled` | `setHapticsEnabled` | `listOf(false, true)` |
| `taskSwipeActionsEnabled` | `setTaskSwipeActionsEnabled` | `listOf(false, true)` |
| `taskCardBackground` | `setTaskCardBackground` | `listOf(false, true)` |
| `peopleFeatureEnabled` | `setPeopleFeatureEnabled` | `listOf(false, true)` |
| `projectsFeatureEnabled` | `setProjectsFeatureEnabled` | `listOf(false, true)` |
| `tagsFeatureEnabled` | `setTagsFeatureEnabled` | `listOf(false, true)` |
| `todayTabEnabled` | `setTodayTabEnabled` | `listOf(false, true)` |
| `upcomingTabEnabled` | `setUpcomingTabEnabled` | `listOf(false, true)` |
| `confettiEnabled` | `setConfettiEnabled` | `listOf(false, true)` |
| `startOfWeekSunday` | `setStartOfWeekSunday` | `listOf(false, true)` |
| `autoAssignToMe` | `setAutoAssignToMe` | `listOf(false, true)` |
| `todayShowUpcomingWhenEmpty` | `setTodayShowUpcomingWhenEmpty` | `listOf(false, true)` |
| `dueCountdownEnabled` | `setDueCountdownEnabled` | `listOf(false, true)` |
| `dailyAgendaEnabled` | `setDailyAgendaEnabled` | `listOf(false, true)` |
| `overdueNudgesEnabled` | `setOverdueNudgesEnabled` | `listOf(false, true)` |
| `quietHoursEnabled` | `setQuietHoursEnabled` | `listOf(false, true)` |
| `observeNonWorkingDays` | `setObserveNonWorkingDays` | `listOf(false, true)` |
| `taskerIntegrationEnabled` | `setTaskerIntegrationEnabled` | `listOf(false, true)` |
| `appLockEnabled` | `setAppLockEnabled` | `listOf(false, true)` |
| `localBackupEnabled` | `setLocalBackupEnabled` | `listOf(false, true)` |
| `sftpBackupEnabled` | `setSftpBackupEnabled` | `listOf(false, true)` |
| `ftpUseTls` | `setFtpUseTls` | `listOf(false, true)` |
| `ftpStrictTls` | `setFtpStrictTls` | `listOf(false, true)` |
| `showCalendarEvents` | `setShowCalendarEvents` | `listOf(false, true)` |

## Verification

| Check | Result |
|---|---|
| Full JVM regression suite | **843 tests, 0 failures, 0 errors, 0 skipped**, across 76 suites |
| Focused preference tests | 8 cases including 69 ordinary setting controls, real file reloads, all time pairs, concurrent tabs, atomic themes, reset, PIN/alias/holiday flows, scheduling and remote identity preservation |
| Settings route/search/numeric tests | 6 tests passed |
| Real AlarmManager reconciliation test | Passed in local Robolectric |
| Database migration contracts | 14 tests passed, including enabled and disabled project-flag preservation |
| Locale parity | Passed across all 24 translated locale files |
| Debug APK | Built successfully and installed with `adb install -r`; no uninstall or data clearing |
| Phone navigation | All 11 categories opened, returned with Back and retained the exact entered query |
| Whitespace check | `git diff --check` passed |
| Android lint | Completed; **221 existing app-wide errors and 1208 warnings remain**. No errors remain in the audited settings implementation files listed below. Lint's nonfatal project configuration does not imply a clean lint report. |

The final lint report has no errors in `SettingsScreen.kt`, `RemoteSyncScreen.kt`, `UserPreferences.kt`, `HolidayCalendarScreen.kt`, the new settings helpers, or `ReminderSettingsOperations.kt`. The remaining app-wide errors comprise resource annotation usage, resource access in other screens, modifier usage and incomplete plural quantity forms in existing translations. The earlier audit report contained 265 errors; correcting localized-resource access in the two settings screens reduced that count to 221. See `app/build/reports/lint-results-debug.html` for the generated report.

## Phone category navigation

The audit build was installed over the existing app with its matching signing key. Each category below was opened through Settings search, its title was checked, Back returned to Settings home, and the exact entered query was retained. A focused-window check aborted navigation if YATA was not in front. No toggle, data action, credential editor or integration connection was applied.

| Category | Open | Back | Query retained |
|---|---|---|---|
| Tasks & quick add | Pass | Pass | Pass |
| Navigation & Features | Pass | Pass | Pass |
| Notifications | Pass | Pass | Pass |
| Appearance & Display | Pass | Pass | Pass |
| Language & region | Pass | Pass | Pass |
| Sound & feedback | Pass | Pass | Pass |
| Privacy & Security | Pass | Pass | Pass |
| Data Management | Pass | Pass | Pass |
| Backup & Sync | Pass | Pass | Pass |
| Integrations | Pass | Pass | Pass |
| Help & About | Pass | Pass | Pass |

## Boundaries of the checks

- Backend state, persistence, reset, no-op behavior, scheduling order and tab concurrency are automated against isolated files and fake or local Android schedulers. The full JVM suite also exercises the existing backup/restore, encryption, retention, sync, parser and app-lock policy tests.
- Previous device checks covered the regrouped home, Language & region, Appearance, numeric draft cancellation, search destinations and retaining a search query after Back. The audit build is installed separately after validation.
- No live destructive reset, data deletion, import, restore, credential/PIN change, account connection or calendar permission change is performed on the user's phone. Those platform/external flows are not claimed as end-to-end verified merely because their persistence code or callback was tested.
- Ordinary draft recreation has been corrected in code; complete process-death UI restoration, alternate font scales, RTL and every translated layout are not covered by the JVM preference tests. Translation parity verifies completeness, not native-speaker review.
