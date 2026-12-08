# YATA deep scan: bug fixes and feature optimization scope

Date: 5 November 2026  
Scope: assessment and proposed work only; no implementation changes.

## Summary

Prioritize data protection before expanding features. The scan inventoried 301 Kotlin source files and 59 JVM test files, then traced task writes, recurrence, backup/restore, sync, reminders, search, widgets, and supporting tests. This is a targeted source-level audit, not a claim that every file or runtime path was exhaustively verified.

## Highest-priority fixes

### 1. P1 — Local backups can report success but fail to restore

Backups are encrypted as `filename.tmp`, verified, then renamed. Android's `EncryptedFile` authenticates the filename, so opening the final filename uses different authentication data. A focused check with the underlying crypto library reproduced the authentication failure.

**Scope:** Preserve the filename during publication, verify the final backup, and provide recovery handling for affected existing backups.

**Acceptance:** A published backup decrypts and restores through the actual restore entry point; existing affected backups have a tested recovery path.

Evidence: [LocalBackupManager.kt](app/src/main/java/com/mj/yata/data/local/backup/LocalBackupManager.kt), lines 92–107 and 129–132. [Android implementation](https://android.googlesource.com/platform/frameworks/support/+/f2e05c341382db64d127118a13451dcaa554b702/security/crypto/src/main/java/androidx/security/crypto/EncryptedFile.java).

### 2. P1 — Duplicating a task can move subtasks away from the original

Duplication generates a new task ID but retains every subtask ID. Subtask IDs are globally unique; the subsequent upsert changes their owning task. Project rollover uses the same duplication helper. The database ownership behavior was reproduced in isolation.

**Scope:** Generate fresh subtask IDs, remap parent-child references, and reset copied recurring-series identity.

**Acceptance:** Original and duplicate retain independent nested checklists; edits or deletion on one do not affect the other. Cover single duplication, bulk duplication, and project rollover.

Evidence: [TaskOperations.kt](app/src/main/java/com/mj/yata/domain/usecase/TaskOperations.kt), lines 219–245; [SubtaskEntity.kt](app/src/main/java/com/mj/yata/data/local/db/entity/SubtaskEntity.kt); [YataRepositoryImpl.kt](app/src/main/java/com/mj/yata/data/repository/YataRepositoryImpl.kt), subtask upserts.

### 3. P1 — Deleting a project or list can permanently delete tasks already in Trash

Deletion queries detach only tasks whose `deletedAt` is null. Previously trashed tasks retain the container reference and disappear through the foreign-key cascade when the container is deleted. This was reproduced using the exported database schema.

**Scope:** Detach all affected tasks while preserving existing trash timestamps; cover both projects and lists.

**Acceptance:** Previously trashed tasks, subtasks, and comments remain recoverable after container deletion.

Evidence: [YataDaos.kt](app/src/main/java/com/mj/yata/data/local/db/dao/YataDaos.kt), lines 317–322; [TaskEntity.kt](app/src/main/java/com/mj/yata/data/local/db/entity/TaskEntity.kt), cascading container foreign keys.

### 4. P1 — A failed scheduled backup can suppress its own retry

The scheduler records the current fingerprint as settled even when a destination fails. WorkManager requests a retry, but that retry sees the unchanged fingerprint and skips the operation. This is source-traced rather than an end-to-end worker reproduction.

**Scope:** Record successful state only after required destinations succeed, preferably per destination. Separate remote-change polling from local-change detection.

**Acceptance:** Failure → retry → success works without another user edit; one successful destination does not suppress retries for another.

Evidence: [BackupOperations.kt](app/src/main/java/com/mj/yata/domain/usecase/BackupOperations.kt), lines 183–193; [UnifiedBackupWorker.kt](app/src/main/java/com/mj/yata/data/backup/UnifiedBackupWorker.kt), retry handling.

### 5. P1 candidate — Sync has a remaining window for overwriting local edits

Sync reads current data, calculates the merge, creates a recovery backup, and later replaces local state. Ordinary task writes do not share a lock or revision check with that sequence. An edit committed after the merge snapshot can be overwritten.

**Confidence:** Source-traced concurrency risk; not reproduced on a device.

**Scope:** Add revision validation or coordinate the final read/merge/apply with repository writes.

**Acceptance:** Controlled concurrent edits and additions survive at every boundary between snapshot capture and replacement.

Evidence: [SnapshotSync.kt](app/src/main/java/com/mj/yata/data/sync/SnapshotSync.kt), lines 902–940; [JsonExporter.kt](app/src/main/java/com/mj/yata/util/JsonExporter.kt), lines 625–645.

## Functional fixes

| Priority | Finding and impact | Proposed scope and verification |
|---|---|---|
| P2 | **Monthly recurrence can get stuck.** Monthly on the 31st produced February 28 repeatedly in a focused execution check. | Require every next occurrence to advance; cover days 29–31, leap years, and multi-month intervals. [RecurrenceEvaluator.kt](app/src/main/java/com/mj/yata/util/RecurrenceEvaluator.kt), line 142. |
| P2 | **Skipping recurrence leaves unfinished work behind.** The historical copy remains live, incomplete, and due on its original date, so it remains overdue. | Represent skipped occurrences explicitly or exclude their history from actionable tasks and overdue analytics. [YataRepositoryImpl.kt](app/src/main/java/com/mj/yata/data/repository/YataRepositoryImpl.kt), line 336. |
| P2 | **Recurring checklist rollover is incomplete.** Completed subtask states remain on the next occurrence; historical copies lose nesting because parent references become null. | Preserve historical hierarchy and define/reset checklist state for the next occurrence. [YataRepositoryImpl.kt](app/src/main/java/com/mj/yata/data/repository/YataRepositoryImpl.kt), lines 260–289. |
| P2 | **Stored times depend on language.** Swedish `3:00 em` failed parsing under English. Cross-language sync or language changes can make reminders fall back to the default time. | Store locale-independent times, localize display only, and support legacy stored values. Test cross-locale round trips. [TaskScheduleUtils.kt](app/src/main/java/com/mj/yata/util/TaskScheduleUtils.kt), line 25. |
| P2 | **Reminder settings do not update existing alarms.** Quiet-hours and default-time setters only persist preferences. Existing alarms retain old trigger times. | Reconcile active alarms after settings change; test alarms scheduled before enabling quiet hours. [MainViewModel.kt](app/src/main/java/com/mj/yata/ui/screen/main/MainViewModel.kt), lines 1246–1255 and 2918–2922. |
| P2 | **Focus time can land on the wrong recurring occurrence.** Completion advances the same task ID without settling its timer; stopping later adds elapsed time to the next occurrence. | Settle the timer before recurrence advances, coordinate competing start/stop actions, and retain sessions across failed writes. [FocusTimerOperations.kt](app/src/main/java/com/mj/yata/domain/usecase/FocusTimerOperations.kt), line 41. |
| P2 | **Search date filters can remain on yesterday.** Filtering uses `LocalDate.now()` inside `remember`, without the observable app date in its keys. | Subscribe to `AppClock.today`; test Due today and Overdue across midnight without editing the search. [SearchScreen.kt](app/src/main/java/com/mj/yata/ui/screen/search/SearchScreen.kt), line 500. |

Except for the focused recurrence and locale checks described above, these functional findings are based on source tracing and require integration verification.

## Feature and performance optimization

Sizes describe relative implementation scope, not delivery commitments. Performance benefits require measurement.

| Opportunity | Bounded scope | Size |
|---|---|---|
| Faster search on large datasets | Move parsing/filtering out of composition, debounce before expensive parsing, cancel obsolete searches, and load Archive/Trash only when requested. Preserve existing matching behavior. | Medium |
| Cheaper sync with stable storage usage | Apply changed records selectively and reuse unchanged avatar files. Imports currently create fresh UUID-named avatar files; no cleanup was found for superseded restored avatars. See [JsonExporter.kt](app/src/main/java/com/mj/yata/util/JsonExporter.kt), line 75. | Medium–large |
| Complete saved searches | Save query text, entity selections, and Archive/Trash scope alongside smart filters. Saved views currently encode only smart-filter enums. See [SearchScreen.kt](app/src/main/java/com/mj/yata/ui/screen/search/SearchScreen.kt), line 489. | Medium |
| Backup health and recovery selection | Show last verified success per destination, distinguish failure from unchanged state, and allow preview/selection of local recovery snapshots. | Medium |
| Localization consistency | Replace remaining English recurrence/widget text, validate plural forms and placeholders, and enforce checks in CI. | Medium |
| Measured performance coverage | Benchmark populated search, scrolling, capture, and sync; expand the baseline-profile journey and verify profile packaging. | Medium |

## Proposed implementation batches

1. **Data protection:** Backup publication/retry, duplication, container deletion, and the sync race.
2. **Scheduling correctness:** Recurrence, checklist history, locale-independent times, reminder reconciliation, timer settlement, and date-sensitive search.
3. **Optimization and feature polish:** Search performance, incremental sync/avatar reuse, saved searches, recovery UX, and localization.

Each batch should include regression coverage for its user-visible failure sequences. No implementation, migration, release, or deployment is included in this report-only scope.

## Validation and limitations

- Source-level tracing covered the principal data and UI flows described above.
- Isolated crypto verification reproduced failure when the authenticated filename changes from the temporary name to the published name.
- In-memory SQLite checks reproduced subtask reassignment and deletion of previously trashed tasks through container cascades.
- Focused execution against existing compiled app classes reproduced repeated February 28 recurrence and the Swedish-to-English time parsing failure.
- **89 cached compiled unit tests passed.** These are not a fresh-build validation of the current checkout.
- A fresh Gradle test run failed during startup with `Unable to establish loopback connection`.
- No device tests, live-data operations, or remote sync operations were performed.
- Existing tests cover duplication titles and retry classification, but miss the destructive duplication and retry-state sequences identified here.
- Existing project changes were left untouched. Only this requested report was added after the audit.
