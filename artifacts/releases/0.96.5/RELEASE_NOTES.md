`versionCode 33`. Upgrades in place over 0.96.2.

### Fixed

- Settle focus sessions before task completion or recurrence advancement and retain sessions after failed writes.
- Refresh search date filters when the app date changes at midnight.

- Store task times independently of language and read legacy localized times after language changes.
- Reconcile existing reminder alarms after quiet-hours or default-time settings change.

- Archive skipped recurring-task history so it does not remain actionable or overdue.
- Preserve nested recurring checklist history and reset checklist completion for each next occurrence.

- Protect local edits and additions during the final sync merge/apply transaction.
- Ensure monthly recurrence advances after dates are clamped to shorter months.

- Keep previously trashed tasks recoverable when deleting their project or list.
- Retry failed scheduled backup destinations without another edit and continue polling remote changes.

- Publish local backups with verifiable encryption and recover backups affected by older filename changes.
- Preserve independent nested checklists when duplicating tasks or rolling projects forward.

- Include archived tasks in PDF and image exports from projects, lists, tags, and people,
  subject to the selected completed-task and completion-date filters.

### Added
- Google Play link in About; Share YATA offers independently selectable Play Store and GitHub
  links, both enabled by default, and an updated promotional image.
- Illustrated user guide, feature reference, sync and backup setup, developer guide and
  documentation index, with locally stored demo screenshots and expanded README walkthroughs.

### Changed
- Show simple “How to fix” dialogs for sync and connection failures, with an online FAQ.
  Detect empty GitHub repositories during setup and explain how to add a README before syncing.
- Prepare the app-sharing image off the UI thread, prevent duplicate preparation, improve
  attachment permissions, and make the image option accessible through its full toggle row.
- Target Android 16 (API 36) for Google Play compatibility. Version 0.96.5 (versionCode 33)
  keeps support for Android 8.0 and later; existing app data upgrades in place.

### Known issues
- A focus session interrupted after its minutes are saved but before the timer is cleared can
  be counted again when retried.
- Skipped recurring occurrences are archived, but PDF/image exports can still count that
  incomplete history as overdue.
