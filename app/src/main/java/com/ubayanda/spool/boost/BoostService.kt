package com.ubayanda.spool.boost

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.IBinder
import com.ubayanda.spool.MainActivity
import com.ubayanda.spool.R
import com.ubayanda.spool.data.Store
import com.ubayanda.spool.net.NetworkMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class BoostService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watcher: Job? = null
    private var readout: Job? = null
    private var monitoring = false
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var dnsCheck: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startInForeground()
        if (intent?.action == ACTION_END) {
            readout?.cancel()
            watcher?.cancel()
            scope.launch {
                BoostEngine.restore(this@BoostService)
                stopSelf()
            }
        } else {
            showNetwork()
            watchDns()
            watch()
        }
        return START_NOT_STICKY
    }

    /** With Shizuku we can tell when the game has been closed, and restore automatically. */
    private fun watch() {
        watcher?.cancel()
        val pkg = Store(this).sessionGame ?: return
        watcher = scope.launch {
            var seen = false
            var misses = 0
            while (true) {
                delay(15_000)
                if (ShizukuShell.state() != ShizukuShell.State.READY) continue
                val result = ShizukuShell.run(this@BoostService, "pidof $pkg")
                if (result.code == -1) continue
                if (result.code == 0) {
                    seen = true
                    misses = 0
                } else if (seen && ++misses >= 2) {
                    break
                }
            }
            readout?.cancel()
            BoostEngine.restore(this@BoostService)
            stopSelf()
        }
    }

    /** Re-checks the gaming DNS whenever the phone moves to another network. */
    private fun watchDns() {
        if (networkCallback != null) return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                dnsCheck?.cancel()
                dnsCheck = scope.launch {
                    delay(3000)
                    BoostEngine.guardDns(this@BoostService)
                }
            }
        }
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(callback)
        networkCallback = callback
    }

    /** Live ping in the session notification, refreshed every few seconds. */
    private fun showNetwork() {
        if (!monitoring) {
            monitoring = true
            NetworkMonitor.acquire(this)
        }
        readout?.cancel()
        readout = scope.launch {
            while (true) {
                delay(3000)
                val net = NetworkMonitor.state.value.internet
                val ping = net.averageMs ?: continue
                getSystemService(NotificationManager::class.java).notify(
                    1, notification("Ping $ping ms · jitter ${net.jitterMs ?: 0} ms · loss ${net.lossPercent}%")
                )
            }
        }
    }

    private fun startInForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Gaming session", NotificationManager.IMPORTANCE_LOW)
        )
        val notification = notification("End it to restore your settings")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notification)
        }
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val end = PendingIntent.getService(
            this, 1, Intent(this, BoostService::class.java).setAction(ACTION_END),
            PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("𝙎𝙥𝙤𝙤𝙡 boost is on")
            .setContentText(text)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "End boost", end).build())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    override fun onDestroy() {
        networkCallback?.let { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) }
        scope.cancel()
        if (monitoring) NetworkMonitor.release()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "session"
        private const val ACTION_END = "com.ubayanda.spool.END"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, BoostService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, BoostService::class.java))
        }
    }
}
