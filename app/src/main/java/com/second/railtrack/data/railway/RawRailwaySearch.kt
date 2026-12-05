package com.second.railtrack.data.railway

import android.util.AtomicFile
import com.second.railtrack.data.network.RailTrackApi
import com.second.railtrack.data.network.RailTrackApiResponse
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

private val INDIA = ZoneId.of("Asia/Kolkata")
private val RUNNING_DAYS = Regex("[01]{7}")
private val REPORT_DATES = listOf(
    DateTimeFormatter.ISO_LOCAL_DATE,
    DateTimeFormatter.ofPattern("dd-MM-uuuu", Locale.ROOT),
    DateTimeFormatter.ofPattern("dd-MMM-uuuu", Locale.ENGLISH)
)

internal data class RawRailwayResult(
    val info: String? = null,
    val live: String? = null,
    val between: String? = null,
    val originDate: LocalDate? = null,
    val note: String? = null
)

internal class RawRailwaySearch(
    private val storage: File,
    private val api: RailTrackApi = RailTrackApi(),
    private val clock: Clock = Clock.systemUTC()
) {
    suspend fun train(number: String, refreshLive: Boolean = false): RawRailwayResult {
        val info = load("info-$number", accepts = {
            it.optJSONObject("trainInfo")?.optString("train_no") == number
        }) { refresh -> api.rawTrainInfo(number, refresh) }

        val trainInfo = JSONObject(info).getJSONObject("data").getJSONObject("trainInfo")
        val now = ZonedDateTime.now(clock).withZoneSameInstant(INDIA)
        val departure = runCatching { LocalTime.parse(trainInfo.optString("from_time")) }.getOrNull()
        val date = latestOriginDate(trainInfo.optString("running_days"), departure, now)
            ?: return RawRailwayResult(info = info, note = "Train info does not include a usable running schedule.")

        if (date.isBefore(now.toLocalDate().minusDays(5))) {
            return RawRailwayResult(
                info = info,
                originDate = date,
                note = "The last scheduled departure is outside RailKit’s live-tracking window."
            )
        }
        return try {
            val live = load("track-$number", force = refreshLive, accepts = {
                it.optString("trainNo") == number && reportDate(it.optString("date")) == date
            }) { refresh -> api.rawTrainRun(number, date, refresh, force = refreshLive) }
            RawRailwayResult(info = info, live = live, originDate = date)
        } catch (error: IOException) {
            RawRailwayResult(info = info, originDate = date, note = error.message)
        }
    }

    suspend fun between(from: String, to: String): RawRailwayResult =
        RawRailwayResult(between = load("between-$from-$to") { refresh ->
            api.rawTrainsBetween(from, to, refresh)
        })

    private suspend fun load(
        key: String,
        force: Boolean = false,
        accepts: ((JSONObject) -> Boolean)? = null,
        request: suspend (refresh: Boolean) -> RailTrackApiResponse
    ): String = withContext(Dispatchers.IO) {
        val file = AtomicFile(File(storage, "$key.json"))
        if (!force) {
            val local = try {
                file.readFully().toString(Charsets.UTF_8)
            } catch (_: IOException) {
                null
            }
            if (local != null && valid(local, accepts)) return@withContext local
        }

        var result = request(force)
        if (!force && result.statusCode == 404) {
            result = request(true)
            if (result.statusCode == 429 && result.retryAfterSeconds == 2L) {
                repeat(3) {
                    if (result.statusCode == 200) return@repeat
                    delay(2_000)
                    result = request(false)
                }
            }
        }

        if (result.statusCode !in 200..299) {
            val error = try {
                JSONObject(result.body).optString("error").ifBlank { null }
            } catch (_: JSONException) {
                null
            }
            throw IOException(error ?: "Railway lookup failed (HTTP ${result.statusCode}).")
        }
        if (!valid(result.body, accepts)) throw IOException("RailKit returned data for a different or invalid search.")

        val output = file.startWrite()
        try {
            output.write(result.body.toByteArray(Charsets.UTF_8))
            file.finishWrite(output)
        } catch (error: IOException) {
            file.failWrite(output)
            throw error
        }
        result.body
    }

    private fun valid(raw: String, accepts: ((JSONObject) -> Boolean)?): Boolean = try {
        val root = JSONObject(raw)
        root.optBoolean("success") && if (accepts != null) {
            root.optJSONObject("data")?.let(accepts) == true
        } else {
            root.optJSONArray("data") != null
        }
    } catch (_: JSONException) {
        false
    }
}

internal fun latestOriginDate(mask: String, departure: LocalTime?, now: ZonedDateTime): LocalDate? {
    if (!RUNNING_DAYS.matches(mask)) return null
    val inIndia = now.withZoneSameInstant(INDIA)
    val today = inIndia.toLocalDate()
    return (0L..7L).asSequence().map(today::minusDays).firstOrNull { date ->
        mask[date.dayOfWeek.value - 1] == '1' &&
            (date != today || departure == null || !inIndia.toLocalTime().isBefore(departure))
    }
}

private fun reportDate(value: String): LocalDate? =
    REPORT_DATES.firstNotNullOfOrNull { format -> runCatching { LocalDate.parse(value, format) }.getOrNull() }
