package com.second.railtrack.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TrainTimelineTest {
    private val stop = TimelineStation(
        code = "STN",
        name = null,
        distanceKm = null,
        arrival = TimelineTime(null),
        departure = TimelineTime(null),
        platform = null,
        haltMinutes = null,
        day = null,
        isIntermediate = false
    )

    @Test
    fun keepsCompleteGroupsAsCurrentLocationMovesAcrossStopsAndIntermediates() {
        val route = listOf(stop.copy(code = "A")) +
            (1..5).map { stop.copy(code = "A$it", isIntermediate = true) } +
            listOf(stop.copy(code = "B"), stop.copy(code = "B1", isIntermediate = true), stop.copy(code = "C"))
        val expectedGroups = listOf(
            TimelineSection(0..0, false),
            TimelineSection(1..5, true),
            TimelineSection(6..6, false),
            TimelineSection(7..7, true),
            TimelineSection(8..8, false)
        )

        route.indices.forEach { current ->
            val updated = route.mapIndexed { index, station ->
                station.copy(isCurrent = index == current, isPassed = index < current)
            }
            assertEquals(expectedGroups, updated.timelineSections())
        }

        val atA3 = route.map { it.copy(isCurrent = it.code == "A3") }
        val group = atA3.timelineSections()[1].indices
        assertEquals(listOf("A1", "A2", "A3", "A4", "A5"), group.map { atA3[it].code })
        assertEquals(
            listOf(StationProgress.CROSSED, StationProgress.CROSSED, StationProgress.CURRENT,
                StationProgress.UPCOMING, StationProgress.UPCOMING),
            group.map { atA3.stationProgress()[it] }
        )
    }

    @Test
    fun partialRefreshRetainsRouteOrderAndScheduledStopBoundaries() {
        val intermediate = stop.copy(isIntermediate = true)
        val route = listOf(
            stop.copy(code = "A"), intermediate.copy(code = "A1", isCurrent = true),
            intermediate.copy(code = "A2"), stop.copy(code = "B")
        )
        val latest = listOf(stop.copy(code = "A2", isCurrent = true), stop.copy(code = "B"))
        val updated = route.withUpdatedTracking(latest)

        assertEquals(route.map(TimelineStation::code), updated.map(TimelineStation::code))
        assertEquals(route.timelineSections(), updated.timelineSections())
        assertEquals(
            listOf(StationProgress.CROSSED, StationProgress.CROSSED, StationProgress.CURRENT, StationProgress.NEXT_STOP),
            updated.stationProgress()
        )
    }

    @Test
    fun currentIntermediateKeepsItsTypeAndNextStopSkipsPassThroughs() {
        val scheduled = stop.copy(platform = "2", haltMinutes = 5)
        val intermediate = stop.copy(isIntermediate = true)
        val current = intermediate.copy(isCurrent = true).withSchedule(scheduled)
        val route = listOf(stop, current, intermediate, stop, stop)

        assertTrue(current.isIntermediate)
        assertNull(current.platform)
        assertNull(current.haltMinutes)
        assertEquals(
            listOf(
                StationProgress.CROSSED, StationProgress.CURRENT, StationProgress.UPCOMING,
                StationProgress.NEXT_STOP, StationProgress.UPCOMING
            ),
            route.stationProgress()
        )
    }

    @Test
    fun overnightIntermediatesUseTheDayTheirScheduledTimeFallsOn() {
        val route = listOf(
            stop.copy(code = "ABR", day = 1, arrival = TimelineTime("22:50 05-Dec"), departure = TimelineTime("23:00 05-Dec")),
            stop.copy(code = "SJWB", isIntermediate = true, arrival = TimelineTime("23:57"), departure = TimelineTime("23:57")),
            stop.copy(code = "BRLY", isIntermediate = true, arrival = TimelineTime("00:04"), departure = TimelineTime("00:04")),
            stop.copy(code = "FA", day = 2, arrival = TimelineTime("00:10 06-Dec"), departure = TimelineTime("00:15 06-Dec"))
        )
        val dated = route.withJourneyDays(LocalDate.of(2026, 12, 5))

        assertEquals(listOf(1, 1, 2, 2), dated.map(TimelineStation::day))
        assertEquals(route.timelineSections(), dated.timelineSections())
    }

    @Test
    fun departureAfterMidnightAdvancesTheDayOnce() {
        val route = listOf(
            stop.copy(arrival = TimelineTime("23:55"), departure = TimelineTime("00:03")),
            stop.copy(isIntermediate = true, arrival = TimelineTime("00:07")),
            stop.copy(arrival = TimelineTime("00:25 01-Jan"))
        )

        assertEquals(listOf(1, 2, 2), route.withJourneyDays(LocalDate.of(2026, 12, 31)).map(TimelineStation::day))
    }
}
