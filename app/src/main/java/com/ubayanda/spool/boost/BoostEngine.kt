package com.ubayanda.spool.boost

import android.app.NotificationManager
import android.content.ContentResolver
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.view.Display
import android.hardware.display.DisplayManager
import com.ubayanda.spool.data.Option
import com.ubayanda.spool.data.Profile
import com.ubayanda.spool.data.Store
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class Step(val name: String, val ok: Boolean, val note: String = "")

object BoostEngine {
    private val mutex = Mutex()

    @Volatile var lastReport: List<Step> = emptyList()
        private set

    suspend fun apply(context: Context, pkg: String, profile: Profile): List<Step> = mutex.withLock {
        val app = context.applicationContext
        val store = Store(app)
        // Never overwrite a snapshot of the real settings with boosted values.
        if (store.sessionActive || store.snapshotKeys().isNotEmpty()) restoreLocked(app)

        store.sessionGame = pkg
        store.sessionActive = true
        val steps = mutableListOf<Step>()

        if (store.enabled(Option.DND)) steps += dnd(app, store)
        if (store.enabled(Option.SYNC)) steps += pauseSync(store)

        val shizuku = ShizukuShell.state() == ShizukuShell.State.READY
        if (shizuku) {
            if (store.enabled(Option.BATTERY_SAVER)) {
                steps += setting(app, store, "Battery saver off", "global", "low_power", "0")
                steps += setting(app, store, "Sticky saver off", "global", "low_power_sticky", "0")
                steps += shell(app, "Adaptive saver off", "cmd power set-adaptive-power-saver-enabled false")
            }
            if (store.enabled(Option.REFRESH)) {
                val hz = maxRefresh(app)
                steps += setting(app, store, "Peak refresh $hz Hz", "system", "peak_refresh_rate", "$hz")
                steps += setting(app, store, "Minimum refresh $hz Hz", "system", "min_refresh_rate", "$hz")
            }
            if (store.enabled(Option.SCANNING)) {
                steps += setting(app, store, "Wi-Fi scanning off", "global", "wifi_scan_always_enabled", "0")
                steps += setting(app, store, "Bluetooth scanning off", "global", "ble_scan_always_enabled", "0")
            }
            if (store.enabled(Option.KILL_APPS)) steps += shell(app, "Background apps cleared", "am kill-all")
            steps += gameMode(app, store, pkg, profile)
        } else {
            val saver = (app.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode
            if (saver) steps += Step("Battery saver is ON", false, "Turn it off in quick settings, or set up Shizuku")
            steps += Step("Deep boost skipped", false, "Shizuku is not ready (see Setup)")
        }
        lastReport = steps
        steps
    }

    suspend fun restore(context: Context) = mutex.withLock { restoreLocked(context.applicationContext) }

    private suspend fun restoreLocked(app: Context) {
        val store = Store(app)
        for (key in store.snapshotKeys()) {
            val old = store.recall(key) ?: continue
            val done = when {
                key == "dnd" -> {
                    val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    if (nm.isNotificationPolicyAccessGranted) {
                        nm.setInterruptionFilter(old.toIntOrNull() ?: NotificationManager.INTERRUPTION_FILTER_ALL)
                    }
                    true
                }
                key == "sync" -> {
                    ContentResolver.setMasterSyncAutomatically(old.toBoolean())
                    true
                }
                key == "gamemode" -> {
                    ShizukuShell.run(app, "cmd game reset $old; cmd game mode standard $old").code != -1
                }
                key.startsWith("set:") -> {
                    val (_, table, name) = key.split(':')
                    val command = if (old == "null") "settings delete $table $name"
                    else "settings put $table $name $old"
                    ShizukuShell.run(app, command).ok
                }
                else -> true
            }
            // Anything that failed (e.g. Shizuku stopped) stays saved and is retried next time.
            if (done) store.forget(key)
        }
        store.sessionActive = false
        store.sessionGame = null
    }

    private fun dnd(app: Context, store: Store): Step {
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) return Step("Do Not Disturb", false, "Grant access in Setup")
        store.remember("dnd", nm.currentInterruptionFilter.toString())
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS)
        return Step("Do Not Disturb on", true)
    }

    private fun pauseSync(store: Store): Step {
        store.remember("sync", ContentResolver.getMasterSyncAutomatically().toString())
        ContentResolver.setMasterSyncAutomatically(false)
        return Step("Account sync paused", true)
    }

    private suspend fun shell(app: Context, name: String, command: String): Step {
        val result = ShizukuShell.run(app, command)
        return Step(name, result.ok, if (result.ok) "" else result.output.take(90))
    }

    private suspend fun setting(
        app: Context, store: Store, name: String, table: String, key: String, value: String,
    ): Step {
        val old = ShizukuShell.run(app, "settings get $table $key")
        if (!old.ok) return Step(name, false, old.output.take(90))
        store.remember("set:$table:$key", old.output.trim())
        return shell(app, name, "settings put $table $key $value")
    }

    private suspend fun gameMode(app: Context, store: Store, pkg: String, p: Profile): List<Step> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return listOf(Step("Game mode", false, "Needs Android 12 or newer"))
        }
        if (!p.performanceMode && p.scale == 100 && p.fps == 0) return emptyList()
        store.remember("gamemode", pkg)
        val steps = mutableListOf<Step>()
        if (p.scale != 100 || p.fps != 0) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val args = buildString {
                    append("--mode 2")
                    if (p.scale != 100) append(" --downscale ${p.scale / 100f}")
                    if (p.fps != 0) append(" --fps ${p.fps}")
                }
                val label = "Scale ${p.scale}%" + if (p.fps != 0) ", ${p.fps} FPS cap" else ""
                // The game must restart to pick up a new render size.
                ShizukuShell.run(app, "am force-stop $pkg")
                steps += shell(app, label, "cmd game set $args $pkg")
            } else {
                steps += Step("Scale / FPS cap", false, "Needs Android 13 or newer")
            }
        }
        if (p.performanceMode) steps += shell(app, "Performance game mode", "cmd game mode performance $pkg")
        return steps
    }

    fun maxRefresh(context: Context): Int {
        val display = (context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager)
            .getDisplay(Display.DEFAULT_DISPLAY)
        return display?.supportedModes?.maxOfOrNull { Math.round(it.refreshRate) } ?: 60
    }
}
