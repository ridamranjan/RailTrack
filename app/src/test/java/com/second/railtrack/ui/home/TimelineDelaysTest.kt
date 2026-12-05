package com.second.railtrack.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class TimelineDelaysTest {
    private val runDate = LocalDate.of(2026, 12, 31)

    @Test
    fun comparesActualAndScheduledAcrossMidnightAndNewYear() {
        val arrival = TimelineTime("23:50 31-Dec", actual = "00:07 01-Jan")
        val departure = TimelineTime("00:15 01-Jan", actual = "23:58 31-Dec")

        assertEquals(17L, arrival.delayAt(arrival.actual, runDate))
        assertEquals(-17L, departure.delayAt(departure.actual, runDate))
    }

    @Test
    fun keepsLivePredictionAndUsesLatestReportedDelayForMissingTimes() {
        val passed = stop(TimelineTime("22:00", actual = "22:40")).copy(isPassed = true)
        val unreportedPassed = stop(TimelineTime("22:30"))
        val current = stop(TimelineTime("23:40", actual = "23:58")).copy(isCurrent = true)
        val predicted = stop(TimelineTime("23:50 31-Dec", expected = "00:03 01-Jan"))
        val missing = stop(TimelineTime("23:55 31-Dec"))
        val result = listOf(passed, unreportedPassed, current, predicted, missing).withLiveEstimates(runDate)

        assertEquals(18L, result.totalDelayMinutes)
        assertNull(result.stations[1].arrival.expected)
        assertEquals("00:03 01-Jan", result.stations[3].arrival.expected)
        assertEquals("00:13 2027-01-01", result.stations[4].arrival.expected)
    }

    @Test
    fun overdueDepartureUsesCurrentTimeAndCarriesDifferenceToTheNextStop() {
        val current = stop(TimelineTime("22:00", actual = "22:15")).copy(
            isCurrent = true, day = 1, departure = TimelineTime("22:05 31-Dec")
        )
        val next = stop(TimelineTime("22:50 31-Dec", expected = "23:05 31-Dec")).copy(day = 1)
        val result = listOf(current, next).withLiveEstimates(runDate, LocalDateTime.of(2026, 12, 31, 22, 30))
        assertEquals("22:30 2026-12-31", result.stations[0].departure.expected)
        assertEquals("23:15 2026-12-31", result.stations[1].arrival.expected)
        assertEquals("22:15", result.stations[0].arrival.actual)
    }

    private fun stop(arrival: TimelineTime) = TimelineStation(
        code = "STN",
        name = null,
        distanceKm = null,
        arrival = arrival,
        departure = TimelineTime(null),
        platform = null,
        haltMinutes = null,
        day = null,
        isIntermediate = false
    )
}
