# Changelog

All notable changes to YATA, newest first.

Format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Version numbers are the
app's `versionName`, with `versionCode` noted alongside since Android upgrades key off that.

**Working convention:** every user-visible change goes under `[Unreleased]` in the same commit that
makes it. At release time that section is renamed to the new version, dated, and a fresh empty
`[Unreleased]` is opened above it — so the GitHub release notes are a copy of the section rather
than an archaeology exercise over the commit log.

Entries describe what changed for someone using the app. Internal refactors, build plumbing and
test-only changes belong in the commit message, not here, unless they change behaviour.

## [Unreleased]

### Changed

- Reset app settings now also resets task behavior and tab visibility, then reconciles existing reminder alarms and background jobs. Notification schedules update after preferences are saved; unchanged reminder values skip rescheduling.
- Applying a saved theme uses one settings transaction. Saving an unchanged GitHub configuration preserves its sync cursor instead of forcing extra sync work.
- Settings editors wait for saved preferences on cold start. Remote configuration returns after a successful save, blocks duplicate Save actions, and retains ordinary drafts across recreation; holiday drafts retain their date and text too.
- Settings search now includes linked server, calendar and diagnostics controls, caches normalized search text, and handles accented searches consistently. The redesigned labels are translated in all 24 supported locales.
- Calendar permission and device-lock availability refresh when returning from Android Settings.

- Settings now groups tasks and planning, personalization, data and privacy, and help by purpose. Language, voice input, dates and calendar conventions share Language & region; Tasker and device calendar access have their own Integrations page.
- Related settings use connected rounded rows inspired by the phone's Settings. Interface/text size and color intensity/tint use focused Save/Cancel editors, with drafts restored after recreation and unchanged saves skipped.
- Settings search covers the reorganized groups and their controls, keeps the query when returning, and opens the matching section or the remote sync, holiday calendar and crash-log pages directly. File restore has one home under Backup & sync.

### Added

- Each Project and List can keep a set of "Task types" (for example ITR, Tax Audit, Stat Audit, Project Report). While adding a task there, matching types appear as chips under the title as you type — all of them on an empty title — and tapping one starts the title with it, using the separator from the title hint (so "Work Type : Client Name" turns ITR into "ITR : ").

- Each Project and List can set a "Task title hint" in its editor — shown as placeholder text in the task title field while adding a task there, as a tip for how to phrase it (e.g. "Work Type : Client Name"); it disappears once typing starts and reappears when the field is cleared, and falls back to the usual shortcuts hint when none is configured.

- A per-project Date Received switch hides the field for that project's tasks and stops automatic received-date defaults; general tasks keep the field. Existing values are retained.

- Recognize common received-date typos and shorthand such as “recievd”, “rcvd dt”, “DOR:”, “ystrdy”, “lst Fri”, “biz days ago”, and “mths back”, while retaining receipt-context guards.

- Date Received on tasks defaults to the creation date, can be changed with the date picker or natural-language phrases such as “received yesterday”, “rcvd on 12 Nov”, and “got on last Friday”, and supports oldest-first sorting (unset dates appear last).
- More received-date phrases, including “receipt date”, “was received on”, “came through on”, “picked up on”, “Friday last week”, “business days ago” (Monday–Friday), and “end of last month”.

### Fixed

- Saving an unchanged title from the rename dialog no longer reinterprets existing literal words such as “PM” as task metadata.

- Preserve escaped AM/PM and other literal text when saving task titles, including whole tokens such as “\AM/PM”, “\P.M.”, and “\3:30pm”.

- Isolate received-date recognition from entity names, negated/conditional wording, clocks, and ambiguous future plans. Preserve start dates, recurrence endings, reminders, and entity references when receipt metadata is added.

- Keep received-date defaults independent between bulk task rows and refresh the creation-day default when saving after midnight. Manual date selections take priority.
- Preserve explicit future received dates and short years; resolve yearless leap days to the most recent valid date.

## [0.96.5] - 2026-11-05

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

## [0.96.2] - 2026-10-27

`versionCode 31`. Upgrades in place over 0.95.1.

### Summary
- Organize projects into collapsible groups and keep their assignments through backup, import and sync.
- Import Markdown checklists with smart parsing, editable previews, duplicate handling and batch undo.
- Track task effort with the focus timer and compare recorded time against estimates.
- Bring calendar events into planning and import calendar files as tasks.
- Upgrade both database histories safely to database 36, with consistent tracked-time handling.
- Keep demo data isolated: sync, backups and restores pause while demo mode is active.
- Get smoother task lists, improved navigation, bulk-tag editing and safer backup retention.

### Upgrade notes
- This release uses database 36 and backup format 5. Existing data upgrades automatically;
  backups from formats 1–4 remain importable.
- Update all syncing devices before continuing cloud sync. Older builds cannot read format 5.
- Make a local backup before upgrading. Do not uninstall the app or clear its data to update.

### Added
- Calendar events become tasks: share an event from a calendar app, or open an `.ics`/`.vcs`
  file, and YATA opens a new task with the event's title, start date and time, and description
  as notes, ready to edit before saving. A file with several events shows the import preview,
  where each event has a checkbox so you can untick the ones you don't want before importing.
- Markdown import offers bulk duplicate decisions, filters for selected tasks, matches and
  unresolved references, and an import summary before saving. Updates show field-level changes
  using the same merge rules as the actual write.
- Reference mappings can be remembered for later Markdown files. Deleted or archived targets
  require review; mappings remain local to the device and can be cleared or switched off.
- Markdown import previews can be edited before saving, including dates, people, tags and
  destinations. Unknown references can be mapped or explicitly created once for the whole file.
- Markdown imports flag existing task matches, with Skip, Import separately and Update existing
  choices. Updates retain existing notes, nested subtasks, completion and task history.
- Undo an entire Markdown import batch, including changes to existing tasks. New tasks move to
  Trash, while undoing updates preserves fields edited after the import.
- Choose individual Markdown subtasks before importing; retained children of an excluded subtask
  move to their nearest retained ancestor.
- Selecting tasks shows a trash floating action button on Today, Upcoming, Search, and
  project/list/tag/person screens. It opens the existing bulk-delete confirmation.
- Markdown import uses the same smart-add rules as individual tasks to detect dates, times,
  recurrence, reminders, priority, flags, tags, people, projects and lists. It supports ordinary
  bullet/numbered lists, task tables, indented properties and heading defaults, with detected
  fields and unmatched references shown before import.
- Import Markdown checklists into any project or list, with a task preview and selection,
  nested subtasks, completion states, optional heading-based due dates, and preserved notes.
- The first-sync review offers Restore from remote, with confirmation before replacing local data.
- Projects can be organized into groups, the same way Tags and People already are: create a group
  from a project's editor or bulk-assign several projects to one from the Projects tab's selection
  toolbar. Groups appear as collapsible sections in the Projects tab.
- A "Support Dev" button in Settings → Help & About opens the developer's Buy Me a Coffee page.
- Snoozing or rescheduling tasks can be undone: an Undo snackbar puts back the previous date,
  time and postponement count, while keeping any other edits made in the meantime.
- Snooze and reschedule choices show the exact date and time they'll move a task to, including
  which day "Next business day" lands on after weekends and holidays.
- Bulk reschedule can keep each task's own time, so only the date moves.
- The repeat editor previews the next three dates a rule produces, or says when the series ends.
- Task templates: save any task as a template from its menu (dates are left out), then start a new
  task from it in the command palette, with its subtasks, notes, tags and list or project filled in.
- Overdue tasks can be moved to today in one go: tap the Overdue count on Today, then Move to
  today. Each task keeps its own time, and the move can be undone.
- Recurring tasks show a completion heatmap on their detail screen, one square per day.
- Reply to the daily agenda notification to add a task without opening the app. The text is
  understood the same way as in Quick Add, so dates, #projects and tags work.
- Focus timer: start a timer from a task's detail screen, or from the play button on Today's rows
  for tasks with an estimate, to log the time you actually spend on it,
  shown against the task's estimate. Analytics compares tracked time with estimates for the tasks
  you finish. While it runs, a notification shows the elapsed time and can stop it, even after the
  phone restarts. The tracked total can be edited by hand, to fix a forgotten timer or add time
  spent away from it. The timer is only offered on your own tasks, not ones delegated to someone
  else, and Analytics leaves delegated tasks out of the tracked-vs-estimated comparison.
- Device calendar events can be shown in Upcoming and Next 10 days, above each day's tasks
  (Settings → Navigation & features). It's read-only and off until you allow calendar access, and
  tapping an event opens it in your calendar app. Days with events get hollow dots in the event's
  colour in Upcoming's month grid and week strip, next to the filled task dots.

### Fixed
- Demo mode pauses manual, startup, scheduled and debounced sync, backups and restore operations.
  Switching demo mode waits for active transfers to finish, preventing a transfer from mixing real
  and sample data. The demo-mode switch is device-local and no longer travels in backups or sync.
- Empty project groups remain visible as collapsible sections. Importing an older backup that
  lacks project-group fields preserves existing assignments instead of silently clearing them.
- Syncing an older snapshot that lacks project-group fields retains known groups and membership
  while still accepting its other edits, and republishes the preserved metadata to the cloud.
- Existing installations from both database histories now upgrade to one unified database while
  retaining projects, groups, tracked time, subtasks, comments, tags and assignees.
- GitHub sync treats absent, null and zero tracked time consistently, preventing repeated
  local-verification failures after import or restore.
- Project groups and project membership now survive JSON backup, import and cloud sync.
- Database downgrades fail safely instead of resetting local data.
- The new-task editor's Organize label is now translated in all supported languages.
- Returning from a project or other detail screen preserves the selected main tab instead of
  resetting it to the configured startup tab.
- Numeric tracked-time values from cloud snapshots now survive Android import, database storage,
  and export, fixing the repeated `trackedMinutes` verification failure after a fresh sync.
- GitHub sync accepts an absent tracked-time value and an explicit null as equivalent, fixing
  repeated local-verification failures. Identical local and remote snapshots can establish their
  sync baseline without repeatedly asking to review the first sync.
- "Tonight" can no longer be picked once tonight's snooze time has passed, which used to leave
  the task already overdue.
- Editing a task's repeat rule from its detail screen now starts from the task's due date rather
  than today.
- Restoring or syncing a backup with more than about 1,000 tasks no longer fails on Android 11
  and older, which cap how many items a single database lookup can name.
- Archived tasks no longer start sending reminders again after the phone restarts.
- On-device backups now keep a copy from each of the last seven days, plus the three most recent.
  Before, they kept only the last five, and since a backup runs shortly after every edit, a few edits
  could push out every copy from before a mistake. A backup is also skipped when nothing has changed
  since the last one, and backup files are about a third smaller.

### Changed
- Bundled demo data now includes project groups, project sections, effort estimates and tracked
  time, follow-up and deferred tasks, nested checklists, recurring completion history, and archive
  and Trash examples. Demo repository reads now expose the corresponding histories and groups.
- Backups use format 5 for project groups. Older backups remain importable; devices must update
  before syncing snapshots written by this version.
- Bulk tagging uses compact Material 3 filter chips with soft tag-color tints, color dots and
  check/dash indicators, plus a segmented Add/Remove control and a lighter sheet layout.
- Bulk tagging stages multiple additions, removals and new tags until Apply. Tags and task
  changes save in one transaction; cancelling discards the draft and failures allow retry.
- Markdown import uses Material 3 section cards, dropdown fields, a collapsing app bar and a
  persistent import action. Task cards have clearer selection outlines, inline edit actions,
  metadata chips and accessible full-row duplicate choices.
- Bulk tag pickers show individual chips in each tag's saved color, with contrasting text and
  selection indicators. Colors remain visible for tags already applied to all selected tasks.
- Bulk tag selection shows whether each tag is present on all, some or none of the selected
  tasks, and offers Add and Remove modes. Project-wide tags remain inherited.
- Large Markdown import previews reuse entity matches and heading metadata, and the bulk tag
  picker avoids re-sorting tags on every search keystroke.
- The bulk task tag picker now has search, a scrollable two-column tag grid, and inline tag
  creation that applies the new tag to the selected tasks. Matching names reuse existing tags.
- Markdown import shows explicit Select all and Select none buttons, with highlighted selections
  and a clear reminder that only selected main tasks and their subtasks will be added.
- The floating navigation bar uses icons only, with accessible tab names retained.
- Project groups now appear as collapsible sections in the Projects tab, with a separate Ungrouped
  section and drag reordering within each group.
- Saving, completing or deleting a task no longer stalls the UI on disk writes, and large task
  lists stay smoother after each change: task data is now prepared off the main thread, the app
  no longer loads everything twice at launch, and changing one setting no longer makes every
  screen recompute.
- Typing in the new-task box is noticeably lighter: smart-add recognition does about an eighth of
  the work it used to on each keystroke.
- Snooze, bulk edits and duplicate act on just the selected tasks instead of reloading the whole
  task list first, and restoring or syncing a large backup runs far fewer database lookups.
- Today's Completed section, and the Today widget, now list only tasks completed today. Tasks
  finished on earlier days no longer pile up there; they're still in their project or list, in
  Search, and in Analytics.
- Home-screen widgets, the daily agenda and overdue notifications no longer read your whole
  completed-task history to work out today's tasks. Restoring, archiving or permanently deleting
  many tasks at once, and syncs that remove tasks, now apply in one step instead of task by task.
- The Clear action on a filter banner (shown after tapping an Overdue, High priority or Due today
  count) has a full-size touch target and is easier to hit.
- Optimized dependencies and resources reduce the app download size, and PDF exports finish sooner.
  Exported PDFs no longer fill in the title, author and keyword fields of the document's properties.
- The "Floating bottom nav" appearance option now shows a centered floating capsule bar instead of
  a bordered variant of the full-width one.
- Scheduled background backups now skip entirely when nothing has changed since the last one, so
  every enabled destination isn't re-written with a byte-identical copy on every periodic tick.

## [0.95.1] - 2026-09-14

`versionCode 28`. Upgrades in place over 0.95.

### Fixed
- Welcome tour and setup copy is now translated in every supported app language instead of falling
  back to English.

## [0.95] - 2026-09-07

`versionCode 27`. Upgrades in place over 0.94.5.

### Fixed
- Welcome tour Skip now sits above the bottom action instead of near the status bar, and back
  navigation pop transitions now use a shorter duration so returning to the previous screen feels
  more immediate.

### Changed
- Welcome tour is shorter and less dense, with setup details folded into the selected preset card
  and onboarding copy moved into translatable resources.
- New Project, Person, Tag, and List editors are cleaner and more Material 3 aligned: secondary
  choices now sit behind compact expandable rows with previews instead of filling each sheet all at
  once.

## [0.94.5] - 2026-09-01

`versionCode 26`. Upgrades in place over 0.94.4.

### Changed
- New tasks created manually, from bulk paste, from voice entry, from the Quick Add widget, or from
  Tasker now capitalize the first letter of the task sentence while preserving the rest of the
  title as typed.
- Task cards are calmer: countdowns use a subtler, more readable chip treatment; redundant
  "Due today" badges are hidden on Today and Upcoming's Today section; always-visible add-comment
  and edit-title actions were removed from the card surface; and empty entity progress rings and
  unstarred row stars are quieter.
- New Task's metadata chips are grouped under Schedule and Organize headings, with assignees and
  tags kept on their own labeled lines for easier scanning.
- Task Detail now uses the same subtle countdown treatment as task cards, de-emphasizes default
  values such as "None" and "Does not repeat", and places Tags above Estimate.

### Fixed
- GitHub sync/recovery is more defensive around remote state, local recovery, and rollback paths,
  and remote-backup setup now requires a passphrase before it can be saved.
- PIN-only app lock settings no longer expose password/biometric options that do not apply to that
  mode, and lock-screen launch behavior is hardened around app start and resume.

## [0.94.4] - 2026-08-30

`versionCode 25`. Upgrades in place over 0.94.2.

### Added
- An info button beside the New Task headline opens a "Typing shortcuts" reference listing every
  symbol the title field understands — `#` tag, `@` person, `+` project, `=` list, `!1`/`!2`/`!3`
  priority and the backslash escape — plus a note that dates, times and repeats need no symbol
  at all. Task detail carries the same button beside its flag icon, since its title field takes
  the same syntax. Only four of these were named anywhere before, in the title field's hint,
  and the escape was named nowhere.
- The multiselect toolbar (Today, Upcoming, Search, and Project/List/Tag/Person detail) now has
  Flag and Set priority bulk actions alongside the existing complete/tag/assign/move/reschedule/
  duplicate/delete — flag applies immediately to every selected task, priority opens a picker.
- Monthly recurrence can now repeat on a weekday position ("2nd Tuesday", "last Friday") instead
  of only a fixed day-of-month, for meetings and bills that don't land on the same date every
  month. Set from the same Repeat sheet as a Date/Weekday toggle; carried through backups, GitHub
  sync, and shared task links.
- Added a "Quiet hours" toggle (Settings → Notifications, off by default). When on, a task
  reminder that would otherwise fire inside the configured window (e.g. 22:00-07:00) waits until
  the window ends instead; the daily overdue-escalation digest skips its run entirely if it lands
  inside the window, since its next check-in is a day away rather than a few hours.
- Task cards and the task detail screen now show a live countdown ("in 2h 15m", "Overdue by 1d")
  for any task with a due date set, ticking each minute rather than freezing at whatever was true
  when the row first appeared. A task with a time counts down to the minute; one without counts
  whole days, since an untimed task has no hour attached to it. On a task card the countdown is
  carried by the existing Overdue badge rather than sitting beside it as a second copy of the same
  word. Controlled by a "Due date countdown" toggle in Settings → Task Defaults, on by default.
- In the new-task title field, Tab now accepts the top-ranked `#`/`@`/`+`/`=` mention suggestion
  without leaving the keyboard to tap the dropdown row.
- The Quick Add widget's popup now has the same `#`/`@`/`+`/`=` mention autocomplete as New Task
  and Task Detail — tag/person/project/list can be picked from a dropdown while typing instead of
  relying on the name matching blind on submit, including creating a new tag/person inline.

### Changed
- Bulk paste now reads lines more reliably: it splits on every line terminator (a spreadsheet or
  rich-text paste separated by carriage returns or Unicode line separators used to arrive as one
  very long single task), and strips leading list markers — "1.", "2)", "*", bullets — when most
  lines carry one, so a roster copied out of a numbered list no longer keeps the numbering in
  every title. Previously "-" was stripped but "1.", "*" and bullets were not, so the same paste
  came out differently depending on the source. A line whose only numeral is content ("1.
  Introduction" among unnumbered lines), an initial ("P A Francis") and a decimal ("1.5x review")
  are all left alone.
- The bulk preview now says when the parsed dates differ between lines instead of hiding the date
  chip. A paste meant to share one date is exactly where an extra date means a line was misread —
  a person named "Sunday" or "May" whose name got taken for a day — and showing nothing removed
  the only clue.

- Project, list, tag and person names are now treated as case-insensitive when creating or
  renaming one, matching how every lookup in the app already compared them. Previously two
  projects or lists could both be created as "Work" and "work" — indistinguishable to natural
  language parsing, the `#`/`@`/`+`/`=` autocomplete, shared-link import and the Tasker plugin,
  all of which match without regard to case, so whichever was found first won and the other
  became unreachable by name. Tags and people already blocked this when creating, but greyed the
  button out with no explanation, and allowed it outright when renaming; both now say why.

- Pasting multiple lines into New Task (which creates one task per line, each parsed on its own)
  now previews what the whole paste will apply — the shared due date, and every `#tag`, `+project`,
  `=list` and `@person` it found — instead of only reporting how many lines it counted. A name that
  matches nothing existing is flagged rather than silently dropped, with a "Create missing items"
  button that makes the tags and projects in one go. Mixed-case references to one name
  (`#ITR` and `#itr` in the same paste) count as a single missing entity rather than creating a
  duplicate for each spelling, and a paste beyond 500 lines is capped with a visible warning
  instead of blocking the app while it parses and inserts.
- New Task's and Task Detail's smart-add preview chip for a `+project`/`=list` (and now `#tag`/
  `@person`) mention shows the entity it actually matched instead of the raw typed text, and
  renders in an error tint when nothing matched — previously a typo and a successful match
  rendered an identical chip, with no way to tell a silent no-op from a real attach.
- Mention autocomplete (`#`/`@`/`+`/`=`) now ranks exact and prefix matches ahead of plain
  substring matches instead of sorting purely alphabetically, so a strong match while still typing
  is less likely to be pushed out of the 5-row list by an unrelated earlier match.
- New Task's natural-language project/list matching now excludes archived projects/lists, matching
  the behavior the `+`/`=` mention autocomplete and quick-add's own resolver already had.

### Fixed
- Typing a name or email on the welcome tour's profile step no longer moves the cursor back a
  character on each keystroke, dropping and reordering letters as you type. Those two fields
  were bound directly to the saved preference they write to, so every character made a round
  trip through storage and the field was briefly re-rendered with the previous text.
- The backslash escape, which keeps the next word out of the parser (`\tomorrow` stays in the
  title instead of setting a due date), now also covers the `#`/`@`/`+`/`=` mention triggers:
  `\#urgent`, `\@Sam`, `\+Acme` and `\=Inbox` stay literal. Previously the escape only matched a
  word character, so escaping a mention did nothing at all — the tag, person, project or list
  was still attached and the orphaned backslash was left sitting in the title. Escaping is
  also Unicode-aware now, so a non-Latin name is protected in full rather than one letter
  deep, and it is documented under Help > Quick Add, where nothing previously mentioned it.
- Typing `project <name>`/`list <name>`/`assign to <name>` immediately followed by a date word
  from a language the entity parser's own keyword list didn't cover (e.g. German "morgen") made
  the project/list/assignee vanish from detection entirely rather than just mis-capturing it — the
  date word was still recognized and claimed correctly, but the entity's capture had no boundary
  keyword to stop at, ran into that claim, and was discarded outright. It now truncates to the
  claim instead of giving up.
- On devices whose locale writes the AM/PM marker in lowercase (en-IN among others), roughly half
  of all stored task times could not be read back: times are written by two paths that disagree on
  case ("3:00 pm" from the time picker, "3:00 PM" from natural-language parsing) and the parser was
  case-sensitive. Nothing looked wrong, because times are displayed by echoing the stored text
  verbatim — but everything that needed the actual parsed value, such as the reminder-offset
  checks that decide whether a reminder is still in the future, silently took its "no time set"
  branch. Times are now parsed case-insensitively, with a fallback that also accepts the canonical
  English form so a time written on one device survives being restored or shared onto another.

## [0.94.2] - 2026-08-23

`versionCode 23`. Upgrades in place over 0.94.

### Added
- Added a "Postponement warning threshold" slider (1–10) in Settings → Task Defaults for controlling
  how many times a task can be postponed before showing a warning snackbar. The configured value
  applies to normal-priority tasks; medium priority tasks warn 2 postponements earlier, and high
  priority tasks warn 4 earlier (with high priority reduced to 0 when medium is 1).
- Added a "Strict certificate verification" toggle for FTPS backups (Remote sync → FTP), for
  servers with a certificate whose name matches the configured host — off by default so an existing
  self-signed/mismatched-certificate setup keeps working exactly as it did before.
- Task content and the app's screens are now hidden from the recents/Overview thumbnail and blocked
  from screenshots whenever app lock is enabled — previously the PIN/biometric gate protected
  nothing once you left the app, since the same content sat visible in Overview.
- Added a "Holidays" screen, reached from Settings → Task Defaults, combining weekend-day
  configuration (which weekdays count as a weekend, defaulting to Saturday/Sunday) with a
  tap-a-date calendar for custom holidays. Tap a date to add or edit a holiday (name + a "Repeats
  every year" toggle for fixed-date ones like Independence Day, so they never need re-adding)
  instead of typing an ISO date; marked days show a dot, recurring ones a distinct color.
  Rescheduling a task onto either a configured weekend day or a holiday shows a warning naming it;
  turning off every weekend day disables that half of the warning. No holiday data is bundled or
  fetched — add the dates yourself, and re-add movable ones (Diwali, Easter) each year since
  they're left non-recurring. The list below the calendar is split into "Yearly" and "One-time"
  sections rather than one wrapped row of chips — a recurring holiday's stored date is just an
  arbitrary anchor year, so its section shows month and day only, while one-time entries show the
  real date since the year is the point there.
- The due-date calendar (New Task and task detail) now greys out weekend/holiday days — still
  tappable — and warns immediately with a titled, icon-led confirm dialog ("Non-working day" / "Use
  it anyway?") the moment you tap one, instead of only after saving via a snackbar. Start date,
  follow-up, and recurrence-end pickers are unchanged.
- The "Next weekday" quick-snooze preset (task detail, Today swipe actions) is now genuinely "Next
  business day" — it already skipped Saturday/Sunday, but hardcoded, ignoring your configured
  weekend days; it now also skips your custom holidays, recurring and one-off alike. Renamed to
  "Next business day" to match, in every locale that hadn't already translated "weekday" as
  "working day" on its own.
- Added an "Observe non-working days" toggle (Settings → Task Defaults → Holidays, off by
  default). When on, a recurring task whose due date lands on a weekend or holiday is treated as
  due the previous working day everywhere the app decides if it's due or overdue — Today's list,
  overdue badges and counts on task rows and every project/list/tag/person detail screen, Search's
  Overdue/Due Today/Focus/Morning Review/At Risk filters, Analytics (including the per-person/tag
  breakdowns, aging report, and capacity forecast), the People/Staff analytics screens, the daily
  agenda digest, the overdue escalation notification, and the Team Overdue/Upcoming/Progress
  home-screen widgets — without changing the task's actual stored due date anywhere. A one-off
  (non-recurring) task is never shifted, even with the setting on.

### Changed
- Tasker integration (Settings → Data Management) is now off by default rather than on. Any app on
  the device can trigger the plugin's "Create Task" action with no permission check — that's how
  the Tasker/Locale plugin API works everywhere, not specific to Yata — so this now requires an
  explicit, informed opt-in instead of being exposed to every install by default.
- Duplicating a task now automatically appends "Duplicate" to the cloned task's title and immediately
  opens the new task in the task edit screen.
- Smoothed the Today FAB stack: the voice-capture and "new" buttons now scale and fade in step
  with each other instead of fade finishing while the pop was still settling, and the button's
  label no longer visibly fights its own width change when switching tabs.
- A number of smaller in-app transitions (task flag icon, section task counts, stepper values,
  voice overlay chip, sync history and task detail expand/collapse) now animate consistently with
  the rest of the app and respect Reduce Motion, instead of using Compose's untouched defaults.
- On task detail, the "Add a comment" field now sits below the existing comments instead of above
  them, so newest comments appear next to where you're typing.
- Every three-dot/overflow menu across the app (task rows, task/project/list/tag/person detail,
  sort menus, Settings pickers) now shares one rounded, shadow-lifted menu style with rounded
  individual items, instead of the sharp-cornered flat default.
- Comment cards are more compact — the delete control is now a small tonal circle centred against
  the comment text, removing the empty space that the oversized touch target left below each card.
- The app starts faster. Cryptography support needed only by SFTP backup was being loaded on the
  main thread at every launch, whether or not SFTP was ever configured; it is now loaded on the
  first SFTP connection instead. The same change also hands encryption of backups back to the
  device's hardware-accelerated implementation, so encrypted backup and restore are quicker.

### Fixed
- A recurring task's "repeats weekly on..." summary (task detail, new task sheet, recurring task
  list, archive, task rows) now says "on weekends"/"on weekdays" based on your configured weekend
  days instead of always assuming Saturday/Sunday.
- A device restored from an Android backup (or a fresh reinstall that later signs back into the
  same account) could look "already synced" to a self-hosted/GitHub sync — showing no local tasks
  while its last known sync state still remembered data — and syncing in that state used to
  silently delete every task from the remote copy, with no warning and no recovery backup, since
  nothing appeared to change locally. Syncing now recognizes that shape and asks first: restore the
  remote copy onto this device, or confirm the wipe was intentional and continue anyway. The sync
  baseline and app preferences (including the app-lock PIN) are also no longer included in Android's
  automatic device backup, so a restored device reaches this new prompt instead of the old silent
  failure in the first place.
- The bottom navigation bar and the tablet/foldable navigation rail — Today, Projects, People, Tags,
  Upcoming — were hardcoded in English and never actually localized, on every screen, in every
  language, despite the translations for those exact labels already existing and being used
  correctly everywhere else in the app. They now follow the app's language like everything else.
- Fixed a batch of Spanish, French, and Portuguese strings that were left partially or fully
  untranslated — mostly settings, diagnostics, widget configuration, and recurrence text — plus
  smaller gaps in Filipino, German, Indonesian, and nine other languages (mainly a stray
  untranslated "owner/repo" placeholder in the GitHub sync screen).
- The Analytics screen's overview card (overdue/due-soon counts, workload effort line, "all
  clear"/"needs attention"/"on deck" status, and the three action chips) was showing in English
  regardless of app language — those 17 strings were never propagated to any of the 24 locales when
  the feature was added. Now translated the same as the rest of the screen.
- Custom holidays: adding a recurring holiday from a different visible year than an existing one on
  the same month-day (e.g. re-confirming "Independence Day" from a later year's calendar view) could
  create a second entry that independently matched every year, instead of updating the original —
  both would then show in the chip list and could double up the reschedule warning. A holiday label
  is also now capped at 120 characters and a malformed/corrupted stored date is dropped instead of
  crashing the calendar or silently never matching.

## [0.94] - 2026-08-18

`versionCode 22`. Upgrades in place over 0.93.1.

### Added
- Project, List, Tag, and Person detail screens' overflow menu now has a "View archived" item that
  shows that entity's archived tasks in their own section below Completed; toggles to "Hide
  archive" while shown.
- Image/PDF task exports now include a single YATA import link in the share text: tapping it adds
  the shared task(s) to Inbox, creating any missing list/project/tag names only when the
  sender chose to include them (privacy mode omits structure from the link entirely, rather than
  just hiding it). Links are compact — a single-task share now fits well under 100 characters.
  Links shared before this change keep importing correctly.
- Tags now support an optional description in the create/edit sheet, and tag image/PDF exports show
  it as subtext below the tag name.
- Task/list/project/tag/person image and PDF exports have a new "Include import link" toggle
  (on by default), for sharing a snapshot with someone who isn't expected to import it.
- Settings > About now shows a task-link diagnostic card so you can see whether Android currently
  verifies `ranjithj.in/yata/i` links for YATA and jump straight to the system link settings.
- New compressed task import links no longer spend payload space carrying sender-side people
  records that the receiver deliberately never imports or assigns.
- Task import link failures now use typed internal error reasons, so the app can show the right
  message for incomplete, oversized, unsupported, or too-large task links without fragile text
  matching.

### Changed
- Shared task links now open the app from a chat instead of arriving as text nobody can tap, and
  they carry the task's due date, start date, time, estimate and repeat rule so a shared task
  arrives with its schedule intact. Personal details deliberately stay behind: the sender's
  reminder, their section, and whether they had already completed it.
- Tapping a single-task share link now opens it in the task editor, prefilled, instead of adding
  it straight to Inbox — review or change anything before it's saved. If the sender's list,
  project, or tags don't exist yet, you're asked before anything is created. Links carrying several
  tasks now show a preview and require confirmation before the bulk import writes anything. Shared
  tasks no longer create or reassign to the sender's people — a shared task now arrives unassigned
  rather than to a stranger's contact.
- Sharing a task export now warns first when the import link is long enough that some messaging
  apps may fail to make it tappable.

### Fixed
- Inline entity autocomplete no longer pre-applies fuzzy smart-add matches while you are still
  choosing from the dropdown, so picking one `@person`, `#tag`, `+project`, or `=list` suggestion
  applies only the item you selected.
- GitHub sync no longer rejects a private repo solely because GitHub's repository metadata reports
  `push=false`; the actual upload request now decides whether the token really lacks write access,
  avoiding a false "no write access" failure on devices using fine-grained tokens.
- GitHub sync errors now include GitHub's own 403 reason and whether the failure happened while
  accessing the repo, writing objects, or updating the branch.
- GitHub sync now skips publishing a new commit when the decoded remote snapshot already matches
  the prepared canonical snapshot, avoiding duplicate no-op commits in sync history.
- GitHub sync now remembers the last metadata-free canonical snapshot hash with the last synced
  GitHub head, so a device with no local changes can skip the expensive read/merge/upload path
  after a cheap branch-head check.
- Task import links are no longer needlessly long for non-Latin languages. Links now use whichever
  of the two encodings is actually shorter for the text being shared, instead of guessing from the
  task's shape — which had made a single shared task up to twice as long in Hindi, Tamil, Telugu,
  Bengali and Malayalam. Sharing several simple tasks at once also produces a shorter, readable
  link now, and readable links can carry notes and subtasks instead of falling back to the
  encoded form. Links shared before this change keep importing correctly.
- GitHub sync could fail with "local verification failed at $/tags[0]/description is missing
  locally" against any repo with a snapshot from before tags supported descriptions — that field
  was never added to the sync format's schema-drift normalization, unlike every other nullable
  field added the same way over time.
- A shared task link clipped in transit by a messaging app's linkifier could import silently
  short (a truncated title, a dropped due date) with no indication anything was lost. The
  compressed link form already failed loudly on truncation; the shorter, human-readable form now
  carries a checksum so the same failure is caught there too, rather than importing partial data.
- New share/import and app-link diagnostic text now has fallback entries in every supported locale,
  and Vietnamese analytics trend text no longer trips Android's percent-format parser.

## [0.93.1] - 2026-08-16

`versionCode 21`. Upgrades in place over 0.93.

### Added
- Added an Inbox triage screen for open tasks missing a due date, estimate, owner, or project/list,
  with quick chips for due dates, estimates, assigning yourself, and moving tasks into a home.
- Added a Recurring Tasks screen that lists every open repeating task, shows the next due date and
  repeat summary, and opens the task detail/edit screen from a single Edit task button.

### Changed
- The hamburger menu now offers Inbox and Recurring Tasks shortcuts in place of the previous Tags
  and Upcoming rows.
- Inbox and Recurring Tasks use the same rounded summary panels, animated action chips, and list
  item motion as the rest of the app's task screens.
- Sync History now reuses the fresh GitHub restore-point list that Remote Sync just fetched when
  navigating into the full history view, avoiding a duplicate API call; tapping Refresh still
  forces a current fetch.

### Fixed
- Inbox and Recurring Tasks cards no longer show the inline rename pencil or snooze clock inherited
  from generic task rows, keeping their actions focused on triage or Edit task.

## [0.93] - 2026-08-16

`versionCode 20`. Upgrades in place over 0.92.2.

### Added
- Today now has a "Speak" voice-capture FAB above the regular "New task" FAB, matching its pill
  shape and size. Tap it to speak a task straight in — due date, time, priority, tags,
  project/list, and assignees are all recognized the same way typed quick-add understands them,
  and the task is created directly without opening the New Task sheet first.
- Remote sync → GitHub now shows the most recent sync (device, contents, when) with a "View all"
  link to a new dedicated Sync History screen — one card per snapshot, tap to expand for the
  device/task counts read from inside that snapshot, with its own Restore action. Commits not
  written by YATA still appear, marked as unattributed. Fetching starts bounded to one GitHub API
  page (100 commits) instead of walking the whole history for what's meant to be a quick, recent
  view, with a "Load more" row for anyone who's synced past that.
- Snapshots are now labelled with your device's name from Android's Settings (About phone → Device
  name) instead of just its model, so two of the same handset are tellable apart in the sync
  activity feed. Rename the device there and future snapshots follow; ones already pushed keep the
  name they were pushed with, and still count as this device.
- Search now recognizes tags, people, project/list, priority, and flag mentions in the typed query
  the same way quick-add does (e.g. "tagged urgent assigned to me" narrows to tasks with the
  "urgent" tag assigned to you), shown as dismissible chips alongside the existing smart filters.
  Date/time phrases ("next week") aren't part of this yet — see the code comment on why that's a
  separate piece of work.

### Fixed
- Backup/export files now stamp the same device label (Settings device name, when set) as GitHub
  sync commit messages. The two had drifted onto separate code paths, so a device's own snapshot
  payload could carry its bare model name while the commit publishing it carried the name from
  Settings.
- New Task: an explicit due date is no longer silently overwritten by the project's default due
  date when both are mentioned in the same typed title (e.g. "call plumber +renovation tomorrow").
  Picking a project used to always apply its due date a moment after quick-add applied the typed
  one, clobbering it.
- Quick-add title cleanup no longer leaves stray connector words ("to", "from", "at", "in", "on",
  "by", "for") behind once the text they were connecting has been recognized and removed — either
  stranded between two recognized mentions ("renew license #paperwork to @Jane" now cleans up to
  "renew license") or immediately before one that doesn't need a leading word of its own to
  trigger ("buy milk to @Jane" now cleans up to "buy milk"). Also fixed a related bug where a
  multi-word project/list/assignee name being typed right before a bare "to"/"from" absorbed that
  word into the extracted name itself (captured "Work to" instead of "Work").

### Changed
- Trash retention and Auto-archive (Settings → Data Management → Task Lifecycle) are now sliders
  with more options (1/3/7/14/30/60/90/180 days, plus Forever for Trash and Off for Auto-archive)
  instead of a 4-option dropdown.
- Today's "Speak" FAB is now a fully-rounded chip shape instead of matching the "New task" FAB's
  rounded-rectangle shape, so the two read as primary/secondary rather than a mismatched pairing.
  Size stays matched between the two.
- Settings' "Delete all data" confirmation dialog's Cancel button is now a filled chip instead of a
  plain text button.
- Settings → "Sound & Feedback" is now "Voice Input and Sound", and Voice input language moved
  there (from Task Defaults); Undo window, Swipe actions, and Confetti moved the other way, into
  Task Defaults.
- Settings → Data Management: "Backup to File"/"Restore from File" moved to Backup & Sync (next to
  the automatic Local Backup card); "Show welcome tour" moved to Help & About; Tasker integration
  moved out of Navigation & Features into its own card. The remaining Data Management rows are now
  grouped into Import & Export, Task Lifecycle, and a Danger Zone card for delete-all-data.
- Reordered Help & About's About section: GitHub/Share/Website links now above "Other apps by dev".
- Restyled the "Other apps by dev" card with accent-tinted icon badges per app and a bordered surface.
- GitHub sync now refuses to connect to, or publish onto, a **public** repository - it only syncs to
  private repos, checked both when connecting and on every sync.
- The GitHub API base URL field now requires `https://` and a valid host, whether typed directly or
  brought in via a GitHub config import.
- A cancelled GitHub sync no longer blocks on the network round trip - only the final local-write
  step stays uninterruptible, so cancelling (or the app closing) during a slow/unreachable sync no
  longer hangs.
- GitHub sync error messages are more specific: rate-limited (429) requests now back off and retry
  instead of failing outright, a wrong backup passphrase reports itself instead of looking like a
  damaged snapshot, and an oversized snapshot is rejected with a clear size before upload instead of
  failing partway through.
- Today, Projects, People, Tags, and Upcoming now show a loading skeleton instead of briefly
  flashing their empty state ("No tasks yet", etc.) on cold start, before the database's first
  query result arrives.
- Motion mode (Settings → Appearance → Reduced/Off) now actually stops decorative looping
  animations — the shimmer skeleton, empty-state icon pulse, sync-progress wave, and voice capture's
  pulses/waveform previously kept animating regardless of the setting. The system-wide "Animator
  duration scale" (Developer Options → Animation off) now has the same effect app-wide, not just on
  the completion confetti.
- Back-swiping out of the app on Android 14+ now shows the predictive-back preview instead of it
  being suppressed.
- Larger tap targets (48dp minimum) on several small icon buttons that were smaller than Android's
  accessibility minimum: a task row's comment/rename/snooze icons, the profile avatar button, the
  GitHub token help icon, and Search's save-filter icon.
- Archived and unarchived tasks, and people list rows, now animate in and out like the rest of the
  app's lists instead of appearing/disappearing abruptly.
- Fixed the Task Detail and New Task sheet's expand/collapse animations ignoring the Motion mode
  setting.
- Deleting a list now offers "List only" (keep its tasks, unlinked) or "List + tasks", matching the
  choice Project delete has always had.
- Deleting a project or list no longer permanently destroys its tasks outright - they're soft-deleted
  into Trash like any other task delete, recoverable until Trash's retention period clears them.
- Archive now supports multiselect (long-press a task) with a bulk unarchive action, and its
  unarchive-undo snackbar matches the rest of the app's undo behaviour (respects your configured
  undo window instead of a fixed 10 seconds).
- Trash now supports multiselect (long-press a task) with bulk restore and bulk delete-forever
  actions. Its "Deleted today/yesterday/on <date> · N days left" labels are now localized instead of
  always showing in English regardless of language setting.
- Various previously English-only snackbar messages (task deleted/completed/reopened, including the
  bulk-action counts) are now localized in all supported languages.
- Task row density's Compact/Comfortable/Spacious labels (Settings → Appearance) are now localized
  instead of always showing in English.
- The Welcome tour's "Make it yours" profile step (Next/Get Started buttons, title, description,
  email hint, "Or pick an icon") was missing translations in all 24 non-English locales since it was
  added - it now has them.

### Fixed
- Voice capture now caps how long a session can stay open (5 minutes) and how much transcript it
  accumulates, instead of restarting indefinitely on a dropped/forgotten overlay.
- Quick add's smart date/time parsing now reads uppercase "PM" correctly ("3PM" was silently read as
  3 AM - Android's autocapitalize makes this common). Also fixed: "2 weeks from today" (only "from
  now" worked), "a partir de ahora/hoy" for Spanish relative dates, and month-unit words ("mes"/"mês")
  in "N months from now" phrases, which were unreachable due to a copy-paste slip.
- Fixed a freeze in quick add's smart parsing: text containing multiple "starts"/"begins"/"from"/etc
  phrases with nothing recognizable after some of them (e.g. a shared sports schedule or repeated
  calendar text) could take tens of seconds to minutes to parse, on the main thread, including
  before the widget's quick-add dialog even finished opening for shared text. Also added a general
  length cap on smart parsing - text far longer than a task title was ever meant to hold now skips
  the pattern-matching pass entirely instead of costing time proportional to its length.
- Voice task capture no longer looks like it abruptly stops listening every few seconds. It was
  already auto-restarting itself in the background after each recognized phrase so a thinking
  pause never lost anything, but the waveform and "Listening..." indicator went flat during that
  restart, reading as the mic cutting out - they now stay active through it. Each restart also
  plays the system's own start-listening tone, so the silence-before-restart pause is now several
  seconds longer, keeping that tone rare instead of firing every few seconds of normal pausing.

## [0.92.2] - 2026-08-13

`versionCode 19`. Upgrades in place over 0.92.1.

### Added

- **Redesigned "Share task as image".** The image export from a task's Share sheet is now a
  portrait card sized for chat-app previews (WhatsApp/Telegram/Instagram) instead of the old wide
  report layout: brand header, title, status/priority pills, a due-date + list strip, assignees
  shown with their real avatars alongside tags in an equal-billing two-column block, then optional
  notes and up to 3 recent comments, and a footer crediting who shared it and when. Defaults to
  the app's current light/dark theme, with a Dark theme toggle in the export sheet to override it
  per-export (remembered for next time once changed) — handy for sharing a light card outside a
  dark app, or vice versa. Exports as a JPEG; PDF export is unchanged. New strings translated
  across all 24 locales.
- **15 more locales translated.** German, Spanish, French, Italian, Portuguese, Dutch, Swedish,
  Romanian, Turkish, Vietnamese, Indonesian, Czech, Polish, Hindi and Bengali now have translations
  for GitHub config transfer, Share YATA, Staff Analytics, task defaults, the subtask-completion
  setting, and start-date custom days — strings that had silently been falling back to English
  since those features shipped.
- **All remaining locale gaps closed.** Gujarati, Kannada, Malayalam, Marathi, Punjabi, Swahili,
  Tamil, Telugu and Tagalog were missing the same 74 keys as above (they'd fallen behind since
  before the previous translation pass), plus every locale — including the 15 just caught up —
  was still missing the "Use latest GitHub snapshot" recovery strings added this session. All 24
  locales now have zero missing keys, verified against the English source.

### Fixed

- **The Today badge and home-screen widgets could show yesterday's counts after midnight** if the
  app stayed backgrounded (badge) or no task was written overnight (widgets). Widgets now also
  refresh once a day on their own.
- **Search could find a task in one bucket (live/Archived/Trash) but miss its otherwise-identical
  match in another** — Archived and Trash used a different, looser match than live tasks did
  (which also couldn't match a tag a task only had by inheriting it from its project). All three
  now search the same way.

### Added

- **Tag grouping on Android now matches the grouped web workflow.** Selected tags can be moved into
  an existing or newly-created group from the Tags tab, and grouped tag rows use localized task
  counts and delete confirmations.

- **Other apps, GitHub link, and Share on the About screen.** Settings → Help & About now lists
  the developer's other apps (yaja, Assetrack, Ultra) linking to their Play Store pages and a link
  to the YATA GitHub repo.
- **Dedicated Share screen.** The About screen's Share button now opens a Share YATA screen instead
  of firing the share sheet directly — a promo image preview (toggle it off to fall back to
  text-only), an editable pitch message, and a read-only link that's appended automatically, before
  sending.
- **Person performance analytics.** Each person detail screen now has a Performance button opening
  an in-depth staff dashboard with open/overdue load, completions for the selected period,
  on-time rate, turnaround, planned effort, completion trend, project/list/tag breakdowns, and a
  tappable overdue-task list.
- **GitHub sync foundation.** Remote sync can now be configured for a private GitHub repository
  using a pasted token and `owner/repo`, with restore history backed by commits instead of
  rotated server files. GitHub sync uses fast-forward-only ref updates, verifies git blob hashes
  on read/write, stores the token in encrypted preferences, keeps GitHub settings device-local,
  and hides SFTP/FTP-only lock and retention controls when GitHub is selected.
- **GitHub sync recovery guidance.** A first sync that would merge existing device data with an
  existing repo snapshot now shows a summary and asks for confirmation before applying anything.
  If GitHub history is rewritten or the branch points at a damaged snapshot, sync stops before
  changing local data and points the user toward restore/reconnect recovery.
- **GitHub token expiry awareness.** When GitHub reports an expiry for the token, Settings stores
  it, shows it in the GitHub sync dialog, and warns when it is expired or close to expiry.
- **GitHub sync diagnostics.** The sync progress pill now uses GitHub-specific labels, resolved
  conflicts are reported in operation history, and successful GitHub sync history includes the
  short head commit plus token-expiry detail when available.
- **GitHub PAT help.** The GitHub sync dialog has an info button with short steps for creating a
  fine-grained personal access token with Contents read/write access.
- Scheduled backup no longer repeatedly retries permanent GitHub sync setup failures such as an
  expired token, missing repo access, or a detected history rewrite; those failures are recorded
  for the user to fix, while transient GitHub conflicts/network errors still retry.
- **Analytics numbers are now tappable, and take you to the tasks behind them.** Project, person,
  tag and list rows open that entity; the per-assignee and workload rows open the person; the
  overdue count, overdue-aging rows, the high-priority row, the "open, no date" figure and the
  overdue callout all open a filtered search. Rows with no exact destination stay as they were,
  rather than landing you on an almost-right list.
- **The daily chart now shows tasks created alongside tasks completed**, with a "4 more finished
  than created" summary underneath — a run of completed tasks means something different depending
  on how much new work arrived in the same days. The created series only appears once there are
  tasks recorded with a creation date, so an older database shows the original completed-only
  chart instead of a misleading row of zeroes.
- **The overdue count and on-time rate now show which way they're moving**, as a coloured arrow
  against where they stood one period ago — "9 overdue" reads differently when it's down from 15
  than when it's up from 2. Shown only when the figure actually moved, and not on All Time, which
  has no previous period to compare against.
- **Analytics now calls out what changed, not just what is.** New callouts fire when overdue rises
  or falls sharply, when the on-time rate shifts by 10 points or more, and when tasks are being
  taken on faster than they're finished. Each has a materiality threshold, so an ordinary week's
  drift doesn't produce a banner — the section stays worth reading.
- **A Planned Effort section on Analytics**, using the time estimates on your tasks: how much work
  is still open, how much of it is due in the next seven days, and how much is already late, in
  hours rather than task counts. It says how many open tasks it couldn't see, so a total isn't
  mistaken for the whole picture, and the section is hidden entirely when nothing open carries an
  estimate rather than claiming "0h".
- **Analytics names the weekday your work actually gets finished on**, when one clearly leads.
  Needs a fortnight's worth of completions behind it before it will say so.
- The on-time rate now states how many finished tasks it was measured from — the same percentage
  means very different things over four tasks and over four hundred, and tasks completed before
  the app recorded completion times are excluded from it with no other way to tell.

### Fixed

- Tag group assignments now persist through repository-level Room transactions, so creating a
  group and assigning one or more tags cannot split into separate partial writes.
- Typing a new group name in the tag editor and pressing the sheet's main Save/Create button now
  creates and applies that group; you no longer have to tap the small inline checkmark first.
- Creating a tag group from the tag editor now saves before the tag references it, so existing
  groups appear reliably and newly-created groups are not lost when saving immediately.

- The build number in Settings → Help & About now updates on every build again. Configuration
  cache had been freezing the timestamp at whatever it was when the cache entry was first stored,
  so every subsequent build showed the same stale minute; it's now generated fresh at build-execution
  time instead of at Gradle configuration time.
- The "days clean" (zero-overdue) streak no longer sits at 0 forever for anyone whose database
  predates the completion-timestamp column. A task completed before that column existed carries no
  timestamp, and was being counted as still-overdue on every past day; it now counts as finished,
  which is what it is.

### Changed

- Tap and press feedback across the app is bouncier — buttons, checkmarks and other pressable
  elements squish more and spring back with more energy.
- Person-specific analytics moved out of the global Analytics screen so team performance review
  happens from each staff member's own page.
- Remote sync now shows `....` instead of a row of bullet dots as the placeholder for a password,
  key passphrase, backup passphrase, or GitHub token that's already saved.
- **Remote sync configuration is now its own screen** instead of a scrolling `AlertDialog`. Opening
  "Configure server" from Settings → Backup & Sync navigates to a dedicated Remote sync screen with
  the provider picker, credentials, and test/connect action; the checkmark in its top bar saves,
  and the back button discards unsaved changes, same as before. The GitHub/SFTP/FTP provider picker
  is now a horizontal row instead of a stacked list.
- "Configure server" is reachable even when Cloud sync is off, so turning it on doesn't require
  re-entering credentials. Compare/Restore/Clear sync lock stay gated behind the toggle, same as
  before — turning Cloud sync off pauses those too, not just scheduled backups.
- Remote sync's text fields switched from outlined to the app's filled/tonal Expressive style
  (same look as every other input in the app), instead of the default M3 outline treatment.
- The GitHub/SFTP/FTP provider picker is now a compact sliding-pill segmented control (same style
  as the Password/Private-key choice below it) instead of three oversized icon cards.
- **Backup encryption passphrase moved out of the FTP-only credentials section into its own group
  shown for every provider.** It encrypts the backup file the same way regardless of transport, but
  the field previously only appeared when FTP was selected — GitHub and SFTP had no way to set it
  from this screen at all, even though both use it too.
- **Fixed:** the FTP/SFTP password, SFTP key-passphrase, and backup encryption passphrase fields
  were still reading as empty at rest, same root cause as the GitHub token fix -- `TextField`'s
  placeholder only renders while focused. They now pre-fill with `....` the same way the GitHub
  token field already did, so a saved secret is visibly there without needing to tap in, on top of
  the "saved -- leave blank to keep it" supporting text added earlier.
- Settings → Backup & Sync's "Self-hosted server" section is now labeled "Cloud sync" — the old
  name predates the GitHub provider and no longer fit once GitHub joined SFTP/FTP as an option.
- **Remote sync screen now animates provider switches and status banners** using the app's existing
  Expressive motion tokens (respects Settings → Motion, same as everywhere else): the header and the
  provider-specific fields crossfade/rise when you switch GitHub/SFTP/FTP, and the TLS warning,
  host-key trust prompt, and test-connection result banner expand/fade in and out instead of
  popping.
- The GitHub header, "Repository access" card, and "Connect GitHub" button now use the actual
  GitHub mark instead of a generic `</>` code icon.
- **Every remaining outlined text field in the app switched to the filled/tonal Expressive style**
  (profile name/email, PIN setup, date alias word, theme preset name, export filename and day
  limit, project section names, hex color inputs, task inline-rename, global search, language
  search, Quick Add widget title, home-screen widget label, and the Tasker "Create Task" action's
  fields) — matching the standard already documented in `YataInputField.kt` and applied to Remote
  sync, instead of the default M3 outline treatment mixed in throughout the rest of the app.
- Today's sync-status badge now pops in with a slight overshoot instead of appearing instantly, and
  the reminder validation warning in the New Task sheet now expands/fades in and out instead of
  popping — same Expressive motion treatment as Remote sync's banners.

## [0.90.1 beta] - 2026-08-03

`versionCode 13`. Upgrades in place over 0.90 beta.

### Fixed

- Transparent white PNGs selected as profile or person avatars now follow the current Material You
  palette when the wallpaper changes, instead of keeping the colors active when they were added.
  An avatar saved by 0.90 beta must be selected once more because that version flattened the old
  palette into the stored image and discarded the original transparency.

## [0.90 beta] - 2026-08-02

`versionCode 12`. Upgrades in place over 0.89 beta.

### Added

- **One backup covers every destination you've set up.** Backing up — from the Today sync button,
  from Settings, on the periodic schedule, or automatically after a task changes — now writes to
  Google Drive, this device, *and* your own server, whichever of them you've switched on. Each is
  attempted independently, so one failing doesn't stop the others, and the result names what
  actually failed ("Backed up 1, but failed for your server") rather than a blanket message that
  would be wrong for the copies that succeeded. The Today sync button now appears whenever any
  destination is configured, not only when Google Drive is.
- **A single backup schedule** replaces the four separate per-destination schedules, so every copy
  is the same age instead of one quietly falling days behind another. Your existing frequency
  carries over.
- **Backups to keep is configurable for self-hosted backup** (Settings → Self-Hosted Backup),
  2–15, matching the Google Drive setting. Was fixed at 5.
- **Restoring from a server shows what's in the backup first** — total tasks, open tasks and
  projects — so you can tell a full backup from one taken when there was barely anything in it.
  A backup that can't be read (wrong passphrase, truncated file) says so and can't be restored.
- **Compare with Backup now works for self-hosted backup too.** The Self Host tab can compare
  current tasks with the latest FTP/FTPS/SFTP backup using the same diff view as Google Drive:
  pending/done totals, tasks added since the backup, tasks missing locally, and tasks whose title
  or completion state changed. The row is visible in the Self Host tab whenever that destination
  is enabled, and stays greyed out with a "Not configured" hint until server details are saved.
- A progress spinner on the self-hosted "Back up now", matching the Google Drive one.
- **A peek at tomorrow when Today is empty.** When there's nothing due today, a "Show upcoming
  tasks" button appears below the empty state — tapping it reveals tomorrow's and the day after's
  open tasks, dimmed but fully clickable and completable, for that visit only. Settings → Task
  Defaults has a toggle to show them automatically every time instead, no button needed.
- **Self-hosted backup over SFTP or FTP/FTPS.** Settings → Self-Hosted Backup connects to any
  server you already run (password or private-key auth for SFTP, password for FTP; configurable
  remote folder) and schedules the same JSON payload the Google Drive and on-device backups use —
  no vendor account, no lock-in to a specific host. A protocol picker switches between the two;
  FTP defaults to FTPS (TLS) and only sends plain, unencrypted FTP if you explicitly opt out, with
  a warning shown while that's on. An optional **backup passphrase** encrypts the backup file
  itself (AES-256-GCM) before it leaves the device, so it stays private even on a server you don't
  fully control — and unlike the on-device encrypted backup, a passphrase you know can be used to
  restore onto a different phone. Keep a copy of it: without it the backup can't be restored.
  Uploads are verified byte-for-byte against the server after transfer, and a short or interrupted
  upload is deleted and reported rather than left sitting there looking like a good backup. Host
  key trust is TOFU (trust-on-first-use) for SFTP: the
  server's fingerprint is shown and must be explicitly confirmed on first connection, and every
  later connection has to present that exact same key or the connection is refused outright — a
  changed key surfaces as a clear warning to trust or reject, never a silent downgrade. FTPS
  validates the server's certificate against the platform's own trust store, same as a browser.
  Password, private key, and passphrase are stored in their own encrypted keystore, separate from
  the app's regular settings.
- A center crosshair guide (horizontal + vertical) in the profile/avatar crop circle, to help
  line up the shot.
- **White/transparent logo uploads for profile and person photos now get the app-icon treatment.**
  A picked image that's mostly a white glyph on a transparent background (an SVG re-exported as
  PNG, or any icon-style upload — SVG itself can't be decoded directly) is detected automatically
  and recolored onto a Material You background instead of rendering invisible white-on-white.
  Ordinary photos are left untouched. The crop screen now hints at this so it isn't a surprise.

### Changed

- **Remote Backup settings are now cohesive.** Google Drive and Self Host live under one section
  with Material 3 segmented destination tabs, shared frequency/retention/back-up-now controls,
  and less duplicated setup.
- The remote destination picker now uses a Material 3 segmented control with Drive/Self Host
  icons instead of an in-card tab strip, making the two backup destinations read as peers.
- Password, private-key passphrase, and backup-encryption passphrase fields now show a masked
  placeholder when a saved value exists, while still keeping the actual secret write-only.
- Google Drive backup is limited to the test profile email for now; other profiles see the option
  disabled with an "Option under limited testing" note, and automatic/manual Drive backup is
  skipped at the backup layer for non-test profiles rather than merely hidden in the UI.
- "Archive old completed tasks" moved out of the Drive tab and into Backup & Data where it reads
  as general backup/data behavior.

### Fixed

- **New tasks in a project with no due date no longer default to today.** Picking (or opening the
  sheet already inside) a project with no due date of its own now leaves the new task's due date
  empty too, matching the project — it was silently defaulting to today regardless.
- **Your profile picture now shows on tasks assigned to you.** The "You" person used for assignee
  avatars everywhere (task rows, person detail, mentions) was seeded once with no photo and never
  kept in sync with the picture set in Settings, so it always fell back to "Y" initials. Existing
  profile photos are picked up automatically on next launch; new ones sync immediately, including
  through backup restore.
- FTPS uploads now publish through a temporary `.part` file and rename only after the byte count
  matches, so an interrupted transfer cannot leave a half-written file that looks like a valid
  backup.
- FTPS certificate handling now validates the certificate chain through the platform trust store
  without requiring a hostname/SAN match, which keeps secure self-hosted servers with legacy
  certificates usable while still rejecting untrusted certificate chains.
- FTP/FTPS self-hosted backup comparison now prefers the server's IPv4 address before IPv6/NAT64,
  avoiding a connection-denied path some Android networks picked for ranjithj.in.

## [0.89 beta] - 2026-08-01

`versionCode 11`. Upgrades in place over 0.88 beta; the database migrates from 29 to 30 with
existing tasks preserved.

### Added

- **Time estimates and a planned total for the day.** Give a task an estimate from its detail
  screen (5m up to 4h, or none), and Today shows how much work you've actually planned — plus how
  many open tasks still have no estimate, so the total is never mistaken for the whole day. Tasks
  show their estimate on the row alongside subtask progress. Nothing is estimated automatically:
  a guessed number would make the figure look more reliable than it is.

### Changed

- Removed the remaining-task count badge from the bottom nav's Today icon.

### Fixed

- **Backup and restore no longer lose "waiting on" dates or a project's sections.** Both shipped in
  0.88 beta as database fields but were never written to the backup file, so restoring a backup
  silently dropped them. Backups taken with 0.88 beta are missing this data and cannot recover it;
  backups taken from here on carry both. Older backups restore as before.
- **Home-screen widgets no longer show tasks the app has hidden from Today.** The Today, Progress
  and Upcoming widgets, and the daily agenda notification, ignored start dates entirely — a task
  deferred to next week still sat on the launcher — and the same gap applied to the new "waiting
  on" dates. The Upcoming/Calendar tab and Next 10 Days still show deferred tasks on their due
  date, which is intended: a start date only keeps work out of the day view.
- **Widgets and the bottom-nav badge now also respect "Exclude from Today" projects and lists.**
  They only checked excluded projects, never lists, and the badge additionally missed the deferral
  and waiting-on fix above — so a tapped badge could open a Today screen with fewer tasks than the
  number just shown.

## [0.88 beta] - 2026-08-01

`versionCode 10`. Upgrades in place over 0.87 beta; the database migrates from 27 to 29 with
existing tasks preserved.

### Added

- **Multiselect and bulk actions on Project/List/Tag/Person detail screens.** Long-press a task to
  select it, then complete, tag, assign, move, reschedule, duplicate or delete the whole selection
  at once — previously only available on Today, Upcoming and Search.
- **Workload hints when bulk-assigning.** The bulk "Assign" sheet now shows each person's open and
  overdue count, so assigning doesn't mean guessing who's already underwater.
- **Owner vs. collaborator on multi-assignee tasks.** The first person assigned to a task is its
  owner (rendered larger in the assignee stack, labeled "Owner" on the task detail screen);
  Analytics' delegation stats now key off ownership rather than mere presence in the assignee list.
- **"Waiting on" follow-up dates.** A task delegated to someone else can be given a follow-up
  date from its detail screen; until that date arrives it's hidden from Today (it stays fully live
  everywhere else) and reappears on its own once it does.
- **Saved views reachable from the command palette.** Filter combinations saved from Search (
  previously only listed in the drawer's Custom Views section) now also show up in the command
  palette, searchable alongside the built-in presets.
- **User-defined sections inside a project.** Add headings like "Design" or "Backend" from a
  project's "Manage sections" menu; tasks are grouped under them (with an implicit "No section"
  bucket) and reassigned from the task detail screen. Projects without sections keep the existing
  flat, drag-to-reorder Pending/Completed list.
- **Cloud backup retention slider.** Settings → Cloud lets you choose how many cloud backups to
  keep (2–15, default 5) — older ones are pruned automatically after each backup, same as before,
  just at a count you control instead of a fixed 5.
- **Simplified "Backup frequency" to a 4-option picker.** Right after any change in a task, or
  every 30 / 60 / 120 minutes — replaces the old free-form number + Minutes/Hours/Days entry.
- **New "Search & Saved Views" section in Help & About**, plus updated Projects/Lists, People and
  Backup & Export sections covering everything above.
- Help & About's build line now includes the exact build timestamp
  (`Build <versionCode>.<DDMMYYYYHHmm>`), not just the version code.

### Changed

- The Calendar month heading is bigger, bold, and sits in a pill.

### Fixed

- The "yata" wordmark in Help & About now actually renders in Bodoni Moda's bold, high-contrast
  display cut — it was silently falling back to the variable font's plain default instance since
  nothing told it which `wght`/`opsz` axis values to use.
- The backup-frequency picker's selection indicator is animated again (was a static checkmark that
  just popped in and out).

## [0.87 beta] - 2026-08-01

`versionCode 9`. Upgrades in place over 0.86 beta; the database migrates from 26 to 27 with
existing tasks preserved.

### Added

- **Analytics rebuilt around delegated work.** A new Delegation card shows how open work splits
  between people you've handed it to, your own, and nothing assigned yet — plus median turnaround,
  the age of your oldest open task, and how much open work has no due date at all. A Per Assignee
  section ranks everyone by what's late rather than by volume, showing what each person holds, how
  much they finished this period, their on-time rate and how fast work typically moves through
  them. Unlike the existing By Person breakdown it doesn't hide someone whose work all falls
  outside the selected period — a teammate sitting on old undated tasks is exactly who you need
  to see.
- **Insight callouts at the top of Analytics** — at most four, worst first: who has the most
  overdue, anyone carrying well above the team median, how much is unassigned, the least-finished
  group across projects *and* tags *and* lists, and anything open for more than 30 days.
- **A By List breakdown in Analytics.** Lists were the one organising axis with no analytics at
  all, despite sitting beside projects and tags everywhere else.
- **Task age and turnaround.** Tasks now record when they were created, so Analytics can show how
  long work takes from creation to completion and how long open work has been sitting. Tasks that
  existed before this update have no creation date and are left out of those figures rather than
  being counted as new.
- **Subtask progress on task rows.** A task with a checklist now shows "3/5" wherever it's listed
  — Today, Upcoming, Project, List, Tag, Person, Search and Next 10 Days — and the count turns the
  list's colour once everything is ticked. Tasks without subtasks look exactly as before.

### Changed

- **Analytics periods now mean "what happened", not "what was due".** 7 Days and 30 Days used to
  keep only tasks whose *due date* landed in the window, so a task with no due date appeared under
  All Time and nowhere else, and work finished this week but due last month didn't register as
  work done. They now cover anything completed, due or created in the window, plus everything
  still open. Expect the figures to read higher than before — the previous ones were leaving out
  most undated work.
- **Changing month in the calendar is smoother.** The grid used to empty and refill one cell at a
  time, and going back a month looked identical to going forward. The whole grid now slides as one
  piece in the direction you're travelling, and the card resizes with it instead of snapping when
  a month needs a different number of rows.
- **The drawer's "Tools" section is gone**, and with it a collapsible header hiding eight more
  rows. The six views that lived there — My Work, Focus Mode, Morning Review, Evening Review,
  Stale Nudges and Task Health — are now in the command palette, where you can type "stale" or
  "overdue" to reach them instead of remembering where they sat in a menu. Next 10 Days was
  already on Today's top bar. The drawer now ends at a single Command palette entry.
- **Task lists redraw less.** Ticking one task off used to cause every task visible on screen to be
  rebuilt, not just the one that changed; the progress rings on the People, Tags and Projects tabs
  also animated a decorative wave continuously, at sizes too small for it to be visible, rebuilding
  their shape from scratch on every frame. Both are fixed, so long lists scroll better and the app
  is easier on the battery when left open.
- **The app holds on to less memory.** Profile photos were cached by count rather than by size, so
  up to about five megabytes of images could sit in memory for as long as the app was running, and
  nothing released them when the system came under pressure. The cache is now measured in actual
  memory used and is emptied when you leave the app — which also makes Android less likely to close
  it in the background and lose where you were.

### Fixed

- **Changing what a swipe does could keep performing the old action.** Setting a direction to
  Snooze or Delete in Settings and then swiping a row already on screen updated the icon behind it
  but could still carry out whatever action was configured when that row first appeared, until it
  scrolled off and back. Newly-appearing rows were unaffected.
- **The Today header ignored the Date format setting** once drawn — it read correctly on the first
  frame but didn't update if you changed Day-first/Month-first/ISO while the tab was already open.
- **Reduce Motion was only ever shortening animations, never removing them.** It now takes effect
  on anything already on screen the moment you toggle it, rather than only on animations that
  start afterwards, and large movements are replaced rather than sped up — screen transitions and
  the Upcoming calendar cross-fade instead of sliding, the calendar no longer staggers its cells in
  one after another, and the decorative wave on progress rings stops entirely.
- Project and List detail's drag-to-reorder rows now fade in and out consistently with every other
  task list in the app, instead of popping in and out abruptly.
- **Today and every other task list could show the wrong day.** They read the date once when
  first opened and never again, so leaving the app open (or merely backgrounded — the process
  keeps running) across midnight left Today showing yesterday's tasks, overdue badges wrong, and
  deferred tasks not yet un-deferred, until the app was force-closed and relaunched.
- **Searching by subtask title missed archived and trashed tasks.** It worked everywhere else, so
  a search that should have found a shelved task quietly returned nothing — matching on the task's
  own title, notes, people and tags but never its checklist.

## [0.86 beta] - 2026-07-31

`versionCode 8`. Upgrades in place over 0.85 beta.

### Added

- **`+project` and `=list` while typing a task**, alongside the `#tag` and `@person` that already
  worked. All four now pop the same picker as you type, so a project or a list no longer needs the
  longhand "project Foo" phrasing with nothing on screen to confirm it was understood. Picking a
  project clears the list and vice versa, since a task can only be in one. There's no "create new"
  option on these two — a project or list is more than a name, so it's better made properly than
  conjured mid-sentence.
- **Export a tag or a person as Markdown**, from the ⋮ menu on their screen — the same option
  projects already had. Copies a checklist of the open tasks to the clipboard and opens the share
  sheet.
- **Time format** (Settings → Display). Follow the device, or force 12-hour or 24-hour. Times were
  hardcoded to 12-hour everywhere, so a phone set to a 24-hour clock still read "5:00 PM" and got a
  12-hour time picker. Changing this never rewrites a task — the stored value is untouched, only
  how it's drawn changes.
- **Date format** (Settings → Display). Follow the device's language, or pick day-first
  ("4 Jul"), month-first ("Jul 4") or ISO ("2026-07-04"). Dates were hardcoded to month-first;
  setting the phone to English (UK) or English (India) translated the month's *name* but still
  wrote the fields in US order. This also decides how smart add reads an ambiguous typed date, so
  "3/4" means the 3rd of April on a day-first setting and the 4th of March on a month-first one.
- **Choose what a swipe does** (Settings → Sound & Feedback). Each direction can be set to
  complete, delete, snooze to tomorrow, edit the title, or nothing at all. Right-to-complete and
  left-to-delete stay the defaults.
- **Open on a fixed tab** (Settings → Navigation). The app can start on a tab of your choosing
  instead of wherever you were last. A tab that's switched off in Features falls back to Today.
- **Confetti can be turned off on its own** (Settings → Sound & Feedback). Previously the only way
  to stop it was Reduce Motion, which costs you every other animation too.
- A **Sound & vibration** row (Settings → Notifications) opening Android's own notification
  settings for YATA, where tone and vibration are set per notification type.
- **Confetti when you clear the day.** Finishing the last open task on Today gets a brief
  celebration. Only for actually finishing it — deleting the last one doesn't count — and only for
  clearing the whole day, not a filtered slice of it. Skipped entirely if Reduce Motion is on, in
  the app or system-wide.
- Task rows now dip slightly when pressed, the same feedback the buttons and chips already gave.
- **Task cards** (Settings → Display). Off by default. Turn it on and every task draws as its own
  rounded card instead of a flat row, everywhere tasks are listed — Today, Upcoming, Project, List,
  Tag, Person, Search and Next 10 Days. Works with all three row densities and with the priority
  colour stripe, which follows the card's rounded left edge.

- **Color intensity and Background tint sliders** (Settings → Appearance). Muted to Pop for how
  saturated the accent colors are, over four stops; Clean to Max for how much of the theme color
  carries into page and card backgrounds, over ten. Both scale whatever scheme you already have
  rather than replacing it, so they work on top of Material You, a custom seed colour, or the
  built-in palette, and your wallpaper's hue survives at every stop. The defaults change nothing
  about an existing theme until you move a slider.
- **Sort people and tags by open work.** A "Most open tasks" option on the People and Tags tabs,
  ranking by how many tasks are still unfinished. The existing "Most tasks" counts everything ever
  associated with someone, so whoever has the longest history came out on top regardless of what
  they currently have left — and on the Tags tab it disagreed with the "N open" figure printed on
  every row. Both original task-count options are unchanged.
- **Open and Closed sections on the Tags tab.** Tags with unfinished work sit under Open; tags whose
  tasks are all done, and tags nothing points at any more, collapse into Closed, shut by default.
  Groups still work as before inside Open.
- **Auto-assign new tasks to you** (Settings → Task Defaults). New tasks were always assigned to
  you with no way to change it; turn this off and they start unassigned instead. You can still pick
  an assignee on any task either way. Applies to the widget's quick-add as well as the app, and
  adding a task from someone's own screen still assigns it to them regardless.
- Backups now include your settings — theme, feature flags, task defaults, notification
  preferences, sort orders and the rest. Previously a restore rebuilt every task and left you on
  defaults, which was most obvious after reinstalling. The app-lock PIN and the cloud account are
  deliberately excluded: a backup file is no place for a credential, and the cloud grant is
  per-device.
- **Smart add understands a lot more.** Typing a new task now picks up:
  - **Repeats** — "every weekday", "every weekend", "every monday and wednesday", "every mon, wed,
    fri", "each monday" (`each` works anywhere `every` does), "every month on the 15th", "every 1st
    of the month", "every last day of the month".
  - **When a repeat stops** — "every 3 days until august 15", "daily standup for 10 times".
  - **More dates** — "next year", "end of year", "next quarter", "end of quarter", "in 2 years",
    "a week today", "wednesday next week", "beginning of next month", "later this week", "over the
    weekend", "mid january", "in a couple of days", "in a few weeks", "in 3 business days" (skips
    the weekend), "on the first"/"the twenty-first" spelled out, and dates written "20.07.2026" or
    "20-07-2026".
  - **More times** — "this morning", "this afternoon", "this evening", "later today", "5ish",
    "noon-ish", "first thing", "cob", and mealtimes behind a preposition ("call the bank at lunch").
  - **More priorities** — "not urgent", "backburner", "when i can", "nice to have", "eventually",
    "drop everything", and the "prio" short forms.
- **60 more icons to choose from** for projects and lists — food and drink, sport and outdoors,
  more travel and transport, health, media, and work icons like handshake, campaign and inventory.
  The picker also shows more of them at once before you have to scroll.

### Changed

- **The app lock screen is a real lock screen now.** The keypad is on screen from the start rather
  than behind a "use PIN instead" button, the keys are 76dp circles that dip as you press them, the
  dots show how long your PIN is and swell as they fill, and a wrong PIN shakes them — with a
  double buzz that's deliberately unlike the tick of a keypress — instead of printing a line of
  small red text. It unlocks as soon as the last digit lands, with no confirm button. The screen
  itself rises into place when it appears, the message under the dots crossfades rather than
  jumping, and the whole layout is spread out: header in the upper third, keypad low enough to
  reach with a thumb. The fingerprint prompt still comes up first, with a fingerprint key at the
  bottom-left of the pad to call it back. Every animation is skipped when Reduce Motion is on.
- **The profile picture in the top bar matches the buttons beside it.** It was drawn smaller than
  the search and select buttons it sits next to, so the row of circles stepped down at the end.
- **Settings section headings are easier to find.** Each of the fourteen headings now carries an
  icon for what it covers and is set in title-sized text rather than the same small caption size
  used for the description under a toggle, so a long scroll has landmarks to scan by.
- **Tags now show their own initial** instead of the same generic label icon on every one. The Tags
  tab and each tag's own screen draw the first letter of the tag's name — two letters if the name
  has more than one word — in the tag's colour. Nothing to set up; it follows the name.

- The task title in the New Task sheet is now the clear focal point of the screen: a tonal
  container with the largest rounding and type on the sheet, and a focus ring, instead of a thin
  underline that read as the least important control there. The mic button sits inside it.
- Notes, comment and subtask fields are filled tonal surfaces with generous rounding instead of
  outlined boxes, which sat oddly against the tonal cards around them. The project, list, tag and
  person editor sheets now match.
- "Create another" in the New Task sheet is a switch rather than a checkbox, and the whole row is
  one target: it's a mode that takes effect immediately, not something submitted with the task.
- The top bar buttons on the person, tag, project and list screens now sit in the same circular
  containers as the ones on the main tabs, and hide-completed fills in while it's on rather than
  only swapping its icon. Every task list in the app has a consistent top bar again.
- **Dark mode is a few points lighter**, off the near-black it used to sit at. AMOLED is untouched
  and remains the true-black option, so the two now divide cleanly into a comfortable dark and a
  panel-off black.
- **People tab is tighter.** The gap between cards was being applied twice and came out at 24dp;
  it is now 10dp, so roughly two more people fit on screen.
- Each person's open-task count moved from a badge clipped to the corner of their photo into the
  middle of the progress ring on the right, next to the "N assigned · M done" line it belongs with.

### Removed

- The dashed "New tag", "Add person" and "New project" rows on the Tags, People and Projects tabs.
  Each duplicated the button already floating over the same screen. Note that if you have the
  quick-add button set to Hidden, these three tabs no longer offer any way to create a tag, a
  person or a project.

### Security

- **The app-lock PIN is hashed properly.** It was a single round of salted SHA-256, which for a
  4-digit PIN means the entire range of possibilities could be checked in well under a second by
  anyone who got hold of the preferences file. It now uses PBKDF2 with 120,000 iterations, and the
  check is constant-time. Your existing PIN keeps working and is upgraded silently the next time
  you unlock — nothing to re-enter.
- **Repeated wrong PINs now back off**, pausing entry for 30 seconds after five wrong tries and
  longer after that. The count survives closing the app, so force-stopping doesn't reset it.
- The biometric prompt reports real failures. Previously anything other than success was swallowed,
  so a prompt that failed for any reason simply vanished with no explanation.
- App Lock no longer strands you if you remove every biometric and screen lock from the device
  after switching it on and never set a PIN. Previously that combination left no way in short of
  clearing app data.

### Fixed

- **No more white flash when the app opens.** Launching showed a blank white screen before the
  first frame — the platform default, which was especially jarring on the dark and AMOLED themes.
  There's a proper splash screen now, on a background that matches the app icon and follows your
  system's light or dark setting, and it holds just long enough for your saved theme to load so
  the app no longer opens in the wrong one for a moment.
- **A person's photo now shows everywhere their avatar appears.** Five places drew initials on a
  coloured circle instead of the avatar, so someone with a profile photo showed their face on a
  task row and their initials in the assignee chips beside it — on the task detail screen, in the
  new-task sheet and in the @-mention picker.
- **More of the app is translatable.** The tab titles, drawer section headers, empty-state text on
  Projects, People, Tags, Upcoming and Search, and the "YOU" badge were all still hardcoded
  English and would have stayed English in any other language.
- **White text on light accent colours was hard to read** — worst on the yellow, lime and green
  ones, where initials on a person's avatar all but disappeared. The ink is now chosen per colour
  by measuring which of light or dark actually reads better against it, so twelve of the sixteen
  light-theme accents switched to dark text. This covers people's initials everywhere they appear
  (avatars, assignee stacks, the mention picker, the new-task sheet), the add button on the
  project, list, tag and person screens, and custom accent colours picked by hex, which no fixed
  choice of ink could ever have suited. Dark theme is unchanged — its accents are pastels that
  were already taking dark text.
- **Initials on profile circles are bigger**, and now scale with the circle instead of stepping
  between four fixed sizes. The same initials used to look a different weight from one screen to
  the next — a 56dp avatar took the same text size as a 40dp one — and the small assignee circles
  on task rows were the worst affected. Applies everywhere a person appears: task rows, the task
  detail screen, the new-task sheet, the mention picker and the People tab.
- The Export button in the image and PDF export sheets was squashed flat. The options above it
  were laid out first and the buttons got whatever height was left, so on a shorter screen — or
  with the PDF page-size options showing — there was barely any. The options scroll now and the
  Cancel/Export row stays put at the bottom at full size.
- **Smart add read some phrases as the opposite of what they said.** "a week today" resolved to
  today, "every week until dec 20" put the *end* of the repeat in the due date and then swallowed
  the rest of the title, "wednesday next week" ignored the Wednesday, "beginning of next month"
  landed on today's date a month out, "not important" flagged the task as important, and
  "eod friday" meant today rather than Friday.
- The Projects tab showed the same generic layers icon on every project, ignoring the icon picked
  for it. Projects now show their own icon in the list, as the project screen already did.
- The list name under a task could render one letter per line — "Work" as a vertical `W o r k`.
  When a row carried enough detail to run out of width, everything after that point was squeezed
  to nothing and wrapped per character. The details now wrap onto a second line instead. Affected
  Today, Upcoming, Next 10 Days, Search, and the project, list, tag and person screens.
- A long person name on the People tab could squeeze the "YOU" badge beside it into the same
  one-letter-per-line state.
- The "Create another" label and its box behaved as two separate controls, and screen readers
  announced them separately.
- The FAB on the five main tabs sat too far above the bottom navigation bar, most noticeably with
  the floating panel. It was counting the system navigation inset twice — worth about 24dp on
  gesture navigation and 48dp with the three-button bar.
- Three buttons were too small to reliably tap — the group-delete buttons on the People and Tags
  tabs, and the dismiss on the New Task reminder warning. All three now meet the 48dp minimum
  while the icons stay the same size.

## [0.85 beta] - 2026-07-30

`versionCode 7`. Upgrades in place over 0.7 beta; the database migrates from 23 to 26 with existing
tasks preserved.

### Added

- **Start dates.** A task can be marked "not actionable before" a date. Deferred tasks drop out of
  Today but stay in their project or list, badged with the date they become available, and return
  on their own when it arrives. Understood at capture too — "draft proposal starts monday",
  "chase invoice not before next week", "defer until tomorrow".
- **Crash logs.** Reports are saved on the device automatically and readable from
  Settings → Crash Logs: full stack trace, copy, share, delete. Both hard crashes and failures the
  app recovered from are recorded, the latter having previously been invisible.
- **Manual cloud sync.** A sync button in the Today top bar when cloud backup is enabled, with
  progress and a result message.
- Profile name and email are included in backups. Previously a backup carried the avatar but not
  the name beside it, so a restore rebuilt the picture onto a blank identity.

### Fixed

- Adding a task or a person could crash the app. The immediate cause was a toolchain bug (D8
  emitting unverifiable dex for the task sheet); a follow-up scan found and fixed four systemic
  crash paths behind it — unhandled database failures on every write, an unguarded startup
  coroutine, corrupt-preferences handling, and unresolvable settings deep links.
- Long or pasted task titles could not be edited: text scrolled off to the right with the cursor
  pinned at the end. Titles now wrap.
- An unset profile name could never be set — the row was an invisible, untappable target.
- Recoverable database failures show a message instead of taking the app down.
- The release build could not be produced at all; R8 failed on a missing optional PDF codec.

### Changed

- M3 pass over the top bars on all five tabs: circular tonal containers, hide-completed as a real
  toggle, correct touch targets and screen-reader labels on the profile avatar.
- Settings search rebuilt to the M3 search-field spec.
- Notes and comment fields: send action moved inside the field, markdown hint moved to supporting
  text, consistent shapes and bounded height.

## [0.7 beta] - 2026-07-25

`versionCode 5`.

### Added

- On-device voice input: continuous recognition via `SpeechRecognizer`, working offline.
- Natural-language parser handles spoken time (12h AM/PM, written-out hours, quarter/half past),
  preposition expansion and trailing-punctuation cleanup.

### Changed

- M3 Expressive voice UI: layered waveform animation, pulsing record aura, bouncy entity chips,
  squircle mic button.

## [0.6 beta] - 2026-07-24

### Added

- Sort menu on the Tags and People tabs (name, task count, starred first); the same ordering
  applies to the assignee/tag pickers and to `@`/`#` mention autocomplete. People's drag-to-reorder
  was dropped in favour of it.
- Export a single task as PDF or image, with options to include notes and comments.

### Fixed

- Missing `%` label on the Project/Person/List/Tag hero progress ring.
- Home-screen widget "Configure" changes not applying reliably: the Team Overdue widget now honours
  its label and accent settings, refreshes are serialised and retried per instance, and a refresh
  can no longer be cut short by the configure screen closing early.

## [0.5] - 2026-07-23

First signed release build.

### Added

- Branded PDF/image export for Project/Tag/Person/List: accent letterhead, stat chips, grouping,
  tag chips, assignee names, include/exclude completed with an age cutoff, strike-off toggle, and
  Compact/Relaxed layouts.
- Natural-language quick-add gained word-based priority, flag detection, and more relative-date and
  recurrence words.

### Changed

- Redesigned priority indicator (dots plus a coloured edge stripe).
- Equal-width hero stat cards.

[Unreleased]: https://github.com/rjwarrier/yata/compare/v0.96.5...HEAD
[0.96.5]: https://github.com/rjwarrier/yata/compare/v0.96.2...v0.96.5
[0.96.2]: https://github.com/rjwarrier/yata/compare/v0.95.1...v0.96.2
[0.95.1]: https://github.com/rjwarrier/yata/compare/v0.95...v0.95.1
[0.95]: https://github.com/rjwarrier/yata/compare/v0.94.5...v0.95
[0.94.5]: https://github.com/rjwarrier/yata/compare/v0.94.4...v0.94.5
[0.94.4]: https://github.com/rjwarrier/yata/compare/v0.94.2...v0.94.4
[0.94.2]: https://github.com/rjwarrier/yata/releases/tag/v0.94.2
[0.93.1]: https://github.com/rjwarrier/yata/releases/tag/v0.93.1
[0.93]: https://github.com/rjwarrier/yata/releases/tag/v0.93
[0.92.2]: https://github.com/rjwarrier/yata/releases/tag/v0.92.2
[0.90.1 beta]: https://github.com/rjwarrier/yata/releases/tag/v0.90.1-beta
[0.90 beta]: https://github.com/rjwarrier/yata/releases/tag/v0.90-beta
[0.89 beta]: https://github.com/rjwarrier/yata/releases/tag/v0.89-beta
[0.88 beta]: https://github.com/rjwarrier/yata/releases/tag/v0.88-beta
[0.87 beta]: https://github.com/rjwarrier/yata/releases/tag/v0.87-beta
[0.86 beta]: https://github.com/rjwarrier/yata/releases/tag/v0.86-beta
[0.85 beta]: https://github.com/rjwarrier/yata/releases/tag/v0.85-beta
[0.7 beta]: https://github.com/rjwarrier/yata/releases/tag/v0.7-beta
[0.6 beta]: https://github.com/rjwarrier/yata/releases/tag/v0.6-beta
[0.5]: https://github.com/rjwarrier/yata/releases/tag/v0.5
