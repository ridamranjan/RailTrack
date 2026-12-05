package com.second.railtrack.ui.home

import com.second.railtrack.domain.time.parseRailwayClock
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

internal fun List<TimelineStation>.withJourneyDays(originDate: LocalDate?): List<TimelineStation> {
    var day = 1
    var previousClock: LocalTime? = null

    fun recordTime(scheduled: String?, scheduledDay: Int?): Int {
        val clock = scheduled?.timelineClockText()?.let(::parseRailwayClock)
        val datedDay = originDate?.let { origin ->
            scheduled?.timelineDate(origin)?.let { date ->
                (ChronoUnit.DAYS.between(origin, date) + 1).toInt().takeIf { it > 0 }
            }
        }
        val previous = previousClock
        day = when {
            scheduledDay != null -> scheduledDay
            datedDay != null -> datedDay
            previous != null && clock != null && ChronoUnit.MINUTES.between(previous, clock) <= -720 -> day + 1
            else -> day
        }
        if (clock != null) previousClock = clock
        return day
    }

    return map { station ->
        val arrival = station.arrival.scheduled
        val departure = station.departure.scheduled
        val stationDay = if (arrival != null) {
            recordTime(arrival, station.day).also {
                if (departure != null) recordTime(departure, scheduledDay = null)
            }
        } else {
            recordTime(departure, station.day)
        }
        station.copy(day = stationDay)
    }
}
