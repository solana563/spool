package com.ubayanda.spool.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkStatsTest {
    private fun stats(vararg ms: Double?) = NetworkStats.summarise(ms.toList())
    private fun steady(ms: Double) = NetworkStats.summarise(List(10) { ms })
    private val wifi24 = WifiSignal(-55, 2437)

    @Test fun emptyWindow() {
        val s = stats()
        assertNull(s.averageMs)
        assertNull(s.jitterMs)
        assertEquals(0, s.lossPercent)
    }

    @Test fun jitterIsMeanChangeBetweenReplies() {
        val s = stats(20.0, 30.0, 10.0)
        assertEquals(20, s.averageMs)
        assertEquals(15, s.jitterMs)
        assertEquals(10, s.lastMs)
    }

    @Test fun lossCountsMissingReplies() {
        val s = stats(20.0, null, 20.0, null)
        assertEquals(50, s.lossPercent)
        assertEquals(0, s.jitterMs)
        assertNull(s.lastMs)
    }

    @Test fun parsesPingOutput() {
        assertEquals(23.4, NetworkStats.parsePing("64 bytes from 1.1.1.1: icmp_seq=1 ttl=57 time=23.4 ms")!!, 0.001)
        assertEquals(8.0, NetworkStats.parsePing("time=8 ms")!!, 0.001)
        assertNull(NetworkStats.parsePing("1 packets transmitted, 0 received, 100% packet loss, time 0ms"))
    }

    @Test fun bands() {
        assertEquals(Band.GHZ_24, wifi24.band)
        assertEquals(Band.GHZ_5, WifiSignal(-50, 5180).band)
        assertEquals(Band.GHZ_6, WifiSignal(-50, 5975).band)
        assertEquals(Band.UNKNOWN, WifiSignal(-50, -1).band)
    }

    @Test fun steadyLinkIsGood() {
        assertEquals(Health.GOOD, NetworkStats.diagnose(steady(30.0), steady(3.0), null).health)
    }

    @Test fun tooFewSamples() {
        assertEquals(Health.MEASURING, NetworkStats.diagnose(stats(20.0), null, null).health)
    }

    @Test fun noRepliesIsBad() {
        val dead = NetworkStats.summarise(List(10) { null })
        assertEquals(Health.BAD, NetworkStats.diagnose(dead, null, null).health)
    }

    @Test fun blamesWifiWhenRouterHopSpikes() {
        val spiky = NetworkStats.summarise(List(10) { if (it % 2 == 0) 20.0 else 120.0 })
        val verdict = NetworkStats.diagnose(spiky, spiky, wifi24)
        assertTrue(verdict.advice.contains("5 GHz"))
    }

    @Test fun blamesProviderWhenRouterHopIsClean() {
        val spiky = NetworkStats.summarise(List(10) { if (it % 2 == 0) 20.0 else 120.0 })
        val verdict = NetworkStats.diagnose(spiky, steady(3.0), wifi24)
        assertTrue(verdict.advice.contains("provider"))
    }
}
