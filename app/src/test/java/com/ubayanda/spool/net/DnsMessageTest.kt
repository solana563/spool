package com.ubayanda.spool.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsMessageTest {
    @Test fun queryIsEncoded() {
        val q = DnsMessage.query(0x1234, "a.io")
        val expected = byteArrayOf(0x12, 0x34, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0, 1, 97, 2, 105, 111, 0, 0, 1, 0, 1)
        assertEquals(expected.toList(), q.toList())
    }

    @Test fun repliesAreChecked() {
        val ok = byteArrayOf(0x12, 0x34, 0x81.toByte(), 0x80.toByte(), 0, 1, 0, 1, 0, 0, 0, 0)
        assertTrue(DnsMessage.isAnswer(0x1234, ok))
        assertEquals(false, DnsMessage.isAnswer(0x9999, ok))
        assertEquals(false, DnsMessage.isAnswer(0x1234, ok.copyOf().also { it[3] = 0x82.toByte() }))
        assertEquals(false, DnsMessage.isAnswer(0x1234, ok.copyOf(5)))
    }

    @Test fun customHostCannotInjectCommands() {
        assertTrue(DnsProviders.isValidHost("abc123.dns.nextdns.io"))
        listOf("", "1.1.1.1", "dns.google; reboot", "a b.com", "\$(id).com", "dns.google\n").forEach {
            assertEquals(false, DnsProviders.isValidHost(it))
        }
    }

    @Test fun candidatesFollowTheChoice() {
        assertEquals(3, DnsProviders.candidates(DnsChoice.FASTEST, "").size)
        assertEquals(4, DnsProviders.candidates(DnsChoice.FASTEST, "my.dns.example").size)
        assertEquals(0, DnsProviders.candidates(DnsChoice.CUSTOM, "bad host").size)
        assertEquals("dns.quad9.net", DnsProviders.candidates(DnsChoice.QUAD9, "").single().host)
    }

    @Test fun adguardIsOnlyUsedWhenPicked() {
        val host = "dns.adguard-dns.com"
        assertEquals(host, DnsProviders.candidates(DnsChoice.ADGUARD, "").single().host)
        assertTrue(DnsProviders.candidates(DnsChoice.FASTEST, "").none { it.host == host })
        assertTrue(DnsProviders.all("").any { it.host == host })
    }
}
