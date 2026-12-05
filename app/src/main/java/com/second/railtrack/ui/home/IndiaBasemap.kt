package com.second.railtrack.ui.home

import android.content.res.AssetManager
import org.json.JSONArray

internal data class IndiaState(val name: String, val boundaries: List<List<RouteCoordinate>>, val label: RouteCoordinate)

internal fun readIndiaBasemap(assets: AssetManager): List<IndiaState> {
    val states = JSONArray(assets.open("railway/india-states.json").bufferedReader().use { it.readText() })
    return (0 until states.length()).map { index ->
        val state = states.getJSONArray(index)
        val rings = state.getJSONArray(1)
        val boundaries = (0 until rings.length()).map { ringIndex ->
            val ring = rings.getJSONArray(ringIndex)
            (0 until ring.length()).map { pointIndex ->
                val point = ring.getJSONArray(pointIndex)
                RouteCoordinate(point.getDouble(1), point.getDouble(0))
            }
        }
        val main = boundaries.maxBy { it.size }
        IndiaState(
            state.getString(0), boundaries,
            RouteCoordinate(main.map { it.latitude }.average(), main.map { it.longitude }.average())
        )
    }
}
