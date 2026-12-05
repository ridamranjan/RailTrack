package com.second.railtrack.data.railway

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RailwayDirectoryTest {
    @Test
    fun exactCodesRankFirstAndLeadingZerosArePreserved() {
        val directory = RailwayDirectory.read(
            "01230\tFestival Special\n01231\tFestival Special\n12300\tCity Express".reader().buffered()
        )

        assertEquals("01230", directory.resolve(" 01230 ")?.code)
        assertEquals(listOf("01231"), directory.suggestions("01231").map { it.code })
        assertEquals(listOf("01230", "01231"), directory.suggestions("0123").map { it.code })
        assertNull(directory.resolve("Festival Special"))
    }

    @Test
    fun matchesMixedNameAndCodeAndCommonSpellingVariants() {
        val stations = RailwayDirectory(listOf(RailwayEntry("PNBE", "Patna Jn")))
        val trains = RailwayDirectory(listOf(RailwayEntry("12392", "Shramjeevi Express")))

        assertEquals("PNBE", stations.resolve("Patna Junction")?.code)
        assertEquals("PNBE", stations.suggestions("PATNA PNBE").single().code)
        assertEquals("12392", trains.resolve("Shramjivi Exp")?.code)
        assertEquals("12392", trains.suggestions("shram ex").single().code)
        assertTrue(trains.suggestions("no such train").isEmpty())
    }

    @Test
    fun exactNameRanksAheadOfOtherMatchesAndSuggestionsAreBounded() {
        val directory = RailwayDirectory(
            (1..9).map { RailwayEntry("N$it", "New Town $it") } + RailwayEntry("NT", "New Town")
        )
        val matches = directory.suggestions("new town")

        assertEquals("NT", matches.first().code)
        assertEquals(6, matches.size)
        assertTrue(directory.suggestions("   ").isEmpty())
    }
}
