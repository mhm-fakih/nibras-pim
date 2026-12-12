package com.knotes.nibras

import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

class ServerRouteTest {

    private val servers = mutableListOf<ServerSocket>()
    private val client = OkHttpClient.Builder().addInterceptor(ServerRoute.interceptor).build()

    /** A server answering every path with its own name and the path asked for. */
    private fun server(name: String): String {
        val ss = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        servers += ss
        thread(isDaemon = true) {
            while (!ss.isClosed) {
                val sock = runCatching { ss.accept() }.getOrNull() ?: break
                sock.use { c ->
                    val reader = c.getInputStream().bufferedReader()
                    val target = reader.readLine().orEmpty().split(" ").getOrElse(1) { "" }
                    while (reader.readLine().orEmpty().isNotEmpty()) Unit
                    val body = "$name $target".toByteArray()
                    c.getOutputStream().apply {
                        write("HTTP/1.1 200 OK\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        write(body)
                        flush()
                    }
                }
            }
        }
        return "http://127.0.0.1:${ss.localPort}"
    }

    /** An address nothing listens on: connecting is refused at once. */
    private fun closedAddress(): String {
        val port = ServerSocket(0).use { it.localPort }
        return "http://127.0.0.1:$port"
    }

    private fun get(url: String) = client.newCall(Request.Builder().url(url).build()).execute().use { it.body!!.string() }

    @Before fun reset() = ServerRoute.configure("", "")
    @After fun stop() = servers.forEach { it.close() }

    @Test fun localIsUsedWhenItAnswers() {
        val local = server("local")
        ServerRoute.configure(local, server("second"))
        assertEquals("local /api/quran", get("$local/api/quran"))
        assertEquals(ServerRoute.Via.LOCAL, ServerRoute.via.value)
    }

    @Test fun unreachableLocalGoesToTheSecondWithTheSamePathAndQuery() {
        val local = closedAddress()
        val second = server("second")
        ServerRoute.configure(local, second)
        assertEquals("second /api/quran/surahs/2?x=1", get("$local/api/quran/surahs/2?x=1"))
        assertEquals(ServerRoute.Via.SECOND, ServerRoute.via.value)
        assertEquals(second, ServerRoute.current(local))
        // And the next request goes there straight away.
        assertEquals("second /page/heartbeatJson", get("$local/page/heartbeatJson"))
    }

    @Test fun withoutASecondAddressRequestsAreLeftAlone() {
        val local = server("local")
        ServerRoute.configure(local, "")
        assertEquals("local /a", get("$local/a"))
    }

    @Test fun otherHostsAreLeftAlone() {
        val other = server("other")
        ServerRoute.configure(closedAddress(), server("second"))
        assertEquals("other /x", get("$other/x"))
    }

    @Test fun changingTheAddressesStartsFromTheLocalOneAgain() {
        val local = closedAddress()
        ServerRoute.configure(local, server("second"))
        get("$local/a")
        val local2 = server("local2")
        ServerRoute.configure(local2, server("second2"))
        assertEquals(ServerRoute.Via.LOCAL, ServerRoute.via.value)
        assertEquals("local2 /b", get("$local2/b"))
    }
}
