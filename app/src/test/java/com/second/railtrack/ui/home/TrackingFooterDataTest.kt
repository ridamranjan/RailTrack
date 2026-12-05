package com.second.railtrack.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class TrackingFooterDataTest {
    @Test
    fun footerUsesNextScheduledStopAndDistancesFromReportedPosition() {
        val current = stop("PKW", 51.0).copy(isIntermediate = true, isCurrent = true)
        val via = stop("VIA", 81.0).copy(isIntermediate = true)
        val nextStop = stop("MB", 167.0).copy(arrival = TimelineTime("15:52", expected = "17:24 05-Dec"))
        val destination = stop("RGD", 1097.0)
        val progress = buildTrackingProgress(
            timeline = listOf(current, via, nextStop, destination),
            destination = JourneyStation("RGD", "Rajgir", "10:40"),
            totalKm = null,
            distanceKm = 51.0,
            remainingKm = null,
            fraction = null
        )

        assertEquals(51.0 / 1097.0, progress.fraction!!, 0.0001)
        assertEquals(TrackingArrival("MB", 116.0, nextStop.arrival), progress.nextStop)
        assertEquals(TrackingArrival("Rajgir", 1046.0, TimelineTime("10:40")), progress.destination)
    }

    @Test
    fun destinationArrivalHasNoUpcomingStop() {
        val destination = stop("RGD", 100.0).copy(isCurrent = true, arrival = TimelineTime("10:40", actual = "10:53"))
        val progress = buildTrackingProgress(
            timeline = listOf(stop("NDLS", 0.0), destination),
            destination = JourneyStation("RGD", "Rajgir", "10:40"),
            totalKm = 100.0,
            distanceKm = 100.0,
            remainingKm = 0.0,
            fraction = 1.0
        )

        assertNull(progress.nextStop)
        assertEquals(TrackingArrival("Rajgir", 0.0, destination.arrival), progress.destination)
    }

    @Test
    fun updateAgeUsesTheReportsIstTimestamp() {
        val report = trackingReportTime("05-Dec-2026 15:59 IST")!!
        assertEquals(Instant.parse("2026-12-05T10:29:00Z"), report)
        assertEquals("Updated 31 min ago", trackingUpdateAge(report, Instant.parse("2026-12-05T11:00:00Z")))
        assertNull(trackingReportTime("unavailable"))
    }

    private fun stop(code: String, distance: Double) = TimelineStation(
        code = code,
        name = null,
        distanceKm = distance,
        arrival = TimelineTime(null),
        departure = TimelineTime(null),
        platform = null,
        haltMinutes = null,
        day = null,
        isIntermediate = false
    )
}
