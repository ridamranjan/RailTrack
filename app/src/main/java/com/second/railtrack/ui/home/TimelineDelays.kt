package com.second.railtrack.ui.home

import com.second.railtrack.domain.time.parseRailwayClock
import com.second.railtrack.domain.time.parseRailwayDate
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.MonthDay
import java.time.format.DateTimeFormatterBuilder
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

private val eventDateSuffix = Regex("\\s+(\\d{1,2}-[A-Za-z]{3}(?:-\\d{4})?|\\d{4}-\\d{2}-\\d{2})(?:\\s+IST)?$", RegexOption.IGNORE_CASE)
private val eventMonthDay = DateTimeFormatterBuilder().parseCaseInsensitive()
    .appendPattern("d-MMM").toFormatter(Locale.ENGLISH)

internal fun String.timelineClockText(): String =
    replace(eventDateSuffix, "").removeSuffix(" IST").trim()

internal fun String.timelineDate(originDate: LocalDate?): LocalDate? {
    val suffix = eventDateSuffix.find(this)?.groupValues?.get(1) ?: return null
    parseTrackingDate(suffix)?.let { return it }
    val monthDay = try {
        MonthDay.parse(suffix, eventMonthDay)
    } catch (_: DateTimeParseException) {
        return null
    }
    if (originDate == null) return monthDay.atYear(2000)
    return (originDate.year - 1..originDate.year + 1)
        .map(monthDay::atYear).minByOrNull { abs(ChronoUnit.DAYS.between(originDate, it)) }
}

private fun String?.delayMinutes(): Long? {
    val value = this?.trim() ?: return null
    if (value.equals("on time", ignoreCase = true)) return 0
    value.toLongOrNull()?.let { return it }
    val parts = value.trimStart('+', '-').split(':')
    if (parts.size != 2) return null
    val hours = parts[0].toLongOrNull() ?: return null
    val minutes = parts[1].toLongOrNull()?.takeIf { it in 0..59 } ?: return null
    return (hours * 60 + minutes) * if (value.startsWith('-')) -1 else 1
}

internal fun TimelineTime.delayAt(time: String?, originDate: LocalDate?): Long? {
    if (time == null) return null
    val planned = scheduled ?: return delay.delayMinutes()
    val scheduledClock = parseRailwayClock(planned.timelineClockText()) ?: return delay.delayMinutes()
    val observedClock = parseRailwayClock(time.timelineClockText()) ?: return delay.delayMinutes()
    val plannedDate = planned.timelineDate(originDate)
    val observedDate = time.timelineDate(originDate)
    if (plannedDate != null && observedDate != null) {
        val difference = Duration.between(plannedDate.atTime(scheduledClock), observedDate.atTime(observedClock)).toMinutes()
        if (abs(difference) <= 180 * 1_440L) return difference
    }
    val clockDifference = ChronoUnit.MINUTES.between(scheduledClock, observedClock)
    val reported = delay.delayMinutes()
    if (reported != null && (abs(clockDifference) > 720 || abs(reported) > 720)) return reported
    return Math.floorMod(clockDifference + 720, 1_440L) - 720
}

internal data class TimelineForecast(val stations: List<TimelineStation>, val totalDelayMinutes: Long?)

internal fun List<TimelineStation>.withLiveEstimates(originDate: LocalDate?, now: LocalDateTime? = null): TimelineForecast {
    var lastObservedDelay: Long? = null
    val lastReported = indexOfLast { it.isCurrent || it.isPassed }
    val estimated = mapIndexed { index, station ->
        if (index <= lastReported) {
            lastObservedDelay = station.departure.delayAt(station.departure.actual, originDate)
                ?: station.arrival.delayAt(station.arrival.actual, originDate)
                ?: lastObservedDelay
            station
        } else {
            station.copy(
                arrival = station.arrival.withEstimate(lastObservedDelay, originDate),
                departure = station.departure.withEstimate(lastObservedDelay, originDate)
            )
        }
    }
    if (originDate == null || now == null || lastReported < 0) return TimelineForecast(estimated, lastObservedDelay)
    val firstUpcoming = lastReported + 1
    val current = estimated[lastReported]
    val pendingDeparture = current.departure.takeIf { current.isCurrent && !current.isIntermediate && it.actual == null }
        ?.withEstimate(lastObservedDelay, originDate)
    val nextEvent = pendingDeparture?.estimatedAt(originDate, current.day)
        ?: estimated.drop(firstUpcoming).firstNotNullOfOrNull { station ->
        station.departure.estimatedAt(originDate, station.day)
            ?: station.arrival.estimatedAt(originDate, station.day)
    } ?: return TimelineForecast(estimated, lastObservedDelay)
    val shift = ChronoUnit.MINUTES.between(nextEvent, now.truncatedTo(ChronoUnit.MINUTES))
    if (shift <= 0) return TimelineForecast(estimated, lastObservedDelay)
    return TimelineForecast(estimated.mapIndexed { index, station ->
        when {
            index == lastReported && pendingDeparture != null ->
                station.copy(departure = pendingDeparture.shiftEstimate(originDate, station.day, shift))
            index < firstUpcoming -> station
            else -> station.copy(
                arrival = station.arrival.shiftEstimate(originDate, station.day, shift),
                departure = station.departure.shiftEstimate(originDate, station.day, shift)
            )
        }
    }, lastObservedDelay)
}

private fun TimelineTime.estimatedAt(origin: LocalDate, day: Int?): LocalDateTime? {
    val value = expected ?: scheduled ?: return null
    val clock = parseRailwayClock(value.timelineClockText()) ?: return null
    val explicitDate = value.timelineDate(origin)
    if (explicitDate != null) return explicitDate.atTime(clock)
    val planned = scheduled?.let { parseRailwayClock(it.timelineClockText()) }
    val date = origin.plusDays((day ?: 1) - 1L)
    val offset = if (expected != null && planned != null) delayAt(expected, origin) else null
    return if (offset != null) date.atTime(planned ?: clock).plusMinutes(offset) else date.atTime(clock)
}

private fun TimelineTime.shiftEstimate(origin: LocalDate, day: Int?, shift: Long): TimelineTime {
    val shifted = estimatedAt(origin, day)?.plusMinutes(shift) ?: return this
    return copy(expected = "${shifted.toLocalTime()} ${shifted.toLocalDate()}")
}

private fun TimelineTime.withEstimate(delayMinutes: Long?, originDate: LocalDate?): TimelineTime {
    if (expected != null || delayMinutes == null) return this
    val planned = scheduled ?: return this
    val clock = parseRailwayClock(planned.timelineClockText()) ?: return this
    val date = planned.timelineDate(originDate)
    val estimate = if (date != null) {
        date.atTime(clock).plusMinutes(delayMinutes).let { "${it.toLocalTime()} ${it.toLocalDate()}" }
    } else {
        clock.plusMinutes(delayMinutes).format(DateTimeFormatter.ISO_LOCAL_TIME)
    }
    return copy(expected = estimate, delay = delayMinutes.toString())
}
