package com.mj.yata.ui.screen.settings

import com.mj.yata.R

/** Canonical searchable sections; keys also identify the lazy-list destinations. */
internal data class SettingsSearchSection(
    val key: String,
    val destination: SettingsDestination,
    val labels: List<Int>
)

internal val settingsSearchSections = listOf(
    SettingsSearchSection("language_formats", SettingsDestination.LANGUAGE_REGION, listOf(
        R.string.settings_group_dates,
        R.string.settings_time_format_system,
        R.string.settings_time_format_12h,
        R.string.settings_time_format_24h,
        R.string.settings_time_format,
        R.string.settings_date_format_system,
        R.string.settings_date_format_day_first,
        R.string.settings_date_format_month_first,
        R.string.settings_date_format_iso,
        R.string.settings_date_format,
        R.string.settings_date_format_desc,
        R.string.settings_start_week_sunday,
        R.string.settings_start_week_sunday_desc,
        R.string.settings_holidays,
        R.string.settings_holidays_desc
    )),
    SettingsSearchSection("language_voice", SettingsDestination.LANGUAGE_REGION, listOf(
        R.string.settings_group_voice,
        R.string.settings_voice_system_default,
        R.string.settings_voice_input_language
    )),
    SettingsSearchSection("appearance_display_0", SettingsDestination.APPEARANCE_DISPLAY, listOf(
        R.string.settings_group_style,
        R.string.settings_theme_mode,
        R.string.settings_theme_color,
        R.string.settings_theme_color_summary,
        R.string.settings_seed_custom,
        R.string.settings_seed_default,
        R.string.theme_mode_system,
        R.string.theme_mode_light,
        R.string.theme_mode_dark,
        R.string.theme_mode_amoled,
        R.string.theme_mode_amoled_hint,
        R.string.settings_enhanced_theming,
        R.string.settings_enhanced_theming_desc,
        R.string.settings_material_you_colors,
        R.string.settings_material_you_colors_desc,
        R.string.settings_theme_presets,
        R.string.settings_theme_presets_summary,
        R.string.action_save,
        R.string.cd_remove_preset,
        R.string.settings_color_intensity,
        R.string.settings_color_intensity_desc,
        R.string.settings_background_tint,
        R.string.settings_background_tint_desc
    )),
    SettingsSearchSection("appearance_display_1", SettingsDestination.APPEARANCE_DISPLAY, listOf(
        R.string.settings_group_display,
        R.string.settings_font,
        R.string.settings_ui_size,
        R.string.settings_ui_size_desc,
        R.string.settings_text_size,
        R.string.settings_text_size_desc,
        R.string.settings_task_row_density,
        R.string.task_row_density_compact,
        R.string.task_row_density_comfortable,
        R.string.task_row_density_spacious,
        R.string.settings_task_cards,
        R.string.settings_task_cards_desc
    )),
    SettingsSearchSection("appearance_motion", SettingsDestination.APPEARANCE_DISPLAY, listOf(
        R.string.settings_group_motion,
        R.string.settings_motion_mode,
        R.string.settings_motion_mode_summary,
        R.string.motion_mode_full,
        R.string.motion_mode_reduced,
        R.string.motion_mode_off
    )),
    SettingsSearchSection("navigation_features_0", SettingsDestination.NAVIGATION_FEATURES, listOf(
        R.string.settings_group_navigation,
        R.string.settings_floating_bottom_panel,
        R.string.settings_floating_bottom_panel_desc,
        R.string.settings_bottom_nav_labels,
        R.string.settings_bottom_nav_labels_desc,
        R.string.settings_quick_add_position,
        R.string.settings_fab_left,
        R.string.settings_fab_right,
        R.string.settings_fab_hidden,
        R.string.settings_startup_last_used,
        R.string.tab_today,
        R.string.tab_projects,
        R.string.tab_people,
        R.string.tab_tags,
        R.string.tab_upcoming,
        R.string.settings_startup_tab,
        R.string.settings_startup_tab_desc
    )),
    SettingsSearchSection("integrations_0", SettingsDestination.INTEGRATIONS, listOf(
        R.string.settings_tasker_integration,
        R.string.settings_tasker_integration_summary,
        R.string.settings_calendar_permission_denied,
        R.string.settings_calendar_events,
        R.string.settings_calendar_events_summary
    )),
    SettingsSearchSection("sound_feedback_0", SettingsDestination.SOUND_FEEDBACK, listOf(
        R.string.settings_completion_sound,
        R.string.settings_completion_sound_desc,
        R.string.settings_haptic_feedback,
        R.string.settings_haptic_feedback_desc
    )),
    SettingsSearchSection("task_defaults_0", SettingsDestination.TASK_DEFAULTS, listOf(
        R.string.settings_group_task_behavior,
        R.string.settings_auto_assign,
        R.string.settings_auto_assign_desc,
        R.string.settings_today_show_upcoming_when_empty,
        R.string.settings_today_show_upcoming_when_empty_summary,
        R.string.settings_due_countdown,
        R.string.settings_due_countdown_desc,
        R.string.settings_undo_window,
        R.string.settings_undo_window_desc,
        R.string.settings_swipe_actions,
        R.string.settings_swipe_actions_desc,
        R.string.settings_swipe_action_none,
        R.string.settings_swipe_action_complete,
        R.string.settings_swipe_action_delete,
        R.string.settings_swipe_action_snooze,
        R.string.settings_swipe_action_edit,
        R.string.settings_swipe_right_action,
        R.string.settings_swipe_left_action,
        R.string.settings_confetti,
        R.string.settings_confetti_desc,
        R.string.settings_subtask_completion_action,
        R.string.settings_subtask_completion_action_desc,
        R.string.settings_subtask_completion_ask,
        R.string.settings_subtask_completion_auto,
        R.string.settings_subtask_completion_nothing
    )),
    SettingsSearchSection("task_defaults_values", SettingsDestination.TASK_DEFAULTS, listOf(
        R.string.settings_defaults_group,
        R.string.settings_default_due_date,
        R.string.settings_default_due_date_desc,
        R.string.settings_due_today,
        R.string.settings_due_tomorrow,
        R.string.settings_due_none,
        R.string.settings_default_priority,
        R.string.settings_priority_none,
        R.string.settings_priority_low,
        R.string.settings_priority_med,
        R.string.settings_priority_high,
        R.string.settings_default_estimate,
        R.string.settings_default_estimate_desc,
        R.string.task_estimate_none,
        R.string.settings_custom,
        R.string.settings_default_list,
        R.string.settings_none,
        R.string.settings_default_project,
        R.string.settings_default_tags_empty,
        R.string.settings_default_tags_value_many,
        R.string.settings_default_tags,
        R.string.settings_default_tags_clear,
        R.string.settings_default_tags_desc,
        R.string.settings_default_reminder_time,
        R.string.settings_postponement_warning_threshold,
        R.string.settings_postponement_warning_threshold_desc
    )),
    SettingsSearchSection("task_date_aliases", SettingsDestination.TASK_DEFAULTS, listOf(
        R.string.settings_group_quick_add,
        R.string.settings_date_aliases,
        R.string.settings_date_aliases_summary,
        R.string.settings_date_alias_word_label,
        R.string.settings_add_alias,
        R.string.settings_date_alias_mapping,
        R.string.cd_remove_alias
    )),
    SettingsSearchSection("notifications_0", SettingsDestination.NOTIFICATIONS, listOf(
        R.string.settings_reminder_health_ready,
        R.string.settings_reminder_health_attention,
        R.string.settings_reminder_health_explanation,
        R.string.settings_notification_access,
        R.string.settings_notification_access_granted,
        R.string.settings_notification_access_denied,
        R.string.settings_exact_alarm_timing,
        R.string.settings_exact_alarm_granted,
        R.string.settings_exact_alarm_denied,
        R.string.settings_background_delivery,
        R.string.settings_background_delivery_granted,
        R.string.settings_background_delivery_denied,
        R.string.settings_daily_agenda,
        R.string.settings_daily_agenda_desc,
        R.string.settings_daily_agenda_time,
        R.string.settings_overdue_nudges,
        R.string.settings_overdue_nudges_desc,
        R.string.settings_quiet_hours,
        R.string.settings_quiet_hours_desc,
        R.string.settings_quiet_hours_start,
        R.string.settings_quiet_hours_end,
        R.string.settings_system_notifications,
        R.string.settings_system_notifications_desc,
        R.string.settings_quick_snooze_times,
        R.string.settings_quick_snooze_times_desc,
        R.string.settings_snooze_tonight,
        R.string.settings_snooze_tomorrow
    )),
    SettingsSearchSection("navigation_features_1", SettingsDestination.NAVIGATION_FEATURES, listOf(
        R.string.settings_group_tabs,
        R.string.settings_today_tab,
        R.string.settings_upcoming_tab,
        R.string.settings_projects,
        R.string.settings_people,
        R.string.settings_tags
    )),
    SettingsSearchSection("navigation_features_2", SettingsDestination.NAVIGATION_FEATURES, listOf(
        R.string.settings_group_manage,
        R.string.tab_projects,
        R.string.tab_people,
        R.string.tab_tags
    )),
    SettingsSearchSection("privacy_security_0", SettingsDestination.PRIVACY_SECURITY, listOf(
        R.string.settings_app_lock,
        R.string.settings_pin_code,
        R.string.settings_remove,
        R.string.settings_auto_lock
    )),
    SettingsSearchSection("data_management_0", SettingsDestination.DATA_MANAGEMENT, listOf(
        R.string.settings_import_export_group,
        R.string.settings_import_csv_or_text,
        R.string.settings_import_csv,
        R.string.settings_import_csv_summary,
        R.string.markdown_import_title,
        R.string.markdown_import_summary,
        R.string.settings_export_csv,
        R.string.settings_export_csv_summary,
        R.string.settings_export_to_calendar,
        R.string.settings_export_calendar,
        R.string.settings_export_calendar_summary
    )),
    SettingsSearchSection("data_management_1", SettingsDestination.DATA_MANAGEMENT, listOf(
        R.string.settings_task_lifecycle,
        R.string.settings_task_lifecycle_desc,
        R.string.trash_title,
        R.string.settings_trash_kept_forever,
        R.string.settings_trash_forever,
        R.string.settings_trash_retention,
        R.string.archive_title,
        R.string.settings_archive_desc,
        R.string.settings_auto_archive_off,
        R.string.settings_auto_archive
    )),
    SettingsSearchSection("data_management_2", SettingsDestination.DATA_MANAGEMENT, listOf(
        R.string.settings_danger_zone_group,
        R.string.settings_delete_all_data,
        R.string.settings_delete_all_data_summary
    )),
    SettingsSearchSection("backup_sync_0", SettingsDestination.BACKUP_SYNC, listOf(
        R.string.demo_mode_sync_disabled
    )),
    SettingsSearchSection("backup_sync_1", SettingsDestination.BACKUP_SYNC, listOf(
        R.string.settings_cloud_backup,
        R.string.settings_cloud_backup_summary,
        R.string.settings_sftp_backup,
        R.string.settings_sftp_backup_summary,
        R.string.settings_sftp_configure_server,
        R.string.settings_sftp_not_configured,
        R.string.settings_compare_with_backup_2,
        R.string.settings_compare_with_backup,
        R.string.settings_last_sftp_backup,
        R.string.settings_sftp_server_trusted,
        R.string.settings_sftp_server_not_yet_trusted,
        R.string.export_failed,
        R.string.settings_restore_sftp_backup,
        R.string.settings_clear_sync_lock,
        R.string.settings_clear_sync_lock_summary,
        R.string.settings_backup_frequency,
        R.string.settings_backups_to_keep,
        R.string.settings_remote_backups_to_keep_summary,
        R.string.settings_sync_and_backup_now
    )),
    SettingsSearchSection("backup_sync_2", SettingsDestination.BACKUP_SYNC, listOf(
        R.string.settings_local_backup,
        R.string.settings_local_backup_summary,
        R.string.settings_last_local_backup,
        R.string.settings_local_backup_started,
        R.string.settings_back_up_now,
        R.string.settings_restore_local_backup
    )),
    SettingsSearchSection("backup_sync_3", SettingsDestination.BACKUP_SYNC, listOf(
        R.string.settings_export_data,
        R.string.settings_backup_to_file,
        R.string.settings_backup_to_file_summary,
        R.string.settings_import_data,
        R.string.settings_restore_from_file,
        R.string.settings_restore_from_file_summary
    )),
    SettingsSearchSection("help_about_0", SettingsDestination.HELP_ABOUT, listOf(
        R.string.settings_help_and_about,
        R.string.settings_help_about_title,
        R.string.settings_help_about_summary
    )),
    SettingsSearchSection("help_about_1", SettingsDestination.HELP_ABOUT, listOf(
        R.string.settings_crash_logs,
        R.string.settings_crash_logs_summary
    )),
    SettingsSearchSection("help_about_2", SettingsDestination.HELP_ABOUT, listOf(
        R.string.settings_show_welcome_tour,
        R.string.settings_show_welcome_tour_summary
    )),
    SettingsSearchSection("help_about_3", SettingsDestination.HELP_ABOUT, listOf(
        R.string.help_demo_mode_off,
        R.string.help_demo_mode_on
    )),
    SettingsSearchSection("language_app", SettingsDestination.LANGUAGE_REGION, listOf(
        R.string.settings_app_language,
        R.string.settings_app_language_desc
    )),
    SettingsSearchSection("help_about_4", SettingsDestination.HELP_ABOUT, listOf(
        R.string.settings_help_about_title
    )),
)

internal val settingsPageKeys = mapOf(
    SettingsDestination.LANGUAGE_REGION to listOf("language_app", "language_formats", "language_voice"),
    SettingsDestination.APPEARANCE_DISPLAY to listOf("appearance_display_0", "appearance_display_1", "appearance_motion"),
    SettingsDestination.NAVIGATION_FEATURES to listOf("navigation_features_0", "navigation_features_1", "navigation_features_2"),
    SettingsDestination.INTEGRATIONS to listOf("integrations_0"),
    SettingsDestination.SOUND_FEEDBACK to listOf("sound_feedback_0"),
    SettingsDestination.TASK_DEFAULTS to listOf("task_defaults_0", "task_defaults_values", "task_date_aliases"),
    SettingsDestination.NOTIFICATIONS to listOf("notifications_0"),
    SettingsDestination.PRIVACY_SECURITY to listOf("privacy_security_0"),
    SettingsDestination.DATA_MANAGEMENT to listOf("data_management_0", "data_management_1", "data_management_2"),
    SettingsDestination.BACKUP_SYNC to listOf("backup_sync_0", "backup_sync_1", "backup_sync_2", "backup_sync_3"),
    SettingsDestination.HELP_ABOUT to listOf("help_about_0", "help_about_1", "help_about_2", "help_about_3", "help_about_4", "help_about_5"),
)

internal fun settingsSearchItemIndex(destination: SettingsDestination?, target: String, demoMode: Boolean): Int? =
    settingsPageKeys[destination]?.filter { demoMode || it != "backup_sync_0" }
        ?.indexOf(target)?.takeIf { it >= 0 }
