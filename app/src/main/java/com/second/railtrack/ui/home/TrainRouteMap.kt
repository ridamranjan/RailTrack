package com.second.railtrack.ui.home

internal data class RouteCoordinate(val latitude: Double, val longitude: Double)

internal data class RouteStop(
    val code: String,
    val distanceKm: Double?,
    val coordinate: RouteCoordinate?,
    val isCurrent: Boolean = false,
    val isIntermediate: Boolean = false
)

internal data class TrainRouteMap(
    val route: List<RouteCoordinate>,
    val marker: RouteCoordinate?,
    val schematicProgress: Double?,
    val isInterpolated: Boolean,
    val stations: List<RouteStop> = emptyList()
)

internal fun buildTrainRouteMap(
    origin: String?,
    destination: String?,
    schedule: List<RouteStop>,
    timeline: List<RouteStop>,
    currentCode: String?,
    distanceKm: Double?,
    fraction: Double?,
    hasReport: Boolean
): TrainRouteMap {
    val planned = schedule.between(origin, destination)
    val plannedByCode = planned.associateBy(RouteStop::code)
    val observed = timeline.between(origin, destination).map { stop ->
        stop.copy(coordinate = stop.coordinate ?: plannedByCode[stop.code]?.coordinate)
    }
    val geographicStops = listOf(observed, planned)
        .filter { it.firstOrNull()?.coordinate != null && it.lastOrNull()?.coordinate != null }
        .maxByOrNull { stops -> stops.count { it.coordinate != null } }
        .orEmpty()
        .filter { it.coordinate != null }
    val route = geographicStops.mapNotNull(RouteStop::coordinate).takeIf { it.distinct().size >= 2 }.orEmpty()
    val stops = observed.ifEmpty { planned }
    val mapStations = if (route.isEmpty()) stops else {
        val mappedByCode = geographicStops.associateBy(RouteStop::code)
        stops.map { stop ->
            stop.copy(coordinate = stop.coordinate ?: mappedByCode[stop.code]?.coordinate
                ?: stop.distanceKm?.let { geographicStops.coordinateAt(it) })
        }
    }
    if (!hasReport) return TrainRouteMap(route, marker = null, schematicProgress = null, isInterpolated = false, stations = mapStations)

    val reported = timeline.reportedStop(currentCode) ?: planned.reportedStop(currentCode)
    val reportedDistance = reported?.distanceKm ?: distanceKm
    if (route.isNotEmpty()) {
        val exact = reported?.coordinate ?: geographicStops.reportedStop(currentCode)?.coordinate
        val marker = exact ?: reportedDistance?.let { geographicStops.coordinateAt(it) }
        return TrainRouteMap(route, marker, schematicProgress = null, isInterpolated = exact == null && marker != null, stations = mapStations)
    }

    val startKm = stops.firstOrNull()?.distanceKm ?: 0.0
    val endKm = stops.lastOrNull()?.distanceKm
    val distanceFraction = if (reportedDistance != null && endKm != null && endKm > startKm) {
        ((reportedDistance - startKm) / (endKm - startKm)).takeIf { it in 0.0..1.0 }
    } else {
        null
    }
    val index = stops.indexOf(stops.reportedStop(currentCode))
    val stopFraction = index.takeIf { it >= 0 && stops.size > 1 }?.toDouble()?.div(stops.lastIndex)
    val progress = distanceFraction ?: fraction?.takeIf { it in 0.0..1.0 } ?: stopFraction
    return TrainRouteMap(route, marker = null, schematicProgress = progress, isInterpolated = reported == null && progress != null, stations = mapStations)
}

private fun List<RouteStop>.between(origin: String?, destination: String?): List<RouteStop> {
    if (origin == null || destination == null) return emptyList()
    val start = indexOfFirst { it.code == origin }
    val end = indexOfLast { it.code == destination }
    return if (start >= 0 && end > start) subList(start, end + 1) else emptyList()
}

private fun List<RouteStop>.reportedStop(code: String?): RouteStop? =
    firstOrNull { it.isCurrent && (code == null || it.code == code) } ?: firstOrNull { it.code == code }

private fun List<RouteStop>.coordinateAt(km: Double): RouteCoordinate? {
    val atDistance = firstOrNull { it.distanceKm == km }?.coordinate
    if (atDistance != null) return atDistance

    val (before, after) = filter { it.distanceKm != null }.zipWithNext().firstOrNull { (before, after) ->
        val start = before.distanceKm
        val end = after.distanceKm
        start != null && end != null && start < km && km < end
    } ?: return null
    val start = checkNotNull(before.coordinate)
    val end = checkNotNull(after.coordinate)
    val fromKm = checkNotNull(before.distanceKm)
    val portion = (km - fromKm) / (checkNotNull(after.distanceKm) - fromKm)
    return RouteCoordinate(
        latitude = start.latitude + (end.latitude - start.latitude) * portion,
        longitude = start.longitude + (end.longitude - start.longitude) * portion
    )
}
