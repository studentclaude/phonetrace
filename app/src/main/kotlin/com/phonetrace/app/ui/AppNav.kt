package com.phonetrace.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.phonetrace.app.R
import com.phonetrace.app.ui.screens.EventDetailScreen
import com.phonetrace.app.ui.screens.HomeScreen
import com.phonetrace.app.ui.screens.NightScreen
import com.phonetrace.app.ui.screens.OnboardingScreen
import com.phonetrace.app.ui.screens.ReportScreen
import com.phonetrace.app.ui.screens.SessionsScreen
import com.phonetrace.app.ui.screens.SettingsScreen
import com.phonetrace.app.ui.screens.StatsScreen
import com.phonetrace.app.ui.screens.TimelineScreen

object Routes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val NIGHT = "night"
    const val TIMELINE = "timeline"
    const val STATS = "stats"
    const val SETTINGS = "settings"
    const val SESSIONS = "sessions"
    const val EVENT = "event/{id}"
    const val REPORT = "report?start={start}&end={end}&session={session}"

    fun event(id: String) = "event/$id"
    fun report(start: Long, end: Long, session: String? = null) = "report?start=$start&end=$end&session=${session.orEmpty()}"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector?, val iconRes: Int?)

private val tabs = listOf(
    Tab(Routes.HOME, "Ana sayfa", Icons.Filled.Home, null),
    Tab(Routes.TIMELINE, "Zaman çizelgesi", Icons.AutoMirrored.Filled.List, null),
    Tab(Routes.NIGHT, "Gece", null, R.drawable.ic_moon),
    Tab(Routes.STATS, "İstatistik", null, R.drawable.ic_chart),
    Tab(Routes.SETTINGS, "Ayarlar", Icons.Filled.Settings, null),
)

@Composable
fun AppNav(startOnboarding: Boolean) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route
    Scaffold(
        bottomBar = {
            if (current in tabs.map { it.route }) {
                NavigationBar {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = current == t.route,
                            onClick = { nav.navigateTab(t.route) },
                            icon = {
                                if (t.icon != null) Icon(t.icon, contentDescription = null)
                                else Icon(painterResource(t.iconRes!!), contentDescription = null)
                            },
                            label = { Text(t.label, maxLines = 1) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = if (startOnboarding) Routes.ONBOARDING else Routes.HOME, modifier = Modifier.padding(padding)) {
            composable(Routes.ONBOARDING) {
                OnboardingScreen(onDone = {
                    nav.navigate(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } }
                })
            }
            composable(Routes.HOME) { HomeScreen(nav) }
            composable(Routes.NIGHT) { NightScreen(nav) }
            composable(Routes.TIMELINE) { TimelineScreen(nav) }
            composable(Routes.STATS) { StatsScreen() }
            composable(Routes.SETTINGS) { SettingsScreen() }
            composable(Routes.SESSIONS) { SessionsScreen(nav) }
            composable(Routes.EVENT, arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                EventDetailScreen(id = it.arguments?.getString("id").orEmpty(), onBack = { nav.popBackStack() })
            }
            composable(
                Routes.REPORT,
                arguments = listOf(
                    navArgument("start") { type = NavType.LongType },
                    navArgument("end") { type = NavType.LongType },
                    navArgument("session") { type = NavType.StringType; defaultValue = "" },
                ),
            ) {
                val a = it.arguments
                ReportScreen(
                    start = a?.getLong("start") ?: 0L,
                    end = a?.getLong("end") ?: 0L,
                    sessionId = a?.getString("session")?.takeIf { s -> s.isNotEmpty() },
                    nav = nav,
                )
            }
        }
    }
}

fun NavHostController.navigateTab(route: String) {
    navigate(route) {
        popUpTo(Routes.HOME) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
