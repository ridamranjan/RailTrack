package com.second.railtrack.data.network

import com.second.railtrack.BuildConfig
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class RailTrackApiResponse(
    val statusCode: Int,
    val body: String,
    val retryAfterSeconds: Long?
)

internal class RailTrackApi(private val origin: String = BuildConfig.RAILTRACK_API_ORIGIN) {
    suspend fun health(): RailTrackApiResponse = request("health")

    suspend fun rawTrainInfo(number: String, refresh: Boolean): RailTrackApiResponse =
        request("v1/raw/trains/${trainNumber(number)}/info", refresh)

    suspend fun rawTrainRun(number: String, date: LocalDate, refresh: Boolean, force: Boolean = false): RailTrackApiResponse {
        val path = "v1/raw/runs/${trainNumber(number)}/$date"
        return if (force) request(path, true, "refresh" to "1") else request(path, refresh)
    }

    suspend fun rawTrainsBetween(from: String, to: String, refresh: Boolean): RailTrackApiResponse =
        request("v1/raw/trains/between", refresh, "from" to from, "to" to to)

    suspend fun searchStations(query: String, refresh: Boolean = false): RailTrackApiResponse =
        request("v1/search/stations", refresh, "q" to query.trim())

    suspend fun searchTrains(query: String, refresh: Boolean = false): RailTrackApiResponse =
        request("v1/search/trains", refresh, "q" to query.trim())

    suspend fun trainsBetween(
        from: String,
        to: String,
        refresh: Boolean = false
    ): RailTrackApiResponse = request(
        "v1/search/pair",
        refresh,
        "from" to from.trim().uppercase(Locale.ROOT),
        "to" to to.trim().uppercase(Locale.ROOT)
    )

    suspend fun trainSchedule(number: String, refresh: Boolean = false): RailTrackApiResponse =
        request("v1/trains/${trainNumber(number)}/schedule", refresh)

    suspend fun latestRun(number: String, refresh: Boolean = false): RailTrackApiResponse =
        request("v1/trains/${trainNumber(number)}/latest-run", refresh)

    suspend fun trainRun(
        number: String,
        originDate: LocalDate,
        refresh: Boolean = false
    ): RailTrackApiResponse = request("v1/runs/${trainNumber(number)}/$originDate", refresh)

    // GET reads the shared cache. POST asks the Worker to refresh it.
    private suspend fun request(
        path: String,
        refresh: Boolean = false,
        vararg query: Pair<String, String>
    ): RailTrackApiResponse = withContext(Dispatchers.IO) {
        if (origin.isBlank()) throw IOException("The RailTrack API origin is not configured for this build.")

        val parameters = query.joinToString("&") { (name, value) ->
            "$name=${URLEncoder.encode(value, Charsets.UTF_8.name())}"
        }
        val suffix = if (parameters.isEmpty()) "" else "?$parameters"
        val url = URI.create("${origin.trimEnd('/')}/$path$suffix").toURL()
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.requestMethod = if (refresh) "POST" else "GET"
            connection.setRequestProperty("Accept", "application/json")
            connection.connectTimeout = 8_000
            connection.readTimeout = 30_000
            connection.instanceFollowRedirects = false

            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            RailTrackApiResponse(
                statusCode = status,
                body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty(),
                retryAfterSeconds = connection.getHeaderField("Retry-After")?.toLongOrNull()
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun trainNumber(input: String): String {
        val number = input.trim()
        require(number.length == 5 && number.all { it in '0'..'9' }) {
            "Train number must contain five digits"
        }
        return number
    }
}
