package com.second.railtrack.ui.home

import com.second.railtrack.data.railway.RawRailwayResult
import com.second.railtrack.ui.common.availableText
import java.time.LocalDate
import java.time.LocalDateTime
import com.second.railtrack.domain.time.RAILWAY_ZONE
import org.json.JSONArray
import org.json.JSONObject

internal sealed interface RailwaySearchResult {
    data class Train(
        val journey: TrainJourney,
        val originDate: LocalDate?,
        val live: TrainLiveStatus?,
        val routeMap: TrainRouteMap,
        val timeline: List<TimelineStation>,
        val hasCompleteTimeline: Boolean,
        val trackingProgress: TrackingProgress,
        val totalDelayMinutes: Long?,
        val note: String?
    ) : RailwaySearchResult

    data class Between(val trains: List<TrainJourney>) : RailwaySearchResult
}

internal data class TrainJourney(
    val number: String?,
    val name: String?,
    val type: String?,
    val departure: JourneyStation,
    val arrival: JourneyStation,
    val duration: String?
)

internal data class JourneyStation(val code: String?, val name: String?, val time: String?) {
    val label: String?
        get() = when {
            code == null -> name
            name == null || name.equals(code, ignoreCase = true) -> code
            else -> "$name ($code)"
        }
}

internal data class TrainLiveStatus(
    val summary: String?,
    val journeyStatus: String?,
    val station: JourneyStation?,
    val lastUpdated: String?
)

internal data class TimelineStation(
    val code: String,
    val name: String?,
    val distanceKm: Double?,
    val arrival: TimelineTime,
    val departure: TimelineTime,
    val platform: String?,
    val haltMinutes: Int?,
    val day: Int?,
    val isIntermediate: Boolean,
    val isCurrent: Boolean = false,
    val isPassed: Boolean = false
)

internal data class TimelineTime(
    val scheduled: String?,
    val actual: String? = null,
    val delay: String? = null,
    val expected: String? = null
) {
    fun withSchedule(fallback: TimelineTime) = copy(scheduled = scheduled ?: fallback.scheduled)
}

internal fun RawRailwayResult.toSearchResult(previousTrain: RailwaySearchResult.Train? = null): RailwaySearchResult? {
    val betweenData = jsonObject(between)?.optJSONArray("data")
    if (betweenData != null) {
        val trains = (0 until betweenData.length()).mapNotNull { index ->
            betweenData.optJSONObject(index)?.toJourney("train_type_name")
                ?.takeIf { it.number != null || it.name != null }
        }
        return RailwaySearchResult.Between(trains)
    }

    val schedule = jsonObject(info)?.optJSONObject("data") ?: return null
    val trainInfo = schedule.optJSONObject("trainInfo") ?: return null
    val journey = trainInfo.toJourney("type")
    val liveData = jsonObject(live)?.optJSONObject("data")
    val liveStatus = liveData?.toLiveStatus()
    val progress = liveData?.optJSONObject("progress")
    val hasReport = liveStatus?.lastUpdated != null
    val scheduledRoute = schedule.optJSONArray("route")
    val liveRoute = liveData?.optJSONArray("timeline")
    val currentCode = liveData?.displayText("currentStationCode")?.uppercase()
    val retainedRoute = previousTrain?.takeIf {
        it.hasCompleteTimeline && it.originDate == originDate && it.journey.number == journey.number
    }?.timeline
    val route = routeTimeline(journey, scheduledRoute, liveRoute, currentCode, hasReport, retainedRoute)
    val forecast = route.stations.withJourneyDays(originDate)
        .withLiveEstimates(originDate, LocalDateTime.now(RAILWAY_ZONE))
    val timeline = forecast.stations
    val distanceKm = progress?.routeDistance("currentDistanceKm")
    val fraction = progress?.optDouble("percent")?.div(100)?.takeIf { it in 0.0..1.0 }
    return RailwaySearchResult.Train(
        journey = journey,
        originDate = originDate,
        live = liveStatus,
        routeMap = buildTrainRouteMap(
            origin = journey.departure.code?.uppercase(),
            destination = journey.arrival.code?.uppercase(),
            schedule = scheduledRoute.routeStops("stnCode", "distance"),
            timeline = liveRoute.routeStops("stationCode", "distanceKm"),
            currentCode = currentCode,
            distanceKm = distanceKm,
            fraction = fraction,
            hasReport = hasReport
        ),
        timeline = timeline,
        hasCompleteTimeline = route.isComplete,
        trackingProgress = buildTrackingProgress(
            timeline = timeline,
            destination = journey.arrival,
            totalKm = liveData?.routeDistance("totalDistanceKm") ?: trainInfo.routeDistance("total_distance"),
            distanceKm = distanceKm.takeIf { hasReport },
            remainingKm = progress?.routeDistance("distanceRemainingKm").takeIf { hasReport },
            fraction = fraction.takeIf { hasReport }
        ),
        totalDelayMinutes = forecast.totalDelayMinutes,
        note = note
    )
}

private data class RouteTimeline(val stations: List<TimelineStation>, val isComplete: Boolean = false)

private fun routeTimeline(
    journey: TrainJourney,
    scheduledRoute: JSONArray?,
    liveRoute: JSONArray?,
    currentCode: String?,
    hasReport: Boolean,
    retainedRoute: List<TimelineStation>?
): RouteTimeline {
    val scheduled = scheduledRoute.entries().mapNotNull { station ->
        TimelineStation(
            code = station.displayText("stnCode")?.uppercase() ?: return@mapNotNull null,
            name = station.displayText("stnName"),
            distanceKm = station.routeDistance("distance"),
            arrival = TimelineTime(station.displayText("arrival")),
            departure = TimelineTime(station.displayText("departure")),
            platform = station.displayText("platform"),
            haltMinutes = station.optInt("haltMinutes").takeIf { it > 0 },
            day = station.optInt("day").takeIf { it > 0 },
            isIntermediate = false
        )
    }
    val actual = liveRoute.entries()
    val currentIndex = if (!hasReport) -1 else {
        actual.indexOfFirst {
            it.displayText("status") == "current" &&
                (currentCode == null || it.displayText("stationCode").equals(currentCode, ignoreCase = true))
        }.takeIf { it >= 0 } ?: actual.indexOfFirst { it.displayText("stationCode").equals(currentCode, ignoreCase = true) }
    }
    val reported = actual.mapIndexedNotNull { index, station ->
        val status = station.displayText("status")
        val hasActualTimes = hasReport && (status == "passed" || index == currentIndex)
        TimelineStation(
            code = station.displayText("stationCode")?.uppercase() ?: return@mapIndexedNotNull null,
            name = station.displayText("stationName"),
            distanceKm = station.routeDistance("distanceKm"),
            arrival = station.optJSONObject("arrival").timelineTime(hasActualTimes, hasReport && status == "upcoming"),
            departure = station.optJSONObject("departure").timelineTime(hasActualTimes, hasReport && status == "upcoming"),
            platform = station.displayText("platform"),
            haltMinutes = station.optInt("haltMinutes").takeIf { it > 0 },
            day = null,
            isIntermediate = station.displayText("type") == "intermediate",
            isCurrent = index == currentIndex,
            isPassed = hasReport && status == "passed"
        )
    }
    val start = reported.indexOfFirst { it.code.equals(journey.departure.code, ignoreCase = true) }
    val end = reported.indexOfLast { it.code.equals(journey.arrival.code, ignoreCase = true) }
    val plannedByCode = scheduled.associateBy(TimelineStation::code)
    return when {
        retainedRoute != null -> RouteTimeline(retainedRoute.withUpdatedTracking(reported), isComplete = true)
        start >= 0 && end > start -> RouteTimeline(
            reported.subList(start, end + 1).map { it.withSchedule(plannedByCode[it.code]) },
            isComplete = true
        )
        scheduled.isEmpty() -> RouteTimeline(listOfNotNull(
            journey.departure.toTimelineEndpoint(isOrigin = true),
            journey.arrival.toTimelineEndpoint(isOrigin = false)
        ).map { planned -> reported.firstOrNull { it.code == planned.code }?.withSchedule(planned) ?: planned })
        else -> {
            val reportedByCode = reported.groupBy(TimelineStation::code)
            val plannedOccurrences = mutableMapOf<String, Int>()
            val stations = scheduled.map { planned ->
                val occurrence = plannedOccurrences.getOrDefault(planned.code, 0)
                plannedOccurrences[planned.code] = occurrence + 1
                reportedByCode[planned.code]?.getOrNull(occurrence)?.withSchedule(planned) ?: planned
            }
            RouteTimeline(stations)
        }
    }
}

internal fun List<TimelineStation>.withUpdatedTracking(reported: List<TimelineStation>): List<TimelineStation> {
    val byCode = reported.groupBy(TimelineStation::code).mapValues { it.value.toMutableList() }
    val routeOccurrences = groupingBy(TimelineStation::code).eachCount()
    return map { routeStation ->
        val candidates = byCode[routeStation.code]
        val live = if (candidates.isNullOrEmpty()) {
            null
        } else if (routeOccurrences[routeStation.code] == 1) {
            candidates.removeAt(0)
        } else {
            val index = candidates.indexOfFirst {
                it.distanceKm == null || routeStation.distanceKm == null || it.distanceKm == routeStation.distanceKm
            }
            candidates.getOrNull(index)?.let { candidates.removeAt(index) }
        }
        routeStation.copy(
            arrival = live?.arrival?.withSchedule(routeStation.arrival) ?: TimelineTime(routeStation.arrival.scheduled),
            departure = live?.departure?.withSchedule(routeStation.departure) ?: TimelineTime(routeStation.departure.scheduled),
            platform = if (routeStation.isIntermediate) null else live?.platform ?: routeStation.platform,
            isCurrent = live?.isCurrent == true,
            isPassed = live?.isPassed == true
        )
    }
}

internal fun TimelineStation.withSchedule(planned: TimelineStation?): TimelineStation {
    if (planned == null) return this
    return copy(
        name = name ?: planned.name,
        distanceKm = distanceKm ?: planned.distanceKm,
        arrival = arrival.withSchedule(planned.arrival),
        departure = departure.withSchedule(planned.departure),
        platform = if (isIntermediate) null else platform ?: planned.platform,
        haltMinutes = if (isIntermediate) null else haltMinutes ?: planned.haltMinutes,
        day = planned.day
    )
}

private fun JourneyStation.toTimelineEndpoint(isOrigin: Boolean): TimelineStation? = code?.let {
    TimelineStation(
        code = it.uppercase(),
        name = name,
        distanceKm = if (isOrigin) 0.0 else null,
        arrival = TimelineTime(time.takeUnless { isOrigin }),
        departure = TimelineTime(time.takeIf { isOrigin }),
        platform = null,
        haltMinutes = null,
        day = null,
        isIntermediate = false
    )
}

private fun JSONObject?.timelineTime(hasActual: Boolean, hasPrediction: Boolean = false) = TimelineTime(
    scheduled = this?.displayText("scheduled"),
    actual = if (hasActual) this?.displayText("actual") else null,
    delay = if (hasActual || hasPrediction) this?.displayText("delay") else null,
    expected = if (hasPrediction) this?.displayText("actual") else null
)

private fun JSONArray?.entries(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)

private fun JSONObject.routeDistance(key: String): Double? =
    optDouble(key).takeIf { it.isFinite() && it >= 0 }

private fun JSONArray?.routeStops(codeKey: String, distanceKey: String): List<RouteStop> {
    return entries().mapNotNull { stop ->
        val code = stop.displayText(codeKey)?.uppercase() ?: return@mapNotNull null
        RouteStop(
            code = code,
            distanceKm = stop.routeDistance(distanceKey),
            coordinate = stop.optJSONObject("coordinates")?.toCoordinate(),
            isCurrent = stop.displayText("status").equals("current", ignoreCase = true),
            isIntermediate = stop.displayText("type").equals("intermediate", ignoreCase = true)
        )
    }
}

private fun JSONObject.toCoordinate(): RouteCoordinate? {
    val latitude = optDouble("latitude")
    val longitude = optDouble("longitude")
    if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
    if (latitude == 0.0 && longitude == 0.0) return null
    return RouteCoordinate(latitude, longitude)
}

private fun jsonObject(raw: String?): JSONObject? =
    raw?.let { runCatching { JSONObject(it) }.getOrNull() }

private fun JSONObject.toJourney(typeKey: String) = TrainJourney(
    number = displayText("train_no"),
    name = displayText("train_name"),
    type = displayText(typeKey),
    departure = JourneyStation(displayText("from_stn_code"), displayText("from_stn_name"), displayText("from_time")),
    arrival = JourneyStation(displayText("to_stn_code"), displayText("to_stn_name"), displayText("to_time")),
    duration = displayText("travel_time")
)

private fun JSONObject.toLiveStatus(): TrainLiveStatus? {
    val code = displayText("currentStationCode")
    val timeline = optJSONArray("timeline")
    val station = code?.let {
        val entry = (0 until (timeline?.length() ?: 0)).asSequence()
            .mapNotNull { index -> timeline?.optJSONObject(index) }
            .firstOrNull { it.displayText("stationCode").equals(code, ignoreCase = true) }
        JourneyStation(code, entry?.displayText("stationName"), time = null)
    }
    val summary = displayText("statusNote")
    val status = optJSONObject("progress")?.displayText("journeyStatus")?.replace('_', ' ')
        ?.replaceFirstChar { it.titlecase() }
    val updated = displayText("lastUpdate")
    if (summary == null && status == null && station == null && updated == null) return null
    return TrainLiveStatus(summary, status, station, updated)
}

private fun JSONObject.displayText(key: String): String? {
    val value = opt(key)
    if (value !is String && value !is Number) return null
    return availableText(value.toString())?.takeUnless {
        when (it.uppercase()) {
            "-", "--", "NA", "SRC", "DST", "DSTN" -> true
            else -> false
        }
    }
}
