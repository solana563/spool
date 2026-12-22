package com.ubayanda.spool.net

import kotlin.math.abs
import kotlin.math.roundToInt

/** Figures for a window of probes. A null probe means no reply. */
data class LinkStats(
    val sent: Int,
    val lastMs: Int?,
    val averageMs: Int?,
    val jitterMs: Int?,
    val lossPercent: Int,
)

enum class Band(val label: String) { GHZ_24("2.4 GHz"), GHZ_5("5 GHz"), GHZ_6("6 GHz"), UNKNOWN("Unknown band") }

data class WifiSignal(val rssiDbm: Int, val frequencyMhz: Int) {
    val band: Band
        get() = when (frequencyMhz) {
            in 2400..2500 -> Band.GHZ_24
            in 4900..5924 -> Band.GHZ_5
            in 5925..7125 -> Band.GHZ_6
            else -> Band.UNKNOWN
        }
    val strength: String
        get() = when {
            rssiDbm >= -55 -> "Excellent"
            rssiDbm >= -67 -> "Good"
            rssiDbm >= -75 -> "Weak"
            else -> "Very weak"
        }
}

enum class Health { MEASURING, GOOD, FAIR, BAD }

data class Verdict(val health: Health, val title: String, val advice: String)

object NetworkStats {
    fun summarise(samples: List<Double?>): LinkStats {
        val replies = samples.filterNotNull()
        // Jitter: average change between one reply and the next.
        val jitter = if (replies.size < 2) null
        else replies.zipWithNext { a, b -> abs(b - a) }.average().roundToInt()
        return LinkStats(
            sent = samples.size,
            lastMs = samples.lastOrNull()?.roundToInt(),
            averageMs = if (replies.isEmpty()) null else replies.average().roundToInt(),
            jitterMs = jitter,
            lossPercent = if (samples.isEmpty()) 0
            else ((samples.size - replies.size) * 100.0 / samples.size).roundToInt(),
        )
    }

    /** Reads the round trip time from the output of the system ping command. */
    fun parsePing(output: String): Double? =
        Regex("time[=<]\\s*([0-9]+(?:\\.[0-9]+)?)\\s*ms").find(output)?.groupValues?.get(1)?.toDoubleOrNull()

    /**
     * @param internet probes to a public server
     * @param router probes to the local gateway, or null if unknown or it never replies
     */
    fun diagnose(internet: LinkStats, router: LinkStats?, wifi: WifiSignal?): Verdict {
        if (internet.sent < 5) return Verdict(Health.MEASURING, "Measuring", "Give it a few seconds.")
        val average = internet.averageMs
            ?: return Verdict(Health.BAD, "No reply", "Check that you are online.")

        val jitter = internet.jitterMs ?: 0
        val bad = internet.lossPercent >= 5 || jitter >= 30 || average >= 150
        val fair = internet.lossPercent >= 2 || jitter >= 10 || average >= 80
        val health = if (bad) Health.BAD else if (fair) Health.FAIR else Health.GOOD

        if (health == Health.GOOD) {
            val advice = if (wifi?.band == Band.GHZ_24) "Stable now, but 5 GHz is less prone to interference."
            else "Ping is steady."
            return Verdict(health, "Good for gaming", advice)
        }

        val routerAverage = router?.averageMs
        val localProblem = router != null &&
            (router.lossPercent >= 5 || (router.jitterMs ?: 0) >= 10 || (routerAverage ?: 0) >= 30)
        val title = if (health == Health.BAD) "Unstable" else "Some spikes"
        val advice = when {
            wifi != null && wifi.rssiDbm < -70 -> "Weak Wi-Fi signal. Move closer to the router."
            localProblem && wifi?.band == Band.GHZ_24 -> "Spikes start on your Wi-Fi. Switch to 5 GHz."
            localProblem && wifi != null -> "Spikes start on your Wi-Fi, before the internet."
            router != null -> "Your link to the router is fine. The delay is further out, likely your provider."
            wifi == null -> "You are not on Wi-Fi. Mobile signal or your provider is the likely cause."
            else -> "Can't tell whether Wi-Fi or your provider is the cause."
        }
        return Verdict(health, title, advice)
    }
}
