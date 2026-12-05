package com.second.railtrack.data.railway

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LatestOriginDateTest {
    @Test
    fun sundayOnlyTrainUsesPreviousSundayBeforeDeparture() {
        val india = ZoneId.of("Asia/Kolkata")
        val sundayMorning = ZonedDateTime.of(2026, 12, 6, 11, 0, 0, 0, india)
        val departure = LocalTime.of(14, 5)

        assertEquals(LocalDate.of(2026, 11, 29), latestOriginDate("0000001", departure, sundayMorning))
        assertEquals(LocalDate.of(2026, 12, 6), latestOriginDate("0000001", departure, sundayMorning.plusHours(4)))
    }

    @Test
    fun dayMaskUsesIndiaDateEvenWhenUtcIsStillYesterday() {
        val sundayEveningUtc = ZonedDateTime.parse("2026-12-06T19:30:00Z")

        assertEquals(LocalDate.of(2026, 12, 7), latestOriginDate("1101111", LocalTime.MIDNIGHT, sundayEveningUtc))
        assertNull(latestOriginDate("-------", null, sundayEveningUtc))
        assertNull(latestOriginDate("0000000", null, sundayEveningUtc))
    }
}
