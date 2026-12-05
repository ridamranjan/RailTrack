package com.second.railtrack.ui.home

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.second.railtrack.R
import com.second.railtrack.ui.common.formatClockTime
import com.second.railtrack.ui.theme.LocalRailwayTimeFormat
import com.second.railtrack.ui.theme.ThemeText as Text
import java.text.NumberFormat
import java.time.Instant
import kotlinx.coroutines.delay

@Composable
internal fun TrainTrackingFooter(
    train: RailwaySearchResult.Train,
    expanded: Boolean,
    onExpansionChanged: (Boolean) -> Unit,
    isRefreshing: Boolean,
    cooldownSeconds: Int,
    refreshError: String?,
    onRefresh: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val live = train.live
    val reportTime = remember(live?.lastUpdated) { trackingReportTime(live?.lastUpdated) }
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(reportTime) {
        if (reportTime == null) return@LaunchedEffect
        while (true) {
            now = Instant.now()
            delay(15_000)
        }
    }
    val station = live?.station?.let { it.name ?: it.code }
    val status = if (station != null && reportTime != null &&
        live.journeyStatus?.lowercase() !in setOf("not started", "yet to start", "cancelled", "canceled")
    ) {
        "Arrived $station"
    } else {
        live?.summary ?: live?.journeyStatus ?: train.note ?: "Live station unavailable"
    }
    val updated = reportTime?.let { trackingUpdateAge(it, now) }
        ?: live?.lastUpdated?.let { "Updated $it" }

    var dragOffset by remember { mutableFloatStateOf(0f) }
    val dragState = rememberDraggableState { dragOffset += it }
    val threshold = with(LocalDensity.current) { 24.dp.toPx() }
    Surface(
        color = colors.surface,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shape = MaterialTheme.shapes.large.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp))
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().animateContentSize()) {
            Column(
                Modifier.fillMaxWidth().draggable(
                    state = dragState,
                    orientation = Orientation.Vertical,
                    onDragStarted = { dragOffset = 0f },
                    onDragStopped = {
                        if (dragOffset < -threshold) onExpansionChanged(true)
                        if (dragOffset > threshold) onExpansionChanged(false)
                    }
                )
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(32.dp)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = if (expanded) "Collapse journey progress" else "Expand journey progress"
                        ) { onExpansionChanged(!expanded) }
                        .semantics {
                            contentDescription = "Journey progress"
                            stateDescription = if (expanded) "Expanded" else "Collapsed"
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.size(width = 38.dp, height = 4.dp).background(colors.primary, CircleShape))
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(status, style = typography.titleMedium)
                        updated?.let { Text(it, style = typography.bodySmall, color = colors.onSurfaceVariant) }
                        refreshError?.let {
                            Text(it, style = typography.bodySmall, color = colors.error, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FilledIconButton(onClick = onRefresh, enabled = !isRefreshing && cooldownSeconds == 0) {
                            if (isRefreshing) {
                                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    painterResource(R.drawable.ic_train_refresh),
                                    modifier = Modifier.size(26.dp),
                                    contentDescription = if (cooldownSeconds == 0) "Refresh live location"
                                        else "Refresh available in $cooldownSeconds seconds"
                                )
                            }
                        }
                        if (cooldownSeconds > 0) {
                            Text("${cooldownSeconds}s", style = typography.labelSmall, color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
            if (expanded) {
                val maxProgressHeight = (LocalConfiguration.current.screenHeightDp * 0.55f).dp
                TrackingProgressContent(
                    train,
                    Modifier.heightIn(max = maxProgressHeight).verticalScroll(rememberScrollState())
                )
            }
        }
    }
}

@Composable
private fun TrackingProgressContent(train: RailwaySearchResult.Train, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val progress = train.trackingProgress
    val origin = train.journey.departure
    val destination = train.journey.arrival
    val numbers = remember { NumberFormat.getIntegerInstance() }
    Column(
        modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HorizontalDivider()
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = colors.surfaceContainerLow,
            contentColor = colors.onSurface,
            border = BorderStroke(1.dp, colors.outlineVariant)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                    color = colors.surfaceContainerHigh,
                    contentColor = colors.onSurface,
                    border = BorderStroke(1.dp, colors.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text(origin.name ?: origin.code ?: "Start", Modifier.weight(1f), style = typography.titleSmall)
                            Text(
                                destination.name ?: destination.code ?: "End",
                                Modifier.weight(1f),
                                style = typography.titleSmall,
                                textAlign = TextAlign.End
                            )
                        }
                        val distance = progress.totalKm?.let { total ->
                            val covered = progress.distanceKm
                            if (covered == null) "${numbers.format(total)} km total"
                            else "${numbers.format(covered)} / ${numbers.format(total)} km"
                        } ?: progress.distanceKm?.let { "${numbers.format(it)} km travelled" }
                        distance?.let { Text(it, style = typography.bodySmall, color = colors.onSurfaceVariant) }
                        LinearProgressIndicator(
                            progress = { progress.fraction?.toFloat() ?: 0f },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        shape = MaterialTheme.shapes.small,
                        color = colors.surfaceContainerHigh,
                        contentColor = colors.onSurface,
                        border = BorderStroke(1.dp, colors.outlineVariant)
                    ) {
                        ArrivalPartition("Next stop", progress.nextStop, Modifier.padding(12.dp))
                    }
                    Surface(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        shape = MaterialTheme.shapes.small,
                        color = colors.surfaceContainerHigh,
                        contentColor = colors.onSurface,
                        border = BorderStroke(1.dp, colors.outlineVariant)
                    ) {
                        ArrivalPartition("To reach", progress.destination, Modifier.padding(12.dp))
                    }
                }
                val delay = train.totalDelayMinutes
                val delayText = when {
                    delay == null -> "Delay unavailable"
                    delay <= 0 -> "No Delay"
                    delay < 60 -> "Total delay · $delay min"
                    else -> "Total delay · ${delay / 60}h ${delay % 60}m"
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                    color = LateTimeColor.copy(alpha = 0.14f),
                    contentColor = LateTimeColor
                ) {
                    Text(
                        delayText,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                        style = typography.labelMedium,
                        color = LateTimeColor,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun ArrivalPartition(heading: String, arrival: TrackingArrival?, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val timeFormat = LocalRailwayTimeFormat.current
    val distance = arrival?.remainingKm?.let {
        "${NumberFormat.getIntegerInstance().format(it)} km left"
    }
    val timing = arrival?.timing
    val expected = formatClockTime((timing?.expected ?: timing?.actual ?: timing?.scheduled)?.timelineClockText(), timeFormat)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(heading, style = typography.labelMedium, color = colors.primary)
        Text(arrival?.name ?: "—", style = typography.titleSmall)
        val details = listOfNotNull(distance, expected)
        Text(
            if (details.isEmpty()) "—" else details.joinToString(" · "),
            style = typography.bodySmall,
            color = colors.onSurfaceVariant
        )
    }
}
