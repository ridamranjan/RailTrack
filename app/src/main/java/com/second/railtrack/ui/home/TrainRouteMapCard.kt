package com.second.railtrack.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.second.railtrack.ui.theme.ThemeText as Text
import kotlin.math.cos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun TrainRouteMapCard(train: RailwaySearchResult.Train, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val map = train.routeMap
    val hasMarker = map.marker != null || map.schematicProgress != null
    OutlinedCard(modifier = modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Route map", modifier = Modifier.semantics { heading() }, style = typography.titleMedium)
                if (map.route.isEmpty()) {
                    Text("Schematic", style = typography.labelMedium, color = colors.onSurfaceVariant)
                }
            }
            TrainRoutePlot(map, Modifier.weight(1f))
            Text("● Scheduled stop   · Intermediate station", style = typography.labelSmall)
            if (map.route.isNotEmpty()) Text("State boundaries · geoBoundaries / DataMeet (CC BY 2.5 IN)", style = typography.labelSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RouteEndpoint("Start", train.journey.departure, Modifier.weight(1f))
                RouteEndpoint("End", train.journey.arrival, Modifier.weight(1f), end = true)
            }
            val positionLabel = when {
                !hasMarker -> "Train position unavailable"
                map.isInterpolated -> "Approximate position"
                else -> "Last reported position"
            }
            val positionStation = train.live?.station?.label?.takeIf { hasMarker }
            Text(
                text = listOfNotNull(positionLabel, positionStation).joinToString(" · "),
                style = typography.bodySmall,
                color = if (hasMarker) colors.primary else colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RouteEndpoint(label: String, station: JourneyStation, modifier: Modifier, end: Boolean = false) {
    val alignment = if (end) Alignment.End else Alignment.Start
    val textAlign = if (end) TextAlign.End else TextAlign.Start
    Column(modifier, horizontalAlignment = alignment) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(station.label ?: "Unavailable", style = MaterialTheme.typography.bodySmall, textAlign = textAlign)
    }
}

@Composable
private fun TrainRoutePlot(map: TrainRouteMap, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val assets = LocalContext.current.assets
    val basemap by produceState(emptyList<IndiaState>(), assets) {
        value = withContext(Dispatchers.IO) { readIndiaBasemap(assets) }
    }
    var scale by rememberSaveable { mutableFloatStateOf(1f) }
    var panX by rememberSaveable { mutableFloatStateOf(0f) }
    var panY by rememberSaveable { mutableFloatStateOf(0f) }
    fun buttonZoom(multiplier: Float) {
        val next = (scale * multiplier).coerceIn(1f, 32f)
        panX *= next / scale
        panY *= next / scale
        scale = next
        if (scale == 1f) {
            panX = 0f
            panY = 0f
        }
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            modifier = Modifier.fillMaxWidth().weight(1f)
                .clip(MaterialTheme.shapes.medium)
                .background(colors.surfaceContainerHigh)
                .semantics { contentDescription = "Train route map. Drag to pan and pinch to zoom." }
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val next = (scale * zoom).coerceIn(1f, 32f)
                        val ratio = next / scale
                        val pivot = centroid - Offset(size.width / 2f, size.height / 2f)
                        panX = (pivot.x + (panX - pivot.x) * ratio + pan.x)
                            .coerceIn(-size.width * next / 2, size.width * next / 2)
                        panY = (pivot.y + (panY - pivot.y) * ratio + pan.y)
                            .coerceIn(-size.height * next / 2, size.height * next / 2)
                        scale = next
                    }
                }
        ) {
            fun transform(point: Offset) = center + (point - center) * scale + Offset(panX, panY)
            val margin = 20.dp.toPx()
            val gridStep = 22.dp.toPx()
            val gridColor = colors.outlineVariant.copy(alpha = 0.65f)
            for (column in 1..(size.width / gridStep).toInt()) {
                val x = column * gridStep
                drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
            }
            for (row in 1..(size.height / gridStep).toInt()) {
                val y = row * gridStep
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            }

            val points: List<Offset>
            val marker: Offset?
            val stations: List<Pair<RouteStop, Offset>>
            if (map.route.isEmpty()) {
                val edge = margin.coerceAtMost(size.width / 3)
                fun pointAt(fraction: Float) = transform(Offset(edge + (size.width - 2 * edge) * fraction, center.y))
                points = listOf(pointAt(0f), pointAt(1f))
                marker = map.schematicProgress?.let { portion ->
                    pointAt(portion.toFloat())
                }
                val start = map.stations.firstOrNull()?.distanceKm
                val end = map.stations.lastOrNull()?.distanceKm
                stations = map.stations.mapIndexed { index, station ->
                    val km = station.distanceKm
                    val fraction = if (start != null && end != null && end > start && km != null) {
                        ((km - start) / (end - start)).coerceIn(0.0, 1.0).toFloat()
                    } else index.toFloat() / map.stations.lastIndex.coerceAtLeast(1)
                    station to pointAt(fraction)
                }
            } else {
                val plot = routeProjection(map.route + listOfNotNull(map.marker), margin)
                basemap.forEach { state ->
                    val borders = Path().apply {
                        state.boundaries.forEach { ring ->
                            val first = transform(plot(ring.first()))
                            moveTo(first.x, first.y)
                            ring.drop(1).forEach {
                                val point = transform(plot(it))
                                lineTo(point.x, point.y)
                            }
                            close()
                        }
                    }
                    drawPath(borders, colors.surfaceVariant)
                    drawPath(borders, colors.outlineVariant, style = Stroke(1.dp.toPx()))
                }
                basemap.forEach { state ->
                    val point = transform(plot(state.label))
                    if (point.x in 0f..size.width && point.y in 0f..size.height) {
                        drawText(measurer, state.name, topLeft = point,
                            style = TextStyle(color = colors.onSurfaceVariant, fontSize = 10.sp))
                    }
                }
                points = map.route.map { transform(plot(it)) }
                marker = map.marker?.let { transform(plot(it)) }
                stations = map.stations.mapNotNull { station ->
                    station.coordinate?.let { station to transform(plot(it)) }
                }
            }

            val routePath = Path().apply {
                moveTo(points.first().x, points.first().y)
                points.drop(1).forEach { lineTo(it.x, it.y) }
            }
            drawPath(routePath, colors.surface, style = Stroke(7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(routePath, colors.primary, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            stations.forEach { (station, point) ->
                if (point.x in 0f..size.width && point.y in 0f..size.height) {
                    if (station.isIntermediate) {
                        drawCircle(colors.onSurface, 1.7.dp.toPx(), point)
                    } else {
                        drawCircle(colors.surface, 5.dp.toPx(), point)
                        drawCircle(colors.primary, 3.5.dp.toPx(), point)
                    }
                    if (scale >= (if (station.isIntermediate) 8f else 2f)) {
                        drawText(measurer, station.code, topLeft = point + Offset(6.dp.toPx(), 2.dp.toPx()),
                            style = TextStyle(color = colors.onSurface, fontSize = 11.sp, background = colors.surface))
                    }
                }
            }
            drawCircle(colors.primary, 5.dp.toPx(), points.first())
            drawCircle(colors.surface, 2.5.dp.toPx(), points.first())
            val destination = points.last()
            val halfSquare = 4.5.dp.toPx()
            drawRoundRect(
                color = colors.primary,
                topLeft = destination - Offset(halfSquare, halfSquare),
                size = Size(halfSquare * 2, halfSquare * 2),
                cornerRadius = CornerRadius(2.dp.toPx())
            )
            marker?.let { position ->
                val pin = position - Offset(0f, 13.dp.toPx())
                val pinColor = Color(0xFFFF755E)
                drawLine(pinColor, position, pin, 3.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(colors.surface, 9.dp.toPx(), pin)
                drawCircle(pinColor, 7.dp.toPx(), pin)
                drawCircle(Color.Black, 2.5.dp.toPx(), pin)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { buttonZoom(0.5f) }, enabled = scale > 1f, modifier = Modifier.semantics { contentDescription = "Zoom out" }) { Text("−") }
            OutlinedButton(onClick = { buttonZoom(2f) }, enabled = scale < 32f, modifier = Modifier.semantics { contentDescription = "Zoom in" }) { Text("+") }
            OutlinedButton(onClick = { scale = 1f; panX = 0f; panY = 0f }) { Text("Fit route") }
        }
    }
}

private fun DrawScope.routeProjection(
    coordinates: List<RouteCoordinate>,
    horizontalPadding: Float
): (RouteCoordinate) -> Offset {
    val west = coordinates.minOf(RouteCoordinate::longitude)
    val east = coordinates.maxOf(RouteCoordinate::longitude)
    val south = coordinates.minOf(RouteCoordinate::latitude)
    val north = coordinates.maxOf(RouteCoordinate::latitude)
    val longitudeScale = cos(Math.toRadians((north + south) / 2))
    val width = (east - west) * longitudeScale
    val height = north - south
    val availableWidth = (size.width - 2 * horizontalPadding).coerceAtLeast(1f)
    val availableHeight = (size.height - 2 * 28.dp.toPx()).coerceAtLeast(1f)
    val scale = minOf(availableWidth / width, availableHeight / height)
    return { coordinate ->
        Offset(
            center.x + ((coordinate.longitude - (west + east) / 2) * longitudeScale * scale).toFloat(),
            center.y - ((coordinate.latitude - (north + south) / 2) * scale).toFloat()
        )
    }
}
