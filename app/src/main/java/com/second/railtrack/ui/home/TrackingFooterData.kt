package com.second.railtrack.ui.home

import com.second.railtrack.domain.time.RAILWAY_ZONE
import com.second.railtrack.domain.time.parseRailwayClock
import com.second.railtrack.domain.time.parseRailwayDate
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatterBuilder
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale

internal data class TrackingProgress(
    val distanceKm: Double?,
    val totalKm: Double?,
    val fraction: Double?,
    val nextStop: TrackingArrival?,
    val destination: TrackingArrival
)

internal data class TrackingArrival(
    val name: String?,
    val remainingKm: Double?,
    val timing: TimelineTime
)

internal fun buildTrackingProgress(
    timeline: List<TimelineStation>,
    destination: JourneyStation,
    totalKm: Double?,
    distanceKm: Double?,
    remainingKm: Double?,
    fraction: Double?
): TrackingProgress {
    val finalStation = timeline.lastOrNull()?.takeIf { it.code.equals(destination.code, ignoreCase = true) }
    val total = totalKm?.takeIf { it > 0 } ?: finalStation?.distanceKm?.takeIf { it > 0 }
    val lastReported = timeline.indexOfLast { it.isCurrent || it.isPassed }
    val covered = distanceKm ?: timeline.getOrNull(lastReported)?.distanceKm
        ?: total?.let { length -> remainingKm?.let { (length - it).coerceAtLeast(0.0) } }
    val nextStop = if (lastReported >= 0) {
        timeline.drop(lastReported + 1).firstOrNull { !it.isIntermediate }
    } else {
        timeline.drop(1).firstOrNull { !it.isIntermediate }
    }
    fun distanceTo(target: Double?): Double? =
        if (covered == null || target == null) null else (target - covered).coerceAtLeast(0.0)

    return TrackingProgress(
        distanceKm = covered,
        totalKm = total,
        fraction = fraction ?: if (covered != null && total != null) (covered / total).coerceIn(0.0, 1.0) else null,
        nextStop = nextStop?.let {
            TrackingArrival(it.name ?: it.code, distanceTo(it.distanceKm), it.arrival)
        },
        destination = TrackingArrival(
            name = destination.name ?: destination.code,
            remainingKm = remainingKm ?: distanceTo(total),
            timing = finalStation?.arrival?.withSchedule(TimelineTime(destination.time)) ?: TimelineTime(destination.time)
        )
    )
}

private val trackingMonthDate = DateTimeFormatterBuilder()
    .parseCaseInsensitive()
    .appendPattern("d-MMM-uuuu")
    .toFormatter(Locale.ENGLISH)
    .withResolverStyle(ResolverStyle.STRICT)

internal fun trackingReportTime(value: String?): Instant? {
    val stamp = value?.trim() ?: return null
    val dateText = stamp.substringBefore(' ')
    val clockText = stamp.substringAfter(' ', "").trim().replace(Regex("\\s+IST$", RegexOption.IGNORE_CASE), "")
    val clock = parseRailwayClock(clockText) ?: return null
    val date = parseTrackingDate(dateText) ?: return null
    return date.atTime(clock).atZone(RAILWAY_ZONE).toInstant()
}

internal fun parseTrackingDate(value: String): LocalDate? =
    parseRailwayDate(value) ?: try {
        LocalDate.parse(value, trackingMonthDate)
    } catch (_: DateTimeParseException) {
        null
    }

internal fun trackingUpdateAge(reportTime: Instant, now: Instant): String {
    val minutes = Duration.between(reportTime, now).toMinutes().coerceAtLeast(0)
    return when {
        minutes < 1 -> "Updated just now"
        minutes < 60 -> "Updated $minutes min ago"
        minutes < 1_440 -> "Updated ${minutes / 60}h ago"
        else -> "Updated ${minutes / 1_440}d ago"
    }
}
