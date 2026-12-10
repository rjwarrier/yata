`versionCode 34`. Signed release for Android 8.0 and later; targets Android 16 (API 36).

### Added

- Date Received on tasks, with natural-language entry, sorting, per-project visibility, and recognition of common receipt-date shorthand.
- Per-project and per-list task title hints and task-type suggestions to speed up consistent task entry.

### Changed

- Settings organized by purpose, with connected rows and dedicated Language & region and Integrations pages. Search opens the relevant settings group or linked configuration page and retains its query when returning.
- Size and color adjustments use Save/Cancel drafts. Settings and remote configuration load saved values before editing, preserve ordinary drafts, and refresh external permission status on return.
- Faster settings updates: saved themes apply in one transaction, unchanged reminder values skip alarm rebuilds, and unchanged GitHub configuration preserves its sync cursor.
- Redesigned settings labels translated into all 24 supported locales.

### Fixed

- Reset settings restores task behavior and tab visibility and reconciles reminder alarms and background jobs. Concurrent tab changes cannot hide every tab.
- Remote configuration returns after a successful save and prevents duplicate Save actions.
- Preserve literal and escaped AM/PM text when renaming tasks. Received-date recognition now respects entity names, negation, task metadata, explicit dates, and manual date choices.
- Keep received-date defaults independent across bulk task rows and refresh creation-day defaults after midnight.
