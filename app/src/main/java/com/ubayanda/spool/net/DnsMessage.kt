package com.ubayanda.spool.net

import java.io.ByteArrayOutputStream

enum class DnsChoice(val title: String) {
    OFF("Off"), FASTEST("Fastest"), CLOUDFLARE("Cloudflare"), GOOGLE("Google"), QUAD9("Quad9"), ADGUARD("AdGuard"), CUSTOM("Custom")
}

/** host is the Private DNS name. ip skips a lookup when testing the built-in ones. */
data class DnsProvider(val name: String, val host: String, val ip: String? = null)

object DnsProviders {
    private val builtIn = mapOf(
        DnsChoice.CLOUDFLARE to DnsProvider("Cloudflare", "one.one.one.one", "1.1.1.1"),
        DnsChoice.GOOGLE to DnsProvider("Google", "dns.google", "8.8.8.8"),
        DnsChoice.QUAD9 to DnsProvider("Quad9", "dns.quad9.net", "9.9.9.9"),
        DnsChoice.ADGUARD to DnsProvider("AdGuard", "dns.adguard-dns.com", "94.140.14.14"),
    )
    private val hostname =
        Regex("(?=.{1,253}$)(?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\\.)+[A-Za-z]{2,63}")

    /** The custom name ends up in a shell command, so only real hostnames are accepted. */
    fun isValidHost(host: String) = hostname.matches(host)

    private fun own(custom: String) = if (isValidHost(custom)) DnsProvider("Custom", custom) else null

    /** Every server, for the speed test. */
    fun all(custom: String): List<DnsProvider> = builtIn.values.toList() + listOfNotNull(own(custom))

    fun candidates(choice: DnsChoice, custom: String): List<DnsProvider> {
        val own = own(custom)
        return when (choice) {
            DnsChoice.OFF -> emptyList()
            DnsChoice.FASTEST -> all(custom).filter { it != builtIn[DnsChoice.ADGUARD] }
            DnsChoice.CUSTOM -> listOfNotNull(own)
            else -> listOfNotNull(builtIn[choice])
        }
    }
}

/** Just enough of the DNS wire format to time a lookup. */
object DnsMessage {
    fun query(id: Int, name: String): ByteArray {
        val out = ByteArrayOutputStream()
        fun short(v: Int) {
            out.write(v shr 8 and 0xFF)
            out.write(v and 0xFF)
        }
        short(id)
        short(0x0100) // recursion wanted
        short(1) // one question
        short(0)
        short(0)
        short(0)
        name.split('.').forEach { label ->
            out.write(label.length)
            out.write(label.toByteArray(Charsets.US_ASCII))
        }
        out.write(0)
        short(1) // type A
        short(1) // class IN
        return out.toByteArray()
    }

    /** True for a successful reply to the query with this id. */
    fun isAnswer(id: Int, reply: ByteArray): Boolean =
        reply.size >= 12 &&
            ((reply[0].toInt() and 0xFF) shl 8 or (reply[1].toInt() and 0xFF)) == id &&
            reply[2].toInt() and 0x80 != 0 &&
            reply[3].toInt() and 0x0F == 0
}
