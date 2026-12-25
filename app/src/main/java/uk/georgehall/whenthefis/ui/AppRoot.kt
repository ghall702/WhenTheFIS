package uk.georgehall.whenthefis.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import uk.georgehall.whenthefis.ui.auth.AuthScreen
import uk.georgehall.whenthefis.ui.calendar.CalendarScreen
import uk.georgehall.whenthefis.ui.copilot.CopilotScreen
import uk.georgehall.whenthefis.ui.notifications.NotificationsScreen
import uk.georgehall.whenthefis.ui.settings.SettingsScreen
import uk.georgehall.whenthefis.ui.tasks.TaskDetailScreen
import uk.georgehall.whenthefis.ui.tasks.TaskEditorScreen
import uk.georgehall.whenthefis.ui.tasks.TasksScreen
import uk.georgehall.whenthefis.ui.theme.Aurora
import uk.georgehall.whenthefis.ui.theme.themedBackground
import uk.georgehall.whenthefis.ui.today.TodayScreen

val LocalSnackbar = staticCompositionLocalOf<SnackbarHostState> { error("no snackbar") }

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    Today("today", "Today", Icons.Rounded.CheckCircle),
    Calendar("calendar", "Calendar", Icons.Rounded.CalendarMonth),
    GoodStuff("goodstuff", "Good Stuff", Icons.Rounded.Favorite),
    Tasks("tasks", "Tasks", Icons.AutoMirrored.Rounded.FormatListBulleted),
    Copilot("copilot", "Copilot", Icons.Rounded.AutoAwesome),
    Settings("settings", "Settings", Icons.Rounded.Settings),
}

object Routes {
    fun task(id: String, date: String?) = "task/$id" + (date?.let { "?date=$it" } ?: "")
    fun edit(id: String? = null, date: String? = null) =
        listOfNotNull(id?.let { "id=$it" }, date?.let { "date=$it" }).joinToString("&").let { if (it.isEmpty()) "edit" else "edit?$it" }
    /** A new appointment already in The Good Stuff. */
    const val NEW_GOOD_STUFF = "edit?good=1"
    const val NOTIFICATIONS = "notifications"
    const val ARCHIVE = "archive"
    const val KITCHEN = "kitchen"
    const val SLIDESHOW = "slideshow"
}

@Composable
fun AppRoot(vm: AppViewModel) {
    val signedIn by vm.signedIn.collectAsStateWithLifecycle()
    val expired by vm.sessionExpired.collectAsStateWithLifecycle()
    val updateRequired by vm.updateRequired.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    CompositionLocalProvider(LocalSnackbar provides snackbar) {
        Box(Modifier.fillMaxSize().themedBackground()) {
            if (!signedIn) AuthScreen(onSignedIn = vm::onSignedIn, expired = expired)
            else MainShell(vm, snackbar)
        }
    }
    val updateState by vm.updateState.collectAsStateWithLifecycle()
    uk.georgehall.whenthefis.ui.update.UpdateDialog(updateState, vm.updater, onInstall = vm::installUpdate, onLater = vm::dismissUpdate)
    // Server says this build is too old but no newer APK was found (offline, or not published yet).
    if (updateRequired && !vm.updater.shouldPrompt(updateState)) AlertDialog(
        onDismissRequest = {},
        confirmButton = { TextButton(onClick = vm::checkForUpdate) { Text("Check again") } },
        title = { Text("Update needed") },
        text = { Text("This version of the app is too old for the server. Check for an update, or download the latest APK from GitHub.") },
    )
}

@Composable
private fun MainShell(vm: AppViewModel, snackbar: SnackbarHostState) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val showBar = Tab.entries.any { it.route == route }
    // The Good Stuff tab only appears once the server says it's switched on.
    val goodStuffOn by vm.goodStuffOn.collectAsStateWithLifecycle()
    val tabs = Tab.entries.filter { it != Tab.GoodStuff || goodStuffOn }
    val link by vm.link.collectAsStateWithLifecycle()

    // Android 13+ blocks every notification until the app asks. Ask once, as soon as someone is signed in,
    // rather than waiting for them to find Settings.
    val askNotifications = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { vm.onNotificationPermission(it) }
    LaunchedEffect(Unit) {
        if (vm.shouldAskNotificationPermission()) askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    LaunchedEffect(link) {
        when (val l = link ?: return@LaunchedEffect) {
            is Link.Task -> nav.navigate(Routes.task(l.id, l.date)) { launchSingleTop = true }
            Link.Notifications -> nav.navigate(Routes.NOTIFICATIONS) { launchSingleTop = true }
            Link.Today -> nav.switchTab(Tab.Today.route)
            Link.NewTask -> nav.navigate(Routes.edit()) { launchSingleTop = true }
        }
        vm.consumeLink()
    }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            AnimatedVisibility(showBar, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                NavigationBar(containerColor = Aurora.Card.copy(alpha = .97f), tonalElevation = 0.dp) {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = route == t.route,
                            onClick = { nav.switchTab(t.route) },
                            icon = { Icon(t.icon, null) },
                            label = { Text(t.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Aurora.Violet, selectedTextColor = Aurora.Violet,
                                indicatorColor = Aurora.VioletWash, unselectedIconColor = Aurora.Muted, unselectedTextColor = Aurora.Muted,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        val tabRoutes = remember { Tab.entries.map { it.route }.toSet() }
        fun androidx.compose.animation.AnimatedContentTransitionScope<androidx.navigation.NavBackStackEntry>.betweenTabs() =
            initialState.destination.route in tabRoutes && targetState.destination.route in tabRoutes
        NavHost(
            nav, startDestination = Tab.Today.route, modifier = Modifier.fillMaxWidth().padding(padding),
            enterTransition = { if (betweenTabs()) uk.georgehall.whenthefis.ui.theme.Motion.tabEnter else uk.georgehall.whenthefis.ui.theme.Motion.push(this) },
            exitTransition = { if (betweenTabs()) uk.georgehall.whenthefis.ui.theme.Motion.tabExit else uk.georgehall.whenthefis.ui.theme.Motion.pushExit(this) },
            popEnterTransition = { if (betweenTabs()) uk.georgehall.whenthefis.ui.theme.Motion.tabEnter else uk.georgehall.whenthefis.ui.theme.Motion.pop(this) },
            popExitTransition = { if (betweenTabs()) uk.georgehall.whenthefis.ui.theme.Motion.tabExit else uk.georgehall.whenthefis.ui.theme.Motion.popExit(this) },
        ) {
            composable(Tab.Today.route) {
                TodayScreen(
                    onOpenTask = { nav.navigate(Routes.task(it.taskId, it.dueDate)) },
                    onAdd = { nav.navigate(Routes.edit(date = it)) },
                    onNotifications = { nav.navigate(Routes.NOTIFICATIONS) },
                    onKitchen = { nav.navigate(Routes.KITCHEN) { launchSingleTop = true } },
                )
            }
            composable(Tab.Calendar.route) {
                CalendarScreen(onOpenTask = { nav.navigate(Routes.task(it.taskId, it.dueDate)) }, onAdd = { nav.navigate(Routes.edit(date = it)) })
            }
            composable(Tab.GoodStuff.route) {
                uk.georgehall.whenthefis.ui.goodstuff.GoodStuffScreen(
                    onOpenPlan = { id, date -> nav.navigate(Routes.task(id, date)) },
                    onPlanSomething = { nav.navigate(Routes.NEW_GOOD_STUFF) },
                )
            }
            composable(Tab.Tasks.route) {
                TasksScreen(onOpen = { nav.navigate(Routes.task(it, null)) }, onAdd = { nav.navigate(Routes.edit()) }, onArchive = { nav.navigate(Routes.ARCHIVE) })
            }
            composable(Tab.Copilot.route) { CopilotScreen() }
            composable(Tab.Settings.route) { SettingsScreen(onLogout = vm::logout, onKitchen = { nav.navigate(Routes.KITCHEN) { launchSingleTop = true } }, onSlideshow = { nav.navigate(Routes.SLIDESHOW) }) }
            composable(
                "task/{id}?date={date}",
                arguments = listOf(navArgument("id") { type = NavType.StringType }, navArgument("date") { type = NavType.StringType; nullable = true; defaultValue = null }),
            ) {
                TaskDetailScreen(onBack = { nav.popBackStack() }, onEdit = { id -> nav.navigate(Routes.edit(id)) })
            }
            composable(
                "edit?id={id}&date={date}&good={good}",
                arguments = listOf(
                    navArgument("good") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("date") { type = NavType.StringType; nullable = true; defaultValue = null },
                ),
            ) {
                TaskEditorScreen(onDone = { nav.popBackStack() })
            }
            composable(Routes.KITCHEN) {
                uk.georgehall.whenthefis.ui.kitchen.KitchenScreen(onBack = { nav.popBackStack() })
            }
            composable(Routes.SLIDESHOW) { uk.georgehall.whenthefis.ui.slideshow.SlideshowScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.ARCHIVE) {
                uk.georgehall.whenthefis.ui.archive.ArchiveScreen(onBack = { nav.popBackStack() }, onOpen = { id, date -> nav.navigate(Routes.task(id, date)) })
            }
            composable(Routes.NOTIFICATIONS) {
                NotificationsScreen(onBack = { nav.popBackStack() }, onOpen = { id, date -> nav.navigate(Routes.task(id, date)) })
            }
        }
    }
}

private fun NavHostController.switchTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}
