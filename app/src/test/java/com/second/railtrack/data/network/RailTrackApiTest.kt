package com.second.railtrack.data.network

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.time.LocalDate
import java.util.concurrent.LinkedBlockingQueue
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class RailTrackApiTest {
    private val requests = LinkedBlockingQueue<Pair<String, String>>()
    private lateinit var server: HttpServer
    private lateinit var api: RailTrackApi

    @Before
    fun startServer() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            requests.add(exchange.requestMethod to exchange.requestURI.toASCIIString())
            val refresh = exchange.requestMethod == "POST"
            val body = (if (refresh) "Cooling down" else "Cached").toByteArray(Charsets.UTF_8)
            if (refresh) exchange.responseHeaders.set("Retry-After", "60")
            exchange.sendResponseHeaders(if (refresh) 429 else 200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        api = RailTrackApi("http://127.0.0.1:${server.address.port}")
    }

    @After
    fun stopServer() {
        server.stop(0)
    }

    @Test
    fun stationSearchReadsCacheAndEncodesNamesByDefault() = runBlocking {
        val response = api.searchStations("New Delhi")

        assertEquals("GET" to "/v1/search/stations?q=New+Delhi", requests.poll())
        assertEquals(RailTrackApiResponse(200, "Cached", null), response)
    }

    @Test
    fun explicitRefreshPreservesTheWorkersRateLimitResponse() = runBlocking {
        val response = api.trainsBetween("ndls", "pnbe", refresh = true)

        assertEquals("POST" to "/v1/search/pair?from=NDLS&to=PNBE", requests.poll())
        assertEquals(RailTrackApiResponse(429, "Cooling down", 60L), response)
    }

    @Test
    fun liveRunUsesTheOriginDateAndPreservesLeadingZeroes() = runBlocking {
        api.trainRun("01234", LocalDate.of(2026, 12, 5))

        assertEquals("GET" to "/v1/runs/01234/2026-12-05", requests.poll())
    }
}
