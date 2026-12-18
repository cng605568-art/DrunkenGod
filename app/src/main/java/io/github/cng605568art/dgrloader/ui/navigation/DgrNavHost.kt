package io.github.cng605568art.dgrloader.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.cng605568art.dgrloader.ui.home.HomeScreen
import io.github.cng605568art.dgrloader.ui.hud.HudEditorScreen
import io.github.cng605568art.dgrloader.ui.logs.LogScreen
import io.github.cng605568art.dgrloader.ui.settings.SettingsScreen

object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val HUD_EDITOR = "hud_editor"
    const val LOGS = "logs"
}

@Composable
fun DgrNavHost() {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                onOpenSettings = { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                onOpenHudEditor = { navController.navigate(Routes.HUD_EDITOR) { launchSingleTop = true } },
                onOpenLogs = { navController.navigate(Routes.LOGS) { launchSingleTop = true } },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onOpenHudEditor = { navController.navigate(Routes.HUD_EDITOR) { launchSingleTop = true } },
            )
        }
        composable(Routes.HUD_EDITOR) {
            HudEditorScreen(onBack = { navController.popBackStack() })
        }
        composable(Routes.LOGS) {
            LogScreen(onBack = { navController.popBackStack() })
        }
    }
}
