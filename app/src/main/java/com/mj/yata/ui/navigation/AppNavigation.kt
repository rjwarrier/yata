package com.mj.yata.ui.navigation

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavBackStackEntry
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mj.yata.R
import com.mj.yata.ui.screen.analytics.AnalyticsScreen
import com.mj.yata.ui.screen.inbox.InboxScreen
import com.mj.yata.ui.screen.main.MainScreen
import com.mj.yata.ui.screen.main.MainViewModel
import com.mj.yata.ui.screen.nextdays.NextDaysScreen
import com.mj.yata.ui.screen.recurring.RecurringTasksScreen
import com.mj.yata.ui.screen.taskdetail.TaskDetailScreen
import com.mj.yata.ui.screen.project.ProjectDetailScreen
import com.mj.yata.ui.screen.person.PersonAnalyticsScreen
import com.mj.yata.ui.screen.person.PersonDetailScreen
import com.mj.yata.ui.screen.person.StaffAnalyticsScreen
import com.mj.yata.ui.screen.tag.TagDetailScreen
import com.mj.yata.ui.screen.list.ListDetailScreen
import com.mj.yata.ui.screen.search.SearchScreen
import com.mj.yata.ui.screen.settings.HelpAboutScreen
import com.mj.yata.ui.screen.settings.SettingsDestination
import com.mj.yata.ui.screen.settings.SettingsScreen
import com.mj.yata.ui.screen.archive.ArchiveScreen
import com.mj.yata.ui.screen.remotesync.RemoteSyncScreen
import com.mj.yata.ui.screen.trash.TrashScreen
import com.mj.yata.ui.screen.welcome.WelcomeScreen
import com.mj.yata.ui.theme.YataDur
import com.mj.yata.ui.theme.YataEase
import com.mj.yata.util.export.TaskTransferImporter

private const val MAIN_TAB_REQUEST_KEY = "main_tab_request"
private const val EXIT_BACK_PRESS_WINDOW_MS = 2_000L

@Composable
fun AppNavigation(
    navController: NavHostController,
    onExportRequested: () -> Unit,
    onImportRequested: () -> Unit,
    onImportPlainTextRequested: () -> Unit,
    onExportCsvRequested: () -> Unit,
    onExportIcsRequested: () -> Unit,
    taskTransferImporter: TaskTransferImporter
) {
    val context = LocalContext.current
    val currentBackStackEntry = navController.currentBackStackEntryAsState().value
    val lastExitBackPressAt = remember { mutableLongStateOf(0L) }

    // PredictiveBackHandler instead of plain BackHandler so Android 14+'s back-to-home preview
    // still renders during the swipe on Main (the app's primary screen, and the one destination
    // this callback intercepts) - a non-progress-aware BackHandler consumes the gesture outright
    // and suppresses that preview. The double-tap-to-exit decision itself only fires once the
    // gesture actually completes; a swipe the user lets go of partway through (surfaced as
    // CancellationException from the progress collection) does nothing, same as before.
    PredictiveBackHandler(enabled = currentBackStackEntry?.destination?.route == Screen.Main.route) { progress ->
        try {
            progress.collect { }
            val now = System.currentTimeMillis()
            if (now - lastExitBackPressAt.longValue <= EXIT_BACK_PRESS_WINDOW_MS) {
                context.findActivity()?.finish()
            } else {
                lastExitBackPressAt.longValue = now
                Toast.makeText(context, context.getString(R.string.press_back_again_to_exit), Toast.LENGTH_SHORT).show()
            }
        } catch (_: kotlinx.coroutines.CancellationException) {
            // Gesture released before crossing the back threshold - no state change.
        }
    }

    val onNavigateToTab: (Int) -> Unit = { index ->
        val tab = index.coerceIn(0, 4)
        val returnedToMain = navController.popBackStack(Screen.Main.route, false)
        if (returnedToMain) {
            navController.currentBackStackEntry?.savedStateHandle?.set(MAIN_TAB_REQUEST_KEY, tab)
        } else {
            navController.navigate(Screen.Main.createRoute(tab)) {
                launchSingleTop = true
            }
        }
    }
    // Reduce Motion shortens these via YataDur.nav (see Motion.kt) but a full-width slide is the
    // largest-displacement motion in the app, and a shortened slide is still a slide — the
    // vestibular-sensitivity case this setting exists for wants the horizontal movement gone
    // entirely, not sped up. Cross-fade in its place rather than cutting instantly: it still cues
    // "a new screen arrived" without the displacement.
    val reduceMotion = com.mj.yata.ui.theme.LocalReduceMotion.current
    NavHost(
        navController    = navController,
        startDestination = Screen.Main.route,
        // Push: incoming slides 100%->0; outgoing shifts to -28% + fades to 0.5 (handoff m3-widgets.jsx nav motion)
        // Pops use a shorter duration so committed back gestures feel decisive after the system
        // preview, without changing the established easing or push motion.
        enterTransition  = {
            if (reduceMotion) fadeIn(tween(YataDur.nav, easing = YataEase.emphDecel))
            else slideInHorizontally(tween(YataDur.nav, easing = YataEase.emphasized)) { it } + fadeIn(tween(YataDur.nav, easing = YataEase.emphDecel))
        },
        exitTransition   = {
            if (reduceMotion) fadeOut(tween(YataDur.nav))
            else slideOutHorizontally(tween(YataDur.nav, easing = YataEase.emphasized)) { -(it * 28 / 100) } + fadeOut(targetAlpha = 0.5f, animationSpec = tween(YataDur.nav))
        },
        popEnterTransition  = {
            if (reduceMotion) fadeIn(tween(YataDur.pop, easing = YataEase.emphDecel))
            else slideInHorizontally(tween(YataDur.pop, easing = YataEase.emphasized)) { -(it * 28 / 100) } + fadeIn(tween(YataDur.pop, easing = YataEase.emphDecel))
        },
        popExitTransition   = {
            if (reduceMotion) fadeOut(tween(YataDur.fade))
            else slideOutHorizontally(tween(YataDur.pop, easing = YataEase.emphasized)) { it } + fadeOut(tween(YataDur.fade))
        }
    ) {
        // ── Main Shell (5-tab navigation) ───────────────────────────────────
        composable(
            route = Screen.Main.route,
            arguments = listOf(
                navArgument("tab") { type = NavType.IntType; defaultValue = -1 },
                navArgument("quickAdd") { type = NavType.BoolType; defaultValue = false },
                navArgument("quickAddListId") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("quickCapture") { type = NavType.BoolType; defaultValue = false }
            )
        ) { backStackEntry ->
            val initialTab = backStackEntry.arguments?.getInt("tab") ?: -1
            val initialShowNewTaskSheet = backStackEntry.arguments?.getBoolean("quickAdd") ?: false
            val initialQuickAddListId = backStackEntry.arguments?.getString("quickAddListId")
            val initialQuickCapture = backStackEntry.arguments?.getBoolean("quickCapture") ?: false
            val requestedTab = backStackEntry.savedStateHandle
                .getStateFlow(MAIN_TAB_REQUEST_KEY, -1)
                .collectAsStateWithLifecycle()
                .value
            val viewModel: MainViewModel = hiltViewModel()
            MainScreen(
                viewModel = viewModel,
                navController = navController,
                initialTab = initialTab,
                requestedTab = requestedTab,
                onTabRequestHandled = {
                    backStackEntry.savedStateHandle[MAIN_TAB_REQUEST_KEY] = -1
                },
                initialShowNewTaskSheet = initialShowNewTaskSheet,
                initialQuickAddListId = initialQuickAddListId,
                initialQuickCapture = initialQuickCapture,
                onNavigateToSettings = { navController.navigate(Screen.Settings.route) },
                onNavigateToHelpAbout = {
                    navController.navigate(Screen.SettingsSection.createRoute(SettingsDestination.HELP_ABOUT.routeSegment))
                },
                onNavigateToAnalytics = { navController.navigate(Screen.Analytics.route) },
                onNavigateToStaffAnalytics = { navController.navigate(Screen.StaffAnalytics.route) },
                onNavigateToInbox = { navController.navigate(Screen.Inbox.route) },
                onNavigateToRecurringTasks = { navController.navigate(Screen.RecurringTasks.route) },
                onNavigateToNextDays = { navController.navigate(Screen.NextDays.route) },
                onNavigateToSearch = { navController.navigate(Screen.Search.createRoute()) },
                onNavigateToSavedSearch = { filters -> navController.navigate(Screen.Search.createRoute(filters)) },
                onNavigateToTaskDetail = { taskId ->
                    navController.navigate(Screen.TaskDetail.createRoute(taskId))
                },
                onNavigateToProjectDetail = { projectId ->
                    navController.navigate(Screen.ProjectDetail.createRoute(projectId))
                },
                onNavigateToPersonDetail = { personId ->
                    navController.navigate(Screen.PersonDetail.createRoute(personId))
                },
                onNavigateToTagDetail = { tagId ->
                    navController.navigate(Screen.TagDetail.createRoute(tagId))
                },
                onNavigateToListDetail = { listId ->
                    navController.navigate(Screen.ListDetail.createRoute(listId))
                }
            )
        }

        // ── Task Detail ──────────────────────────────────────────────────────
        composable(
            route = Screen.TaskDetail.route,
            arguments = listOf(navArgument("taskId") { type = NavType.StringType }),
            deepLinks = listOf(navDeepLink { uriPattern = "${DeepLink.SCHEME}://task/{taskId}" })
        ) { backStackEntry ->
            val taskId = backStackEntry.arguments?.getString("taskId") ?: ""
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            LaunchedEffect(taskId) {
                viewModel.recordTaskViewed(taskId)
            }
            TaskDetailScreen(
                viewModel = viewModel,
                taskId = taskId,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToTab = onNavigateToTab,
                onNavigateToTaskDetail = { newTaskId ->
                    navController.navigate(Screen.TaskDetail.createRoute(newTaskId)) {
                        popUpTo(Screen.TaskDetail.route) { inclusive = true }
                    }
                }
            )
        }

        // ── Project Detail ───────────────────────────────────────────────────
        composable(
            route = Screen.ProjectDetail.route,
            arguments = listOf(navArgument("projectId") { type = NavType.StringType }),
            deepLinks = listOf(navDeepLink { uriPattern = "${DeepLink.SCHEME}://project/{projectId}" })
        ) { backStackEntry ->
            val projectId = backStackEntry.arguments?.getString("projectId") ?: ""
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            ProjectDetailScreen(
                viewModel = viewModel,
                projectId = projectId,
                onImportMarkdownRequested = {
                    navController.navigate(Screen.MarkdownImport.createRoute(projectId = projectId))
                },
                onNavigateBack = { navController.popBackStack() },
                onNavigateToTaskDetail = { taskId ->
                    navController.navigate(Screen.TaskDetail.createRoute(taskId))
                },
                onNavigateToTab = onNavigateToTab
            )
        }

        // ── Person Detail ────────────────────────────────────────────────────
        composable(
            route = Screen.PersonDetail.route,
            arguments = listOf(navArgument("personId") { type = NavType.StringType }),
            deepLinks = listOf(navDeepLink { uriPattern = "${DeepLink.SCHEME}://person/{personId}" })
        ) { backStackEntry ->
            val personId = backStackEntry.arguments?.getString("personId") ?: ""
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            PersonDetailScreen(
                viewModel = viewModel,
                personId = personId,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToTaskDetail = { taskId ->
                    navController.navigate(Screen.TaskDetail.createRoute(taskId))
                },
                onNavigateToPersonAnalytics = {
                    navController.navigate(Screen.PersonAnalytics.createRoute(personId))
                },
                onNavigateToTab = onNavigateToTab
            )
        }

        // ── Tag Detail ───────────────────────────────────────────────────────
        composable(
            route = Screen.PersonAnalytics.route,
            arguments = listOf(navArgument("personId") { type = NavType.StringType })
        ) { backStackEntry ->
            val personId = backStackEntry.arguments?.getString("personId") ?: ""
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            PersonAnalyticsScreen(
                viewModel = viewModel,
                personId = personId,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToTaskDetail = { taskId ->
                    navController.navigate(Screen.TaskDetail.createRoute(taskId))
                },
                onNavigateToTab = onNavigateToTab
            )
        }

        composable(Screen.StaffAnalytics.route) { backStackEntry ->
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            StaffAnalyticsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToPerson = { personId ->
                    navController.navigate(Screen.PersonAnalytics.createRoute(personId))
                },
                onNavigateToTab = onNavigateToTab
            )
        }

        composable(
            route = Screen.TagDetail.route,
            arguments = listOf(navArgument("tagId") { type = NavType.StringType }),
            deepLinks = listOf(navDeepLink { uriPattern = "${DeepLink.SCHEME}://tag/{tagId}" })
        ) { backStackEntry ->
            val tagId = backStackEntry.arguments?.getString("tagId") ?: ""
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            TagDetailScreen(
                viewModel = viewModel,
                tagId = tagId,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToTaskDetail = { taskId ->
                    navController.navigate(Screen.TaskDetail.createRoute(taskId))
                },
                onNavigateToTab = onNavigateToTab
            )
        }

        // ── List Detail ───────────────────────────────────────────────────────
        composable(
            route = Screen.ListDetail.route,
            arguments = listOf(navArgument("listId") { type = NavType.StringType }),
            deepLinks = listOf(navDeepLink { uriPattern = "${DeepLink.SCHEME}://list/{listId}" })
        ) { backStackEntry ->
            val listId = backStackEntry.arguments?.getString("listId") ?: ""
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            ListDetailScreen(
                viewModel = viewModel,
                listId = listId,
                onImportMarkdownRequested = {
                    navController.navigate(Screen.MarkdownImport.createRoute(listId = listId))
                },
                onNavigateBack = { navController.popBackStack() },
                onNavigateToTaskDetail = { taskId ->
                    navController.navigate(Screen.TaskDetail.createRoute(taskId))
                },
                onNavigateToTab = onNavigateToTab
            )
        }

        // ── Welcome / onboarding ─────────────────────────────────────────────
        composable(Screen.Welcome.route) { backStackEntry ->
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            WelcomeScreen(
                viewModel = viewModel,
                onFinish = {
                    viewModel.setHasSeenWelcome()
                    navController.popBackStack()
                }
            )
        }

        // ── Search ────────────────────────────────────────────────────────────
        composable(
            route = Screen.Search.route,
            arguments = listOf(navArgument("filters") { type = NavType.StringType; nullable = true; defaultValue = null })
        ) { backStackEntry ->
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            val initialFilters = backStackEntry.arguments?.getString("filters")?.let { Uri.decode(it) }
            SearchScreen(
                viewModel = viewModel,
                initialSmartFilterSet = initialFilters,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToTaskDetail = { taskId ->
                    navController.navigate(Screen.TaskDetail.createRoute(taskId))
                },
                onNavigateToTab = onNavigateToTab
            )
        }

        composable(
            route = Screen.MarkdownImport.route,
            arguments = listOf(
                navArgument("projectId") { type = NavType.StringType; defaultValue = "" },
                navArgument("listId") { type = NavType.StringType; defaultValue = "" }
            )
        ) { backStackEntry ->
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            com.mj.yata.ui.screen.markdownimport.MarkdownImportScreen(
                viewModel = viewModel,
                initialProjectId = backStackEntry.arguments?.getString("projectId")?.takeIf { it.isNotBlank() },
                initialListId = backStackEntry.arguments?.getString("listId")?.takeIf { it.isNotBlank() },
                onNavigateBack = { navController.popBackStack() },
                onImported = { projectId, listId ->
                    val destination = projectId?.let { Screen.ProjectDetail.createRoute(it) }
                        ?: listId?.let { Screen.ListDetail.createRoute(it) }
                        ?: Screen.Main.createRoute(1)
                    val previous = navController.previousBackStackEntry
                    val returningToDestination =
                        (projectId != null && previous?.destination?.route == Screen.ProjectDetail.route &&
                            previous.arguments?.getString("projectId") == projectId) ||
                        (projectId == null && previous?.destination?.route == Screen.ListDetail.route &&
                            previous.arguments?.getString("listId") == listId)
                    if (returningToDestination) {
                        navController.popBackStack()
                    } else {
                        navController.navigate(destination) {
                            popUpTo(Screen.MarkdownImport.route) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                }
            )
        }

        // ── Shared task import ──────────────────────────────────────────────
        composable(
            route = Screen.SharedTaskImport.route,
            arguments = listOf(navArgument("link") { type = NavType.StringType })
        ) { backStackEntry ->
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            val link = backStackEntry.arguments?.getString("link").orEmpty()
            com.mj.yata.ui.screen.sharedimport.SharedTaskImportScreen(
                viewModel = viewModel,
                link = link,
                taskTransferImporter = taskTransferImporter,
                onDismiss = { navController.popBackStack() },
                onImported = { result ->
                    Toast.makeText(
                        context,
                        context.resources.getQuantityString(
                            R.plurals.task_transfer_imported,
                            result.taskCount,
                            result.taskCount
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                    navController.navigate(Screen.Inbox.route) {
                        popUpTo(Screen.SharedTaskImport.route) { inclusive = true }
                    }
                }
            )
        }

        // ── Settings ─────────────────────────────────────────────────────────
        composable(Screen.Settings.route) { backStackEntry ->
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            SettingsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onExportRequested = onExportRequested,
                onImportRequested = onImportRequested,
                onImportPlainTextRequested = onImportPlainTextRequested,
                onImportMarkdownRequested = { navController.navigate(Screen.MarkdownImport.createRoute()) },
                onExportCsvRequested = onExportCsvRequested,
                onExportIcsRequested = onExportIcsRequested,
                onNavigateToTab = onNavigateToTab,
                onNavigateToTrash = { navController.navigate(Screen.Trash.route) },
                onNavigateToArchive = { navController.navigate(Screen.Archive.route) },
                onNavigateToWelcome = { navController.navigate(Screen.Welcome.route) },
                onNavigateToHelpAbout = { navController.navigate(Screen.HelpAbout.route) },
                onNavigateToCrashLog = { navController.navigate(Screen.CrashLog.route) },
                onNavigateToShareApp = { navController.navigate(Screen.ShareApp.route) },
                onNavigateToRemoteSync = { navController.navigate(Screen.RemoteSync.route) },
                onNavigateToHolidayCalendar = { navController.navigate(Screen.HolidayCalendar.route) },
                onNavigateToSettingsDestination = { destination ->
                    navController.navigate(Screen.SettingsSection.createRoute(destination.routeSegment))
                },
                onNavigateToSettingsSearch = { destination, target ->
                    navController.navigate(Screen.SettingsSection.createRoute(destination.routeSegment, target))
                }
            )
        }

        composable(
            route = Screen.SettingsSection.route,
            arguments = listOf(
                navArgument("section") { type = NavType.StringType },
                navArgument("target") { type = NavType.StringType; nullable = true; defaultValue = null }
            )
        ) { backStackEntry ->
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            val destination =
                SettingsDestination.fromRouteSegment(backStackEntry.arguments?.getString("section"))
            SettingsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onExportRequested = onExportRequested,
                onImportRequested = onImportRequested,
                onImportPlainTextRequested = onImportPlainTextRequested,
                onImportMarkdownRequested = { navController.navigate(Screen.MarkdownImport.createRoute()) },
                onExportCsvRequested = onExportCsvRequested,
                onExportIcsRequested = onExportIcsRequested,
                onNavigateToTab = onNavigateToTab,
                onNavigateToTrash = { navController.navigate(Screen.Trash.route) },
                onNavigateToArchive = { navController.navigate(Screen.Archive.route) },
                onNavigateToWelcome = { navController.navigate(Screen.Welcome.route) },
                onNavigateToHelpAbout = { navController.navigate(Screen.HelpAbout.route) },
                onNavigateToCrashLog = { navController.navigate(Screen.CrashLog.route) },
                onNavigateToShareApp = { navController.navigate(Screen.ShareApp.route) },
                onNavigateToRemoteSync = { navController.navigate(Screen.RemoteSync.route) },
                onNavigateToHolidayCalendar = { navController.navigate(Screen.HolidayCalendar.route) },
                settingsDestination = destination,
                settingsSearchTarget = backStackEntry.arguments?.getString("target")
            )
        }

        // -- Crash logs ------------------------------------------------------
        composable(Screen.CrashLog.route) { backStackEntry ->
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            com.mj.yata.ui.screen.crashlog.CrashLogScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        // -- Share app --------------------------------------------------------
        composable(Screen.ShareApp.route) {
            com.mj.yata.ui.screen.settings.ShareAppScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        // -- Help & About ----------------------------------------------------
        composable(Screen.HelpAbout.route) { backStackEntry ->
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            HelpAboutScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToTab = onNavigateToTab
            )
        }

        // ── Analytics ────────────────────────────────────────────────────────
        composable(Screen.Analytics.route) { backStackEntry ->
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            AnalyticsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToTab = onNavigateToTab,
                onNavigateToSearch = { filters ->
                    navController.navigate(Screen.Search.createRoute(filters))
                },
                onNavigateToProject = { projectId ->
                    navController.navigate(Screen.ProjectDetail.createRoute(projectId))
                },
                onNavigateToPerson = { personId ->
                    navController.navigate(Screen.PersonDetail.createRoute(personId))
                },
                onNavigateToTag = { tagId ->
                    navController.navigate(Screen.TagDetail.createRoute(tagId))
                },
                onNavigateToList = { listId ->
                    navController.navigate(Screen.ListDetail.createRoute(listId))
                },
                onNavigateToTaskDetail = { taskId ->
                    navController.navigate(Screen.TaskDetail.createRoute(taskId))
                }
            )
        }

        // ── Trash ────────────────────────────────────────────────────────────
        composable(Screen.Trash.route) { backStackEntry ->
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            TrashScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToTab = onNavigateToTab,
                onNavigateToTaskDetail = { taskId ->
                    navController.navigate(Screen.TaskDetail.createRoute(taskId))
                }
            )
        }

        // ── Archive ──────────────────────────────────────────────────────────
        composable(Screen.Archive.route) { backStackEntry ->
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            ArchiveScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToTab = onNavigateToTab,
                onNavigateToTaskDetail = { taskId ->
                    navController.navigate(Screen.TaskDetail.createRoute(taskId))
                }
            )
        }

        // -- Inbox / triage --------------------------------------------------
        composable(Screen.Inbox.route) { backStackEntry ->
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            InboxScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToTab = onNavigateToTab,
                onNavigateToTaskDetail = { taskId ->
                    navController.navigate(Screen.TaskDetail.createRoute(taskId))
                }
            )
        }

        // -- Recurring task manager -----------------------------------------
        composable(Screen.RecurringTasks.route) { backStackEntry ->
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            RecurringTasksScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToTab = onNavigateToTab,
                onNavigateToTaskDetail = { taskId ->
                    navController.navigate(Screen.TaskDetail.createRoute(taskId))
                }
            )
        }

        // ── Remote sync ──────────────────────────────────────────────────────
        composable(Screen.RemoteSync.route) { backStackEntry ->
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            RemoteSyncScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToSyncHistory = { navController.navigate(Screen.SyncHistory.route) }
            )
        }

        // ── Sync history ─────────────────────────────────────────────────────
        composable(Screen.SyncHistory.route) { backStackEntry ->
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            com.mj.yata.ui.screen.synchistory.SyncHistoryScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        // ── Next 10 Days ─────────────────────────────────────────────────────
        composable(Screen.NextDays.route) { backStackEntry ->
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            NextDaysScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToTaskDetail = { taskId ->
                    navController.navigate(Screen.TaskDetail.createRoute(taskId))
                },
                onNavigateToTab = onNavigateToTab
            )
        }

        // ── Custom holidays calendar ─────────────────────────────────────────
        composable(Screen.HolidayCalendar.route) { backStackEntry ->
            val viewModel: MainViewModel = backStackEntry.sharedViewModel(navController)
            com.mj.yata.ui.screen.holidaycalendar.HolidayCalendarScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}

@Composable
private fun NavBackStackEntry.sharedViewModel(navController: NavHostController): MainViewModel {
    val mainEntry = remember(this) {
        try {
            navController.getBackStackEntry(Screen.Main.route)
        } catch (e: Exception) {
            null
        }
    }
    return if (mainEntry != null) {
        hiltViewModel(mainEntry)
    } else {
        hiltViewModel()
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
