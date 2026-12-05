package com.second.railtrack.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrainRouteMapTest {
    private val origin = RouteStop("NDLS", 0.0, RouteCoordinate(28.64, 77.22))
    private val destination = RouteStop("RGD", 100.0, RouteCoordinate(25.03, 85.41))

    @Test
    fun completeLiveRouteAddsIntermediateStationAndUsesItsCoordinates() {
        val intermediate = RouteStop("TKJ", 3.0, RouteCoordinate(28.63, 77.24), isCurrent = true)
        val map = buildTrainRouteMap(
            origin.code, destination.code,
            schedule = listOf(origin, destination),
            timeline = listOf(origin, intermediate, destination),
            currentCode = intermediate.code, distanceKm = null, fraction = null, hasReport = true
        )

        assertEquals(listOf(origin.coordinate, intermediate.coordinate, destination.coordinate), map.route)
        assertEquals(intermediate.coordinate, map.marker)
    }

    @Test
    fun missingCurrentCoordinatesUseDistanceBetweenKnownStations() {
        val unlocated = RouteStop("TKJ", 25.0, coordinate = null)
        val map = buildTrainRouteMap(
            origin.code, destination.code,
            schedule = listOf(origin, destination),
            timeline = listOf(unlocated),
            currentCode = unlocated.code, distanceKm = null, fraction = null, hasReport = true
        )

        assertEquals(27.7375, map.marker!!.latitude, 0.0001)
        assertEquals(79.2675, map.marker.longitude, 0.0001)
        assertTrue(map.isInterpolated)
    }

    @Test
    fun missingMapCoordinatesKeepUsableProgressInSchematic() {
        val map = buildTrainRouteMap(
            origin.code, destination.code,
            schedule = emptyList(),
            timeline = listOf(origin.copy(coordinate = null), destination.copy(coordinate = null)),
            currentCode = null, distanceKm = 40.0, fraction = null, hasReport = true
        )

        assertTrue(map.route.isEmpty())
        assertEquals(0.4, map.schematicProgress)
    }

    @Test
    fun missingReportKeepsPlannedRouteWithoutPosition() {
        val map = buildTrainRouteMap(
            origin.code, destination.code,
            schedule = listOf(origin, destination),
            timeline = emptyList(),
            currentCode = origin.code, distanceKm = 0.0, fraction = 0.0, hasReport = false
        )

        assertEquals(listOf(origin.coordinate, destination.coordinate), map.route)
        assertNull(map.marker)
        assertNull(map.schematicProgress)
    }
}
