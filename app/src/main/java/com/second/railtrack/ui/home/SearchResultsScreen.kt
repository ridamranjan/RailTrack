package com.second.railtrack.ui.home

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.second.railtrack.R
import com.second.railtrack.data.railway.RawRailwayResult
import com.second.railtrack.data.railway.RawRailwaySearch
import com.second.railtrack.ui.common.formatClockTime
import com.second.railtrack.ui.common.formatJourneyDate
import com.second.railtrack.ui.theme.LocalRailwayTimeFormat
import com.second.railtrack.ui.theme.ThemeText as Text
import java.io.File
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val LIVE_REFRESH_INTERVAL_MS = 120_000L
private const val MANUAL_COOLDOWN_MS = 60_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchResultsScreen(
    searchTitle: String,
    onBack: () -> Unit,
    trainNumber: String? = null,
    onTrainSelected: (String) -> Unit = {},
    lookup: suspend (RawRailwaySearch) -> RawRailwayResult
) {
    val context = LocalContext.current
    val railway = remember(context) { RawRailwaySearch(File(context.noBackupFilesDir, "railway-responses")) }
    var response by remember(searchTitle) { mutableStateOf<Result<RailwaySearchResult>?>(null) }
    LaunchedEffect(searchTitle, railway) {
        response = try {
            val raw = lookup(railway)
            val result = withContext(Dispatchers.Default) { raw.toSearchResult() }
            Result.success(result ?: throw IOException("Train results are unavailable."))
        } catch (error: IOException) {
            Result.failure(error)
        }
    }
    val result = response?.getOrNull()
    val train = result as? RailwaySearchResult.Train
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val manualRefresh = remember(searchTitle) { Channel<Unit>(Channel.CONFLATED) }
    var lastManualRefresh by rememberSaveable(searchTitle) { mutableLongStateOf(-MANUAL_COOLDOWN_MS) }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var isRefreshing by remember(searchTitle) { mutableStateOf(false) }
    var refreshError by remember(searchTitle) { mutableStateOf<String?>(null) }
    val cooldown = (lastManualRefresh + MANUAL_COOLDOWN_MS - now).coerceIn(0, MANUAL_COOLDOWN_MS)
    LaunchedEffect(lastManualRefresh) {
        val availableAt = lastManualRefresh + MANUAL_COOLDOWN_MS
        now = SystemClock.elapsedRealtime()
        while (now < availableAt) {
            delay((availableAt - now).coerceAtMost(1_000))
            now = SystemClock.elapsedRealtime()
        }
    }
    val trackingReady = train != null
    var checkedOpeningReport by rememberSaveable(searchTitle) { mutableStateOf(false) }
    LaunchedEffect(trainNumber, trackingReady, lifecycle, railway) {
        if (trainNumber == null || !trackingReady) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val report = (response?.getOrNull() as? RailwaySearchResult.Train)?.live?.lastUpdated
            val refreshNow = !checkedOpeningReport && trackingReportTime(report)?.let {
                !it.isAfter(Instant.now().minusSeconds(300))
            } == true
            checkedOpeningReport = true
            var nextRefresh = SystemClock.elapsedRealtime() + if (refreshNow) 0L else LIVE_REFRESH_INTERVAL_MS
            while (true) {
                withTimeoutOrNull((nextRefresh - SystemClock.elapsedRealtime()).coerceAtLeast(1)) {
                    manualRefresh.receive()
                }
                nextRefresh = SystemClock.elapsedRealtime() + LIVE_REFRESH_INTERVAL_MS
                isRefreshing = true
                refreshError = null
                try {
                    val raw = railway.train(trainNumber, refreshLive = true)
                    val previousTrain = response?.getOrNull() as? RailwaySearchResult.Train
                    val updated = withContext(Dispatchers.Default) { raw.toSearchResult(previousTrain) }
                    if (raw.live != null && updated is RailwaySearchResult.Train) {
                        response = Result.success(updated)
                    } else {
                        refreshError = raw.note ?: "Live position could not be refreshed."
                    }
                } catch (error: IOException) {
                    refreshError = error.message ?: "Live position could not be refreshed."
                } finally {
                    isRefreshing = false
                }
            }
        }
    }
    val title = train?.journey?.name?.let { name ->
        listOfNotNull(train.journey.number, name).joinToString(" ")
    } ?: searchTitle
    val timelineScroll = rememberLazyListState()
    var expandedGroups by rememberSaveable(searchTitle) { mutableStateOf(intArrayOf()) }
    var showMap by rememberSaveable(searchTitle) { mutableStateOf(false) }
    var expandedFooter by rememberSaveable(searchTitle) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    fun navigateBack() {
        when {
            expandedFooter -> expandedFooter = false
            showMap -> showMap = false
            else -> onBack()
        }
    }
    BackHandler(enabled = expandedFooter || showMap) { navigateBack() }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(title, modifier = Modifier.semantics { heading() })
                        train?.originDate?.let { runDate ->
                            Text(
                                formatJourneyDate(runDate),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = ::navigateBack) {
                        Icon(painterResource(R.drawable.ic_pnr_back), contentDescription = "Back")
                    }
                },
                actions = {
                    if (train != null) {
                        TextButton(onClick = { showMap = !showMap }) {
                            Text(if (showMap) "Timeline" else "Map")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface)
            )
        },
        bottomBar = {
            if (train != null) {
                TrainTrackingFooter(
                    train = train,
                    expanded = expandedFooter,
                    onExpansionChanged = { expandedFooter = it },
                    isRefreshing = isRefreshing,
                    cooldownSeconds = ((cooldown + 999) / 1_000).toInt(),
                    refreshError = refreshError,
                    onRefresh = {
                        val clickedAt = SystemClock.elapsedRealtime()
                        if (!isRefreshing && clickedAt - lastManualRefresh >= MANUAL_COOLDOWN_MS) {
                            now = clickedAt
                            lastManualRefresh = clickedAt
                            manualRefresh.trySend(Unit)
                        }
                    }
                )
            }
        }
    ) { padding ->
        val body = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
        when (result) {
            is RailwaySearchResult.Train -> {
                if (showMap) {
                    TrainRouteMapCard(result, body.padding(12.dp))
                } else {
                    TrainTimeline(
                        train = result,
                        listState = timelineScroll,
                        expandedGroups = expandedGroups,
                        onToggleGroup = { group ->
                            expandedGroups = if (group in expandedGroups) {
                                expandedGroups.filter { it != group }.toIntArray()
                            } else {
                                expandedGroups + group
                            }
                        },
                        modifier = body
                    )
                }
            }
            is RailwaySearchResult.Between -> LazyColumn(
                modifier = body,
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (result.trains.isEmpty()) {
                    item { Text("No trains found between these stations.") }
                } else {
                    items(result.trains) { journey -> JourneyCard(journey, onTrainSelected) }
                }
            }
            null -> Box(body.padding(24.dp), contentAlignment = Alignment.Center) {
                if (response == null) CircularProgressIndicator()
                else Text(
                    response?.exceptionOrNull()?.message ?: "Railway search is temporarily unavailable.",
                    color = colors.error
                )
            }
        }
    }
}

@Composable
private fun JourneyCard(journey: TrainJourney, onTrainSelected: (String) -> Unit) {
    val typography = MaterialTheme.typography
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    val trainNumber = journey.number?.trim()?.takeIf { it.length == 5 && it.all { digit -> digit in '0'..'9' } }
    OutlinedCard(
        onClick = { trainNumber?.let(onTrainSelected) },
        enabled = trainNumber != null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(journey.name ?: "Train ${journey.number}", style = typography.titleMedium)
            val number = journey.number?.takeIf { journey.name != null }?.let { "Train $it" }
            val description = listOfNotNull(number, journey.type, journey.duration)
            if (description.isNotEmpty()) {
                Text(description.joinToString(" · "), style = typography.bodySmall, color = secondary)
            }
            HorizontalDivider()
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                JourneyTime("Departs", journey.departure, Modifier.weight(1f))
                JourneyTime("Arrives", journey.arrival, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun JourneyTime(label: String, station: JourneyStation, modifier: Modifier) {
    val typography = MaterialTheme.typography
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = typography.labelMedium, color = secondary)
        Text(formatClockTime(station.time, LocalRailwayTimeFormat.current) ?: "—", style = typography.titleMedium)
        station.label?.let { Text(it, style = typography.bodySmall, color = secondary) }
    }
}
