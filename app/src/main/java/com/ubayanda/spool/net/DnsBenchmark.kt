package com.ubayanda.spool.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class DnsResult(val provider: DnsProvider, val millis: Int?)

/** Times lookups over DNS-over-TLS, the same protocol Android's Private DNS uses. */
object DnsBenchmark {
    private const val PORT = 853
    private const val TIMEOUT_MS = 1500
    private val names = listOf("google.com", "cloudflare.com", "example.com")

    /** Fastest first; unreachable servers last. */
    suspend fun run(providers: List<DnsProvider>): List<DnsResult> = coroutineScope {
        providers.map { async { DnsResult(it, probe(it)) } }
            .awaitAll()
            .sortedBy { it.millis ?: Int.MAX_VALUE }
    }

    /** Median lookup time, or null if the server is unreachable or its certificate is wrong. */
    suspend fun probe(provider: DnsProvider): Int? = withContext(Dispatchers.IO) {
        try {
            Socket().use { plain ->
                plain.connect(InetSocketAddress(provider.ip ?: provider.host, PORT), TIMEOUT_MS)
                plain.soTimeout = TIMEOUT_MS
                val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                (factory.createSocket(plain, provider.host, PORT, true) as SSLSocket).use { tls ->
                    tls.sslParameters = tls.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
                    tls.startHandshake()
                    val input = DataInputStream(tls.inputStream)
                    val output = DataOutputStream(tls.outputStream)
                    val times = names.mapIndexed { index, name ->
                        val id = 0x5300 + index
                        val query = DnsMessage.query(id, name)
                        val start = System.nanoTime()
                        // Over TCP each message is prefixed with its length, sent in one write.
                        output.write(byteArrayOf((query.size shr 8).toByte(), query.size.toByte()) + query)
                        output.flush()
                        val reply = ByteArray(input.readUnsignedShort())
                        input.readFully(reply)
                        check(DnsMessage.isAnswer(id, reply))
                        ((System.nanoTime() - start) / 1_000_000).toInt()
                    }
                    times.sorted()[times.size / 2]
                }
            }
        } catch (e: Exception) {
            null
        }
    }
}
