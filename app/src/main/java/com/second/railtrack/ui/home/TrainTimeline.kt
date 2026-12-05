package com.second.railtrack.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.second.railtrack.ui.common.formatClockTime
import com.second.railtrack.ui.theme.AppTimeFormat
import com.second.railtrack.ui.theme.LocalRailwayTimeFormat
import com.second.railtrack.ui.theme.ThemeText as Text
import java.time.LocalDate

internal data class TimelineSection(val indices: IntRange, val isIntermediate: Boolean)

internal enum class StationProgress { CROSSED, CURRENT, NEXT_STOP, UPCOMING }

internal val LateTimeColor = Color(0xFFFF707B)
private val OnTimeColor = Color(0xFF7BE1A5)

internal fun List<TimelineStation>.stationProgress(): List<StationProgress> {
    val current = indexOfFirst { it.isCurrent }
    val passed = indexOfLast { it.isPassed }
    val next = maxOf(current, passed).takeIf { it >= 0 }?.let { lastReported ->
        (lastReported + 1..lastIndex).firstOrNull { !this[it].isIntermediate }
    }
    return indices.map { index ->
        when {
            index == current -> StationProgress.CURRENT
            index < current || this[index].isPassed -> StationProgress.CROSSED
            index == next -> StationProgress.NEXT_STOP
            else -> StationProgress.UPCOMING
        }
    }
}

internal fun List<TimelineStation>.timelineSections(): List<TimelineSection> = buildList {
    var previousStop = -1
    this@timelineSections.forEachIndexed { index, station ->
        if (!station.isIntermediate || index == 0 || index == this@timelineSections.lastIndex) {
            if (index > previousStop + 1) {
                add(TimelineSection((previousStop + 1) until index, isIntermediate = true))
            }
            add(TimelineSection(index..index, isIntermediate = false))
            previousStop = index
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrainTimeline(
    train: RailwaySearchResult.Train,
    listState: LazyListState,
    expandedGroups: IntArray,
    onToggleGroup: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val stations = train.timeline
    val sections = remember(stations) { stations.timelineSections() }
    val progress = remember(stations) { stations.stationProgress() }
    var selectedStop by remember { mutableStateOf<Int?>(null) }
    val colors = MaterialTheme.colorScheme
    Column(modifier) {
        Surface(
            color = colors.surfaceContainerHighest,
            contentColor = colors.onSurfaceVariant
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text("Arrival", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                Text("Station", Modifier.weight(2f), style = MaterialTheme.typography.labelMedium)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    Text("Departure", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().weight(1f)) {
            var lastDay: Int? = null
            sections.forEach { (indices, isIntermediate) ->
                val precedingStop = indices.first - 1
                val expanded = isIntermediate && precedingStop in expandedGroups
                if (isIntermediate) {
                    val current = indices.firstOrNull { progress[it] == StationProgress.CURRENT }
                    item(key = "intermediate_$precedingStop") {
                        IntermediateStations(
                            count = indices.count(),
                            expanded = expanded,
                            progress = if (current != null && !expanded) StationProgress.CURRENT else progress[indices.first],
                            currentStation = current?.let { stations[it].name ?: stations[it].code },
                            onToggle = { onToggleGroup(precedingStop) }
                        )
                    }
                }
                if (!isIntermediate || expanded) {
                    indices.forEach { index ->
                        val station = stations[index]
                        val day = station.day
                        if (day != null && day != lastDay) {
                            lastDay = day
                            item(key = "day_$index") {
                                DayDivider(day)
                            }
                        }
                        item(key = "station_$index") {
                            TimelineStationRow(
                                station = station,
                                progress = progress[index],
                                originDate = train.originDate,
                                isOrigin = index == 0,
                                isDestination = index == stations.lastIndex,
                                onClick = if (station.isIntermediate) null else ({ selectedStop = index })
                            )
                        }
                    }
                }
            }
        }
    }
    selectedStop?.takeIf { it in stations.indices }?.let { index ->
        val station = stations[index]
        val following = stations.drop(index + 1).takeWhile { it.isIntermediate }
        ModalBottomSheet(onDismissRequest = { selectedStop = null }) {
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(station.name ?: station.code, style = MaterialTheme.typography.titleLarge)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            StopTimingDetails("Arrival", station.arrival, Modifier.weight(1f))
                            StopTimingDetails("Departure", station.departure, Modifier.weight(1f))
                        }
                        Text(
                            if (following.isEmpty()) "No following intermediate stations" else "Following intermediate stations",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                }
                following.forEachIndexed { offset, intermediate ->
                    val routeIndex = index + offset + 1
                    val day = intermediate.day
                    if (day != null && day != stations[routeIndex - 1].day) {
                        item(key = "detail_day_$routeIndex") { DayDivider(day) }
                    }
                    item(key = "detail_station_$routeIndex") {
                        TimelineStationRow(intermediate, progress[routeIndex], train.originDate,
                            isOrigin = false, isDestination = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun StopTimingDetails(title: String, timing: TimelineTime, modifier: Modifier) {
    val format = LocalRailwayTimeFormat.current
    fun label(value: String?) = formatClockTime(value?.timelineClockText(), format) ?: "—"
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text("Scheduled ${label(timing.scheduled)}", style = MaterialTheme.typography.bodySmall)
        Text("Actual ${label(timing.actual)}", style = MaterialTheme.typography.bodySmall)
        timing.expected?.let { Text("Estimated ${label(it)}", style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun DayDivider(day: Int) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceContainerLowest)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HorizontalDivider(Modifier.weight(1f), color = colors.outlineVariant)
        Text(
            text = "Day $day",
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant
        )
        HorizontalDivider(Modifier.weight(1f), color = colors.outlineVariant)
    }
}

@Composable
private fun IntermediateStations(
    count: Int,
    expanded: Boolean,
    progress: StationProgress,
    currentStation: String?,
    onToggle: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val label = if (count == 1) "1 intermediate station" else "$count intermediate stations"
    Row(
        modifier = Modifier.fillMaxWidth()
            .background(progress.rowColor())
            .routeRail(colors.primary, progress.rowColor(), dotted = true)
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.weight(1f))
        Column(
            modifier = Modifier.weight(3f).heightIn(min = 48.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = colors.primary)
                Text(if (expanded) "▴" else "▾", color = colors.primary)
                HorizontalDivider(Modifier.weight(1f))
            }
            if (!expanded && currentStation != null) {
                Text("Current location · $currentStation", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun TimelineStationRow(
    station: TimelineStation,
    progress: StationProgress,
    originDate: LocalDate?,
    isOrigin: Boolean,
    isDestination: Boolean,
    onClick: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val timeFormat = LocalRailwayTimeFormat.current
    val secondary = colors.onSurfaceVariant
    val rowColor = progress.rowColor()
    Row(
        modifier = Modifier.fillMaxWidth()
            .then(if (onClick == null) Modifier else Modifier.clickable(
                role = Role.Button, onClickLabel = "Open station timeline", onClick = onClick
            ))
            .background(rowColor)
            .routeRail(
                lineColor = colors.primary,
                ringColor = rowColor,
                station = station,
                progress = progress,
                isOrigin = isOrigin,
                isDestination = isDestination
            )
            .semantics {
                val kind = if (station.isIntermediate) "Intermediate station" else "Scheduled stop"
                stateDescription = when (progress) {
                    StationProgress.CROSSED -> "$kind, passed"
                    StationProgress.CURRENT -> "$kind, current location"
                    StationProgress.NEXT_STOP -> "Next scheduled stop"
                    StationProgress.UPCOMING -> "$kind, upcoming"
                }
            }
            .padding(horizontal = 16.dp, vertical = if (station.isIntermediate) 10.dp else 16.dp),
        verticalAlignment = Alignment.Top
    ) {
        TimelineTimeCell(
            station.arrival, "Start".takeIf { isOrigin }, timeFormat, originDate,
            Modifier.weight(1f).padding(end = 20.dp)
        )
        Column(Modifier.weight(2f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                station.name ?: station.code,
                style = if (station.isIntermediate) typography.titleSmall else typography.titleMedium
            )
            val distance = station.distanceKm?.let { km ->
                if (km % 1 == 0.0) "${km.toInt()} km" else "$km km"
            }
            val platform = station.platform.takeUnless { station.isIntermediate }?.let { "PF $it" }
            val details = listOfNotNull(distance, platform)
            if (details.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    details.forEach { detail ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = colors.surfaceContainerHighest,
                            contentColor = colors.onSurfaceVariant
                        ) {
                            Text(
                                detail,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = typography.labelSmall
                            )
                        }
                    }
                }
            }
            when (progress) {
                StationProgress.CURRENT -> Text("Current location", style = typography.labelMedium, color = colors.primary)
                StationProgress.NEXT_STOP -> Text("Next stop", style = typography.labelMedium, color = colors.primary)
                else -> Unit
            }
        }
        TimelineTimeCell(
            station.departure, "End".takeIf { isDestination }, timeFormat, originDate,
            Modifier.weight(1f), alignment = Alignment.End
        )
    }
}

private fun StationProgress.rowColor(): Color = when (this) {
    StationProgress.CROSSED -> Color(0xFF2C2C2C)
    StationProgress.CURRENT -> Color(0xFF162B1E)
    StationProgress.NEXT_STOP, StationProgress.UPCOMING -> Color.Black
}

@Composable
private fun TimelineTimeCell(
    timing: TimelineTime,
    fallback: String?,
    format: AppTimeFormat,
    originDate: LocalDate?,
    modifier: Modifier,
    alignment: Alignment.Horizontal = Alignment.Start
) {
    val typography = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    val observed = timing.actual ?: timing.expected
    val observedLabel = formatClockTime(observed?.timelineClockText(), format)
    val scheduled = formatClockTime(timing.scheduled?.timelineClockText(), format)
    val delay = timing.delayAt(observed, originDate)
    Column(modifier, horizontalAlignment = alignment, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(scheduled ?: fallback ?: "—", style = typography.bodyMedium, color = Color.White)
        if (fallback == null || observedLabel != null) {
            val color = when {
                delay == null -> colors.onSurfaceVariant
                delay > 0 -> LateTimeColor
                else -> OnTimeColor
            }
            Text(
                text = observedLabel ?: "—",
                style = typography.bodySmall,
                color = color,
                modifier = if (observedLabel == null) Modifier else Modifier.semantics {
                    contentDescription = "${if (timing.actual != null) "Actual" else "Estimated"} $observedLabel"
                }
            )
        }
    }
}

private fun Modifier.routeRail(
    lineColor: Color,
    ringColor: Color,
    station: TimelineStation? = null,
    progress: StationProgress? = null,
    dotted: Boolean = station?.isIntermediate == true,
    isOrigin: Boolean = false,
    isDestination: Boolean = false
) = drawBehind {
    val x = 2.dp.toPx() + (size.width - 32.dp.toPx()) / 4
    val y = (if (station?.isIntermediate == true) 20.dp else 26.dp).toPx().coerceAtMost(size.height)
    val start = if (isOrigin) y else 0f
    val end = if (isDestination) y else size.height
    drawLine(
        color = lineColor,
        start = Offset(x, start),
        end = Offset(x, end),
        strokeWidth = 3.dp.toPx(),
        cap = if (dotted) StrokeCap.Round else StrokeCap.Butt,
        pathEffect = if (dotted) PathEffect.dashPathEffect(floatArrayOf(0.5.dp.toPx(), 7.dp.toPx())) else null
    )
    if (station != null) {
        drawStationMarker(
            center = Offset(x, y),
            marker = lineColor,
            background = ringColor,
            progress = progress,
            isIntermediate = station.isIntermediate
        )
    }
}

private fun DrawScope.drawStationMarker(
    center: Offset,
    marker: Color,
    background: Color,
    progress: StationProgress?,
    isIntermediate: Boolean
) {
    val unit = 1.dp.toPx()
    fun at(x: Float, y: Float) = center + Offset(x * unit, y * unit)
    val stroke = 1.5f * unit
    drawCircle(background, 10 * unit, center)
    val isCurrent = progress == StationProgress.CURRENT
    if (isCurrent) {
        drawCircle(marker, 8 * unit, center, style = Stroke(stroke))
    }
    when {
        isCurrent && !isIntermediate -> {
            drawCircle(marker, 3 * unit, center)
            drawLine(marker, at(0f, 6f), at(0f, 9f), stroke, cap = StrokeCap.Round)
        }
        progress == StationProgress.NEXT_STOP -> {
            drawLine(marker, at(-5f, -8f), at(-5f, 8f), stroke, cap = StrokeCap.Round)
            val flag = Path().apply {
                moveTo(at(-5f, -8f).x, at(-5f, -8f).y)
                lineTo(at(7f, -4f).x, at(7f, -4f).y)
                lineTo(at(-5f, 0f).x, at(-5f, 0f).y)
                close()
            }
            drawPath(flag, marker)
        }
        isIntermediate -> {
            val diamond = Path().apply {
                moveTo(at(0f, -5f).x, at(0f, -5f).y)
                lineTo(at(5f, 0f).x, at(5f, 0f).y)
                lineTo(at(0f, 5f).x, at(0f, 5f).y)
                lineTo(at(-5f, 0f).x, at(-5f, 0f).y)
                close()
            }
            drawPath(diamond, marker, style = Stroke(stroke))
        }
        else -> {
            drawRoundRect(marker, at(-6f, -7f), Size(12 * unit, 13 * unit), CornerRadius(3 * unit))
            drawRoundRect(background, at(-4f, -4f), Size(8 * unit, 4 * unit), CornerRadius(unit))
            drawCircle(background, unit, at(-3f, 3f))
            drawCircle(background, unit, at(3f, 3f))
            drawLine(marker, at(-4f, 5f), at(-6f, 8f), stroke)
            drawLine(marker, at(4f, 5f), at(6f, 8f), stroke)
        }
    }
}
