package com.second.railtrack

import android.animation.ValueAnimator
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.second.railtrack.ui.branding.RailTrackSplashScreen
import com.second.railtrack.ui.navigation.RailTrackNavigation
import com.second.railtrack.ui.theme.LocalRailwayTimeFormat
import com.second.railtrack.ui.theme.RailTrackTheme
import com.second.railtrack.ui.theme.ThemePreferences
import kotlinx.coroutines.delay

class RailTrackActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val showLaunchArtwork = savedInstanceState == null && ValueAnimator.areAnimatorsEnabled()
        var systemSplashExited by mutableStateOf(!showLaunchArtwork)
        if (showLaunchArtwork) {
            splashScreen.setOnExitAnimationListener { splashView ->
                splashView.remove()
                systemSplashExited = true
            }
        }

        setContent {
            val preferences = remember { ThemePreferences(applicationContext) }
            val settings = preferences.settings
            var showSplash by remember { mutableStateOf(showLaunchArtwork) }

            LaunchedEffect(systemSplashExited) {
                if (systemSplashExited && showSplash) {
                    delay(500)
                    showSplash = false
                }
            }

            CompositionLocalProvider(LocalRailwayTimeFormat provides settings.timeFormat) {
                RailTrackTheme(settings = settings) {
                    if (showSplash) {
                        RailTrackSplashScreen()
                    } else {
                        RailTrackNavigation(
                            themeSettings = settings,
                            onThemeModeSelected = preferences::setMode,
                            onThemePaletteSelected = preferences::setPalette,
                            onThemeStyleSelected = preferences::setStyle,
                            onTimeFormatSelected = preferences::setTimeFormat,
                            onThemeReset = preferences::reset
                        )
                    }
                }
            }
        }
    }
}
