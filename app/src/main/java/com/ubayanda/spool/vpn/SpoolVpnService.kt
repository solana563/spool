package com.ubayanda.spool.vpn

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A local dead end for blocked apps. Only they are routed into it, and nothing is ever
 * read from the tunnel, so their traffic is dropped. The game never enters it, and no
 * data leaves the phone through this service.
 */
class SpoolVpnService : VpnService() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val blocked = intent?.getStringArrayListExtra(EXTRA_BLOCKED).orEmpty()
        val started = establish(blocked)
        pending?.complete(started)
        if (!started) stopSelf()
        return START_NOT_STICKY
    }

    private fun establish(blocked: List<String>): Boolean = try {
        val builder = Builder()
            .setSession("Spool")
            .addAddress("10.111.0.1", 32)
            .addAddress("fd00:111::1", 128)
            .addRoute("0.0.0.0", 0)
            .addRoute("::", 0)
        val added = blocked.count { runCatching { builder.addAllowedApplication(it) }.isSuccess }
        // With no allowed apps Android would route the whole phone, game included.
        if (added == 0) {
            false
        } else {
            close()
            tunnel = builder.establish()
            tunnel != null
        }
    } catch (e: Exception) {
        false
    }

    override fun onRevoke() {
        close()
        stopSelf()
    }

    override fun onDestroy() {
        close()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_BLOCKED = "blocked"

        @Volatile private var tunnel: ParcelFileDescriptor? = null
        @Volatile private var pending: CompletableDeferred<Boolean>? = null

        private fun close() {
            runCatching { tunnel?.close() }
            tunnel = null
        }

        suspend fun start(context: Context, blocked: List<String>): Boolean {
            val result = CompletableDeferred<Boolean>()
            pending = result
            val intent = Intent(context, SpoolVpnService::class.java)
                .putStringArrayListExtra(EXTRA_BLOCKED, ArrayList(blocked))
            if (runCatching { context.startService(intent) }.getOrNull() == null) return false
            return withTimeoutOrNull(5000) { result.await() } ?: false
        }

        fun stop(context: Context) {
            close()
            context.stopService(Intent(context, SpoolVpnService::class.java))
        }
    }
}
