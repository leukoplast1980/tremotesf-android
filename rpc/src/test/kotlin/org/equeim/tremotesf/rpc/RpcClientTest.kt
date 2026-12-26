// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.rpc

import android.os.SystemClock
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.Credentials
import org.equeim.tremotesf.rpc.requests.SpeedLimits
import org.equeim.tremotesf.rpc.requests.TorrentStatus
import org.equeim.tremotesf.rpc.requests.TransferRate
import org.equeim.tremotesf.rpc.requests.addTorrentLink
import org.equeim.tremotesf.rpc.requests.getSessionStats
import org.equeim.tremotesf.rpc.requests.getSpeedLimits
import org.equeim.tremotesf.rpc.requests.getTorrentsList
import org.equeim.tremotesf.rpc.requests.pauseTorrents
import org.equeim.tremotesf.rpc.requests.setSpeedLimits
import org.equeim.tremotesf.rpc.requests.torrentproperties.getTorrentPeers
import org.equeim.tremotesf.rpc.requests.torrentproperties.setTorrentFilesWanted
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import timber.log.Timber
import java.net.HttpURLConnection
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds

class RpcClientTest {
    private val dispatcher = StandardTestDispatcher()
    private val server = MockWebServer()
    private val client = RpcClient(coroutineScope = TestScope(context = dispatcher), retryOnConnectionFailure = false)

    private class TestTree : Timber.DebugTree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            val time = LocalTime.now()
            System.err.println(
                if (tag != null) {
                    "$time $tag: $message"
                } else {
                    "$time: $message"
                }
            )
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @BeforeEach
    fun before() {
        mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } answers { System.nanoTime().nanoseconds.inWholeMilliseconds }
        Dispatchers.setMain(dispatcher)
        Timber.plant(TestTree())
        server.start()
        client.setConnectionConfiguration(createTestServer())
        client.shouldConnectToServer.value = true
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @AfterEach
    fun after() {
        unmockkStatic(SystemClock::class)
        Dispatchers.resetMain()
        server.close()
        Timber.uprootAll()
    }

    @Test
    fun `Check session stats request`() = runTest {
        server.enqueue(MockResponse(body = TEST_SESSION_STATS_RESPONSE_BODY))
        val stats = client.getSessionStats()
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/stats", request.url.encodedPath)
        assertEquals(1024 * 1024 / 2, stats.downloadSpeed.bytesPerSecond)
        assertEquals(4194304, stats.downloaded.bytes)
    }

    @Test
    fun `Check API path`() = runTest {
        for (apiPath in listOf("/rqbit", "rqbit/")) {
            client.setConnectionConfiguration(createTestServer().copy(apiPath = apiPath))
            server.enqueue(MockResponse(body = TEST_SESSION_STATS_RESPONSE_BODY))
            client.getSessionStats()
            assertEquals("/rqbit/stats", server.takeRequest().url.encodedPath)
        }
    }

    @Test
    fun `Check torrents list`() = runTest {
        server.enqueue(MockResponse(body = TEST_TORRENTS_RESPONSE_BODY))
        val (live, paused, checking) = client.getTorrentsList()
        assertEquals(TorrentStatus.Downloading, live.status)
        assertEquals("/downloads", live.downloadDirectory)
        assertEquals(0.5, live.percentDone)
        assertEquals(61.seconds, live.eta)
        assertEquals(3, live.peersCount)
        assertEquals("/downloads", paused.downloadDirectory)
        assertEquals(TorrentStatus.Paused, paused.status)
        assertTrue(paused.isFinished && paused.isFinishedStateKnown)
        assertEquals(TorrentStatus.Checking, checking.status)
        assertFalse(checking.isFinishedStateKnown)
    }

    @Test
    fun `Check that only needed torrents are paused`() = runTest {
        server.enqueue(MockResponse(body = TEST_TORRENTS_RESPONSE_BODY))
        server.enqueue(MockResponse(body = "{}"))
        client.pauseTorrents(setOf(0, 1))
        server.takeRequest()
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/torrents/aa/pause", request.url.encodedPath)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `Check changing wanted files`() = runTest {
        server.enqueue(MockResponse(body = TEST_DETAILS_RESPONSE_BODY))
        server.enqueue(MockResponse(body = "{}"))
        client.setTorrentFilesWanted("aa", listOf(0, 2), false)
        server.takeRequest()
        val request = server.takeRequest()
        assertEquals("/torrents/aa/update_only_files", request.url.encodedPath)
        assertEquals("""{"only_files":[1]}""", assertNotNull(request.body).utf8())
    }

    @Test
    fun `Check adding magnet link to specific directory without starting`() = runTest {
        server.enqueue(MockResponse(body = """{"id":null,"details":$TEST_DETAILS_RESPONSE_BODY}"""))
        server.enqueue(MockResponse(body = """{"id":0,"details":$TEST_DETAILS_RESPONSE_BODY}"""))
        server.enqueue(MockResponse(body = TEST_TORRENTS_RESPONSE_BODY))
        server.enqueue(MockResponse(body = "{}"))
        client.addTorrentLink("magnet:?xt=urn:btih:aa", "/foo/", start = false)
        assertEquals("true", server.takeRequest().url.queryParameter("list_only"))
        val request = server.takeRequest()
        assertEquals("/foo/multi", request.url.queryParameter("output_folder"))
        assertEquals("magnet:?xt=urn:btih:aa", assertNotNull(request.body).utf8())
        server.takeRequest()
        assertEquals("/torrents/aa/pause", server.takeRequest().url.encodedPath)
    }

    @Test
    fun `Check peers of paused torrent`() = runTest {
        server.enqueue(MockResponse(HttpURLConnection.HTTP_PRECON_FAILED))
        assertEquals(emptyList(), client.getTorrentPeers("aa"))
    }

    @Test
    fun `Check speed limits`() = runTest {
        server.enqueue(MockResponse(body = """{"upload_bps":null,"download_bps":42}"""))
        val limits = client.getSpeedLimits()
        assertEquals(SpeedLimits(download = TransferRate.fromBytesPerSecond(42), upload = null), limits)
        server.enqueue(MockResponse(body = "{}"))
        client.setSpeedLimits(limits)
        server.takeRequest()
        assertEquals("""{"download_bps":42,"upload_bps":null}""", assertNotNull(server.takeRequest().body).utf8())
    }

    @Test
    fun `Check timeout error`() = runTest {
        server.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.Stall).build())
        assertThrows<RpcRequestError.Timeout> { client.getSessionStats() }
    }

    @Test
    fun `Check connection error`() = runTest {
        server.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.ShutdownConnection).build())
        assertThrows<RpcRequestError.NetworkError> { client.getSessionStats() }
    }

    @Test
    fun `Check connection error when reading response body on http status code error`() =
        runTest {
            server.enqueue(
                MockResponse.Builder()
                    .code(HttpURLConnection.HTTP_INTERNAL_ERROR)
                    .body("lol")
                    .onResponseBody(SocketEffect.ShutdownConnection).build()
            )
            assertThrows<RpcRequestError.NetworkError> { client.getSessionStats() }
        }

    @Test
    fun `Check http status code error`() = runTest {
        server.enqueue(MockResponse(HttpURLConnection.HTTP_INTERNAL_ERROR))
        val error = assertThrows<RpcRequestError.UnsuccessfulHttpStatusCode> { client.getSessionStats() }
        assertEquals(HttpURLConnection.HTTP_INTERNAL_ERROR, error.response.code)
    }

    @Test
    fun `Check deserialization error`() = runTest {
        server.enqueue(MockResponse(body = "lol"))
        assertThrows<RpcRequestError.DeserializationError> { client.getSessionStats() }
    }

    @Test
    fun `Check deserialization error due to empty body`() = runTest {
        server.enqueue(MockResponse())
        assertThrows<RpcRequestError.DeserializationError> { client.getSessionStats() }
    }

    @Test
    fun `Check authentication error due to no credentials`() = runTest {
        server.enqueue(MockResponse(HttpURLConnection.HTTP_UNAUTHORIZED))
        assertThrows<RpcRequestError.AuthenticationError> { client.getSessionStats() }
    }

    @Test
    fun `Check authentication error due to invalid credentials`() = runTest {
        client.setConnectionConfiguration(
            createTestServer().copy(
                authentication = true,
                username = "foo",
                password = "bar"
            )
        )
        server.enqueue(MockResponse(HttpURLConnection.HTTP_UNAUTHORIZED))
        assertThrows<RpcRequestError.AuthenticationError> { client.getSessionStats() }
    }

    @Test
    fun `Check authentication`() = runTest {
        val username = "foo"
        val password = "bar"
        client.setConnectionConfiguration(
            createTestServer().copy(
                authentication = true,
                username = username,
                password = password
            )
        )
        server.enqueue(MockResponse(body = TEST_SESSION_STATS_RESPONSE_BODY))
        client.getSessionStats()
        assertEquals(Credentials.basic(username, password), server.takeRequest().headers[AUTHORIZATION_HEADER])
    }

    @Test
    fun `Check rqbit error message`() = runTest {
        server.enqueue(
            MockResponse(
                code = HttpURLConnection.HTTP_BAD_REQUEST,
                body = """{"error_kind":"internal_error","human_readable":"wtf","status":400}"""
            )
        )
        val error = assertThrows<RpcRequestError.UnsuccessfulHttpStatusCode> { client.getSessionStats() }
        assertEquals("wtf", error.errorMessage)
    }

    private fun createTestServer(): Server {
        val url = server.url("/")
        return Server(
            address = url.host,
            port = url.port,
            apiPath = url.encodedPath,
            timeout = 1.seconds,
        )
    }

    private companion object {
        const val TEST_SESSION_STATS_RESPONSE_BODY =
            """{"counters":{"fetched_bytes":4194304,"uploaded_bytes":0,"blocked_incoming":0,"blocked_outgoing":0},"download_speed":{"mbps":0.5,"human_readable":"0.50 MiB/s"},"upload_speed":{"mbps":0.0,"human_readable":"0.00 MiB/s"},"uptime_seconds":6}"""

        const val TEST_DETAILS_RESPONSE_BODY =
            """{"id":0,"info_hash":"aa","name":"multi","output_folder":"/downloads/multi","total_pieces":16,"files":[{"name":"a","components":["a"],"length":3,"included":true},{"name":"b/c","components":["b","c"],"length":3,"included":true},{"name":"d","components":["d"],"length":3,"included":false}]}"""

        val TEST_TORRENTS_RESPONSE_BODY = """
            {"torrents":[
              {"id":0,"info_hash":"aa","name":"multi","output_folder":"/downloads/multi","total_pieces":16,"stats":{"state":"live","file_progress":[50],"error":null,"progress_bytes":50,"uploaded_bytes":0,"total_bytes":100,"finished":false,"live":{"snapshot":{"fetched_bytes":50,"peer_stats":{"live":3,"seen":4}},"download_speed":{"mbps":1.0},"upload_speed":{"mbps":0.0},"time_remaining":{"duration":{"secs":61,"nanos":0},"human_readable":"1m 1s"}}}},
              {"id":1,"info_hash":"bb","name":"single","output_folder":"/downloads","total_pieces":16,"stats":{"state":"paused","file_progress":[100],"error":null,"progress_bytes":100,"uploaded_bytes":0,"total_bytes":100,"finished":true,"live":null}},
              {"id":2,"info_hash":"cc","name":null,"output_folder":"/downloads","total_pieces":16,"stats":{"state":"initializing","initializing_paused":false,"file_progress":[],"error":null,"progress_bytes":10,"uploaded_bytes":0,"total_bytes":100,"finished":false,"live":null}}
            ]}
        """.trimIndent()
    }
}
