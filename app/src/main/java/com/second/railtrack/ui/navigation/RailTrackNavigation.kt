package com.second.railtrack.ui.navigation

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.second.railtrack.domain.model.PnrInfo
import com.second.railtrack.ui.details.DetailsScreen
import com.second.railtrack.ui.home.HomeScreen
import com.second.railtrack.ui.home.SearchResultsScreen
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
import com.second.railtrack.ui.theme.RailTrackTheme
import com.second.railtrack.ui.theme.ThemeSettings
import com.second.railtrack.ui.theme.isDarkAppearance

internal object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val POLICIES = "policies"
    const val ARCHIVE = "archive"
    const val BIN = "bin"
    const val DETAILS_ARG = "pnr"
    const val DETAILS = "details/{$DETAILS_ARG}"
    const val TRAIN_RESULTS = "search/train/{number}"
    const val STATION_RESULTS = "search/between/{from}/{to}"

    fun details(pnr: String): String = "details/${android.net.Uri.encode(pnr)}"
    fun trainResults(number: String): String = "search/train/$number"
    fun stationResults(from: String, to: String): String = "search/between/$from/$to"
}

@Composable
fun RailTrackNavigation(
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
    val openTrain: (String) -> Unit = { number ->
        navController.navigate(Routes.trainResults(number)) { launchSingleTop = true }
    }
    val entry by navController.currentBackStackEntryAsState()
    val lightBars = entry?.destination?.route != Routes.TRAIN_RESULTS &&
        !isDarkAppearance(themeSettings.mode, isSystemInDarkTheme())
    val window = LocalActivity.current?.window
    val view = LocalView.current
    SideEffect {
        window?.let {
            val controller = WindowCompat.getInsetsController(it, view)
            controller.isAppearanceLightStatusBars = lightBars
            controller.isAppearanceLightNavigationBars = lightBars
        }
    }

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
                    onSettingsClick = { navController.navigate(Routes.SETTINGS) },
                    onTrainSearch = openTrain,
                    onStationSearch = { from, to ->
                        navController.navigate(Routes.stationResults(from, to)) { launchSingleTop = true }
                    }
                )
            }
        }

        composable(Routes.TRAIN_RESULTS) { entry ->
            val number = requireNotNull(entry.arguments?.getString("number"))
            RailTrackTheme(themeSettings.copy(mode = AppThemeMode.AMOLED, style = AppThemeStyle.SIMPLIFIED)) {
                SearchResultsScreen("Train $number", onBack = goBack, trainNumber = number) { railway -> railway.train(number) }
            }
        }

        composable(Routes.STATION_RESULTS) { entry ->
            val from = requireNotNull(entry.arguments?.getString("from"))
            val to = requireNotNull(entry.arguments?.getString("to"))
            AppScreenBackground(screen = PnrScreenType.HOME) {
                SearchResultsScreen("$from → $to", onBack = goBack, onTrainSelected = openTrain) { railway ->
                    railway.between(from, to)
                }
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
