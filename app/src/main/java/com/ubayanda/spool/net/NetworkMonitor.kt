package com.ubayanda.spool.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit

enum class Transport { WIFI, MOBILE, OTHER, NONE }

data class NetState(
    val transport: Transport = Transport.NONE,
    val wifi: WifiSignal? = null,
    val history: List<Double?> = emptyList(),
    val internet: LinkStats = NetworkStats.summarise(emptyList()),
    val router: LinkStats? = null,
    val verdict: Verdict = NetworkStats.diagnose(NetworkStats.summarise(emptyList()), null, null),
    /** True when ICMP is blocked and we time a TCP connection instead. */
    val usingTcp: Boolean = false,
)

/**
 * One shared sampler. Call acquire() while something needs live figures and release() after.
 * Both must be called from the main thread.
 */
object NetworkMonitor {
    private const val INTERVAL_MS = 1000L
    private const val WINDOW = 60
    private const val HOST = "1.1.1.1"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(NetState())
    val state: StateFlow<NetState> = _state.asStateFlow()

    private var users = 0
    private var job: Job? = null

    fun acquire(context: Context) {
        if (users++ == 0) {
            val app = context.applicationContext
            job = scope.launch { sample(app) }
        }
    }

    fun release() {
        if (users > 0 && --users == 0) {
            job?.cancel()
            job = null
        }
    }

    private suspend fun sample(app: Context) = coroutineScope {
        val connectivity = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val power = app.getSystemService(Context.POWER_SERVICE) as PowerManager
        val internet = ArrayDeque<Double?>()
        val router = ArrayDeque<Double?>()
        var network: Any? = null
        var icmpFailures = 0
        var icmpWorked = false
        var useTcp = false
        var next = SystemClock.elapsedRealtime()

        while (isActive) {
            // Nothing to measure with the screen off.
            if (!power.isInteractive) {
                delay(2000)
                next = SystemClock.elapsedRealtime()
                continue
            }

            val active = connectivity.activeNetwork
            if (active != network) {
                // Old samples say nothing about the new connection.
                network = active
                internet.clear()
                router.clear()
                icmpFailures = 0
                icmpWorked = false
                useTcp = false
            }

            val capabilities = active?.let { connectivity.getNetworkCapabilities(it) }
            val transport = when {
                capabilities == null -> Transport.NONE
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Transport.WIFI
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Transport.MOBILE
                else -> Transport.OTHER
            }
            val gateway = if (transport == Transport.WIFI) {
                active?.let { connectivity.getLinkProperties(it) }?.routes
                    ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
                    ?.gateway?.hostAddress
            } else {
                null
            }

            val routerProbe = async { gateway?.let { ping(it) } }
            val reply = if (useTcp) {
                tcp()
            } else {
                ping(HOST).also {
                    if (it != null) icmpWorked = true
                    else if (!icmpWorked && ++icmpFailures >= 3 && tcp() != null) {
                        // Ping is blocked here, not the connection. Start again with TCP.
                        useTcp = true
                        internet.clear()
                    }
                }
            }
            val routerReply = routerProbe.await()
            ensureActive()

            internet.addLast(reply)
            if (internet.size > WINDOW) internet.removeFirst()
            if (gateway != null) {
                router.addLast(routerReply)
                if (router.size > WINDOW) router.removeFirst()
            } else {
                router.clear()
            }

            val wifi = if (transport == Transport.WIFI) wifiSignal(app) else null
            val internetStats = NetworkStats.summarise(internet.toList())
            // Many routers ignore ping. Silence from start to finish is not packet loss.
            val routerStats = if (router.any { it != null }) NetworkStats.summarise(router.toList()) else null
            _state.value = NetState(
                transport, wifi, internet.toList(), internetStats, routerStats,
                NetworkStats.diagnose(internetStats, routerStats, wifi), useTcp,
            )

            // Schedule against the clock so slow probes don't stretch the interval.
            next += INTERVAL_MS
            val wait = next - SystemClock.elapsedRealtime()
            if (wait > 0) delay(wait) else next = SystemClock.elapsedRealtime()
        }
    }

    private fun ping(host: String): Double? = try {
        val process = ProcessBuilder("/system/bin/ping", "-n", "-c", "1", "-W", "1", host)
            .redirectErrorStream(true).start()
        try {
            if (process.waitFor(1500, TimeUnit.MILLISECONDS)) {
                NetworkStats.parsePing(process.inputStream.bufferedReader().readText())
            } else {
                null
            }
        } finally {
            process.destroy()
        }
    } catch (e: Exception) {
        null
    }

    private fun tcp(): Double? = try {
        Socket().use {
            val start = System.nanoTime()
            it.connect(InetSocketAddress(HOST, 443), 1000)
            (System.nanoTime() - start) / 1_000_000.0
        }
    } catch (e: Exception) {
        null
    }

    // connectionInfo is deprecated, but still gives signal and frequency without location access.
    @Suppress("DEPRECATION")
    private fun wifiSignal(app: Context): WifiSignal? = try {
        val info = (app.getSystemService(Context.WIFI_SERVICE) as WifiManager).connectionInfo
        if (info == null || info.rssi <= -127) null else WifiSignal(info.rssi, info.frequency)
    } catch (e: Exception) {
        null
    }
}
