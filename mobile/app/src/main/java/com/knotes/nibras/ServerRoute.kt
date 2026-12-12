package com.knotes.nibras

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * Two addresses for the same server and account: the local one (the LAN, e.g. 192.168.0.47) and a
 * second one (e.g. the Tailscale address) used when the first cannot be reached.
 *
 * Every request to the server goes through [interceptor], which rewrites it onto the address in
 * use. The local address is tried first, with a short connect timeout; if it cannot be connected
 * to, the same request goes to the second address, which is then used for a while
 * ([RECHECK_MS]) before the local one is tried again — so coming home switches back on its own.
 *
 * Only a failure to CONNECT moves a request to the other address: the request never left the
 * phone, so sending it again cannot apply a change twice. A timeout while waiting for the reply
 * is passed on as it is.
 */
object ServerRoute {

    enum class Via { LOCAL, SECOND }

    @Volatile private var primary: String = ""
    @Volatile private var second: String = ""
    @Volatile private var secondSince: Long = 0L

    private val _via = MutableStateFlow(Via.LOCAL)
    /** Which address the last request that reached the server used. */
    val via: StateFlow<Via> = _via.asStateFlow()

    fun configure(primaryUrl: String, secondUrl: String) {
        val p = norm(primaryUrl)
        val s = norm(secondUrl).takeIf { it != p }.orEmpty()
        if (p != primary || s != second) {
            primary = p
            second = s
            secondSince = 0L
            _via.value = Via.LOCAL
        }
    }

    /** The address requests go to now — for anything that builds a server link itself. */
    fun current(primaryUrl: String): String =
        if (norm(primaryUrl) == primary && preferSecond()) second else norm(primaryUrl)

    private fun preferSecond() =
        second.isNotEmpty() && secondSince > 0 && System.currentTimeMillis() - secondSince < RECHECK_MS

    val interceptor = Interceptor { chain ->
        val req = chain.request()
        val url = req.url.toString()
        val p = primary
        val s = second
        val path = when {
            s.isEmpty() -> null
            p.isNotEmpty() && url.startsWith(p) -> url.removePrefix(p)
            url.startsWith(s) -> url.removePrefix(s)
            else -> null
        } ?: return@Interceptor chain.proceed(req)

        fun send(base: String, connectMs: Int): Response {
            val target = (base + path).toHttpUrlOrNull() ?: throw IOException("Bad server address: $base")
            return chain.withConnectTimeout(connectMs, TimeUnit.MILLISECONDS)
                .proceed(req.newBuilder().url(target).build())
        }

        val firstIsSecond = preferSecond()
        val first = if (firstIsSecond) s else p
        val other = if (firstIsSecond) p else s
        try {
            send(first, if (firstIsSecond) SECOND_CONNECT_MS else LOCAL_CONNECT_MS).also { reached(firstIsSecond) }
        } catch (e: IOException) {
            if (!couldNotConnect(e)) throw e
            send(other, if (firstIsSecond) LOCAL_CONNECT_MS else SECOND_CONNECT_MS).also { reached(!firstIsSecond) }
        }
    }

    private fun reached(viaSecond: Boolean) {
        if (viaSecond) {
            if (!preferSecond()) secondSince = System.currentTimeMillis()
            _via.value = Via.SECOND
        } else {
            secondSince = 0L
            _via.value = Via.LOCAL
        }
    }

    private fun couldNotConnect(e: IOException): Boolean = when (e) {
        is ConnectException, is NoRouteToHostException, is UnknownHostException -> true
        // OkHttp's connect timeout says so; a read timeout ("timeout", "Read timed out") does not.
        is SocketTimeoutException -> e.message?.contains("connect", ignoreCase = true) == true
        else -> false
    }

    private fun norm(u: String) = u.trim().trimEnd('/')

    /** Short: a LAN address answers at once when the phone is home. */
    private const val LOCAL_CONNECT_MS = 2_500
    private const val SECOND_CONNECT_MS = 8_000
    /** How long the second address is used before the local one is tried again. */
    private const val RECHECK_MS = 3 * 60_000L
}
