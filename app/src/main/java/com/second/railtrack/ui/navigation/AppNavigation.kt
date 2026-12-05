package com.second.railtrack.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.second.railtrack.domain.model.PnrInfo
import com.second.railtrack.ui.details.DetailsScreen
import com.second.railtrack.ui.home.HomeScreen
import com.second.railtrack.ui.legal.PoliciesScreen
import com.second.railtrack.ui.settings.SettingsScreen
import com.second.railtrack.ui.settings.StorageSettingsActions
import com.second.railtrack.ui.state.PnrStorageState
import com.second.railtrack.ui.storage.PnrStorageScreen
import com.second.railtrack.ui.storage.StorageScreenActions
import com.second.railtrack.ui.storage.StorageScreenMode
import com.second.railtrack.ui.theme.AppScreenBackground
import com.second.railtrack.ui.theme.AppThemeMode
import com.second.railtrack.ui.theme.AppThemePalette
import com.second.railtrack.ui.theme.AppThemeStyle
import com.second.railtrack.ui.theme.AppTimeFormat
import com.second.railtrack.ui.theme.PnrScreenType
import com.second.railtrack.ui.theme.ThemeSettings

internal object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val POLICIES = "policies"
    const val ARCHIVE = "archive"
    const val BIN = "bin"
    const val DETAILS_ARG = "pnr"
    const val DETAILS = "details/{$DETAILS_ARG}"

    fun details(pnr: String): String = "details/${android.net.Uri.encode(pnr)}"
}

@Composable
fun AppNavigation(
    themeSettings: ThemeSettings,
    onThemeModeSelected: (AppThemeMode) -> Unit,
    onThemePaletteSelected: (AppThemePalette) -> Unit,
    onThemeStyleSelected: (AppThemeStyle) -> Unit,
    onTimeFormatSelected: (AppTimeFormat) -> Unit,
    onThemeReset: () -> Unit,
    pnrs: List<PnrInfo> = emptyList()
) {
    val navController = rememberNavController()
    val goBack: () -> Unit = { navController.popBackStack() }

    NavHost(
        navController = navController,
        startDestination = Routes.HOME,
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
        popEnterTransition = { EnterTransition.None },
        popExitTransition = { ExitTransition.None },
        predictivePopEnterTransition = { EnterTransition.None },
        predictivePopExitTransition = { ExitTransition.None }
    ) {
        composable(Routes.HOME) {
            AppScreenBackground(screen = PnrScreenType.HOME) {
                HomeScreen(
                    onSettingsClick = { navController.navigate(Routes.SETTINGS) }
                )
            }
        }

        composable(
            route = Routes.DETAILS,
            arguments = listOf(navArgument(Routes.DETAILS_ARG) { type = NavType.StringType })
        ) { entry ->
            val pnrNumber = entry.arguments?.getString(Routes.DETAILS_ARG)
            AppScreenBackground(screen = PnrScreenType.DETAILS) {
                DetailsScreen(
                    pnr = pnrs.firstOrNull { it.pnrNumber == pnrNumber },
                    isRefreshing = false,
                    onRefresh = {},
                    onDelete = {},
                    onBack = goBack
                )
            }
        }

        composable(Routes.SETTINGS) {
            AppScreenBackground(screen = PnrScreenType.SETTINGS) {
                SettingsScreen(
                    settings = themeSettings,
                    onModeSelected = onThemeModeSelected,
                    onPaletteSelected = onThemePaletteSelected,
                    onStyleSelected = onThemeStyleSelected,
                    onTimeFormatSelected = onTimeFormatSelected,
                    onReset = onThemeReset,
                    onBack = goBack,
                    onPoliciesClick = { navController.navigate(Routes.POLICIES) },
                    storage = StorageSettingsActions(
                        onArchive = { navController.navigate(Routes.ARCHIVE) },
                        onBin = { navController.navigate(Routes.BIN) }
                    )
                )
            }
        }

        composable(Routes.POLICIES) {
            AppScreenBackground(screen = PnrScreenType.SETTINGS) {
                PoliciesScreen(onBack = goBack)
            }
        }

        composable(Routes.ARCHIVE) { EmptyStorageScreen(StorageScreenMode.ARCHIVE, goBack) }
        composable(Routes.BIN) { EmptyStorageScreen(StorageScreenMode.BIN, goBack) }
    }
}

@Composable
private fun EmptyStorageScreen(mode: StorageScreenMode, onBack: () -> Unit) {
    AppScreenBackground(screen = PnrScreenType.HOME) {
        PnrStorageScreen(
            mode = mode,
            state = PnrStorageState(isLoading = false),
            actions = StorageScreenActions(
                onBack = onBack,
                onRetry = {},
                onRecover = {},
                onConfirmRemove = {},
                onConfirmClearBin = {},
                onRetentionSelected = null,
                onFeedbackShown = { _, _ -> }
            )
        )
    }
}
