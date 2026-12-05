package com.second.railtrack.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.second.railtrack.R
import com.second.railtrack.data.railway.RawRailwayResult
import com.second.railtrack.data.railway.RawRailwaySearch
import com.second.railtrack.ui.theme.PnrAccentSurface
import com.second.railtrack.ui.theme.RailTrackTheme
import com.second.railtrack.ui.theme.ThemeText as Text
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    onSettingsClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val railwaySearch = remember(context) { RawRailwaySearch(File(context.noBackupFilesDir, "railway-responses")) }
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf<RawSearchState?>(null) }
    var searchJob by remember { mutableStateOf<Job?>(null) }

    fun search(title: String, lookup: suspend () -> RawRailwayResult) {
        searchJob?.cancel()
        dialog = RawSearchState(title)
        searchJob = scope.launch {
            dialog = try {
                RawSearchState(title, result = lookup())
            } catch (error: IOException) {
                RawSearchState(title, error = error.message ?: "Railway search is temporarily unavailable.")
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentColor = scheme.onBackground,
        topBar = { HomeHeader() },
        bottomBar = {
            HomeBottomBar(onSettingsClick = onSettingsClick)
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)
        ) {
            item(key = "home_search") {
                HomeSearch(
                    onTrainSearch = { number -> search("Train $number") { railwaySearch.train(number) } },
                    onStationSearch = { from, to -> search("$from → $to") { railwaySearch.between(from, to) } },
                    onInvalidSearch = { message -> scope.launch { snackbarHostState.showSnackbar(message) } }
                )
            }
        }
    }

    dialog?.let { state ->
        RawSearchDialog(state) {
            searchJob?.cancel()
            dialog = null
        }
    }
}

@Composable
private fun HomeHeader() {
    val scheme = MaterialTheme.colorScheme

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = 14.dp,
                bottom = 8.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PnrAccentSurface(
            modifier = Modifier.fillMaxWidth(),
            backgroundColor = scheme.primaryContainer,
            foregroundColor = scheme.onPrimaryContainer,
            shape = RoundedCornerShape(15.dp),
            strength = 1.2f,
            border = BorderStroke(
                1.dp,
                scheme.primary.copy(alpha = 0.20f)
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "RailTrack",
                    style = MaterialTheme.typography.titleMedium,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onPrimaryContainer
                )
            }
        }
    }
}

@Composable
private fun HomeBottomBar(onSettingsClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 16.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HomeSettingsButton(onClick = onSettingsClick)
    }
}

@Composable
private fun HomeSettingsButton(onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme

    PnrAccentSurface(
        modifier = Modifier.size(48.dp),
        backgroundColor = scheme.secondaryContainer,
        foregroundColor = scheme.onSecondaryContainer,
        shape = RoundedCornerShape(15.dp),
        border = BorderStroke(
            1.dp,
            scheme.secondary.copy(alpha = 0.20f)
        )
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.fillMaxSize()
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_pnr_settings),
                contentDescription = "Settings",
                tint = scheme.onSecondaryContainer,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
    RailTrackTheme {
        HomeScreen()
    }
}
