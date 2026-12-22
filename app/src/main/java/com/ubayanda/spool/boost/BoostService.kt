package com.ubayanda.spool.boost

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.ubayanda.spool.MainActivity
import com.ubayanda.spool.R
import com.ubayanda.spool.data.Store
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

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startInForeground()
        if (intent?.action == ACTION_END) {
            watcher?.cancel()
            scope.launch {
                BoostEngine.restore(this@BoostService)
                stopSelf()
            }
        } else {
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
            BoostEngine.restore(this@BoostService)
            stopSelf()
        }
    }

    private fun startInForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Gaming session", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val end = PendingIntent.getService(
            this, 1, Intent(this, BoostService::class.java).setAction(ACTION_END),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("Spool boost is on")
            .setContentText("End it to restore your settings")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "End boost", end).build())
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notification)
        }
    }

    override fun onDestroy() {
        scope.cancel()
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
