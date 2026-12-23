package com.ubayanda.spool.boost

import android.app.NotificationManager
import android.content.ContentResolver
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.Display
import android.hardware.display.DisplayManager
import com.ubayanda.spool.data.Option
import com.ubayanda.spool.data.Profile
import com.ubayanda.spool.data.Store
import com.ubayanda.spool.data.planGameMode
import com.ubayanda.spool.net.DnsBenchmark
import com.ubayanda.spool.net.DnsChoice
import com.ubayanda.spool.net.DnsProviders
import com.ubayanda.spool.vpn.SpoolVpnService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
        fun wanted(option: Option) = store.enabled(option) && profile.allows(option)
        steps += Step("${profile.mode.title} profile", true)

        if (store.enabled(Option.DND)) steps += dnd(app, store)
        if (store.enabled(Option.SYNC)) steps += pauseSync(store)

        val shizuku = ShizukuShell.state() == ShizukuShell.State.READY
        if (shizuku) {
            if (wanted(Option.BATTERY_SAVER)) {
                steps += setting(app, store, "Battery saver off", "global", "low_power", "0")
                steps += setting(app, store, "Sticky saver off", "global", "low_power_sticky", "0")
                steps += shell(app, "Adaptive saver off", "cmd power set-adaptive-power-saver-enabled false")
            }
            if (wanted(Option.REFRESH)) {
                val hz = maxRefresh(app)
                steps += setting(app, store, "Peak refresh $hz Hz", "system", "peak_refresh_rate", "$hz")
                steps += setting(app, store, "Minimum refresh $hz Hz", "system", "min_refresh_rate", "$hz")
            }
            if (wanted(Option.SCANNING)) {
                steps += setting(app, store, "Wi-Fi scanning off", "global", "wifi_scan_always_enabled", "0")
                steps += setting(app, store, "Bluetooth scanning off", "global", "ble_scan_always_enabled", "0")
            }
            if (wanted(Option.KILL_APPS)) steps += shell(app, "Background apps cleared", "am kill-all")
            steps += gameMode(app, store, pkg, profile)
            if (store.dnsChoice != DnsChoice.OFF) steps += gamingDns(app, store)
        } else {
            val saver = (app.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode
            if (saver) steps += Step("Battery saver is ON", false, "Turn it off in quick settings, or set up Shizuku")
            steps += Step("Deep boost skipped", false, "Shizuku is not ready (see Setup)")
            if (store.dnsChoice != DnsChoice.OFF) steps += Step("Gaming DNS", false, "Needs Shizuku")
        }
        // Works without Shizuku too, through the VPN fallback.
        if (wanted(Option.BLOCK_NETWORK)) steps += Firewall.block(app, store, pkg)
        lastReport = steps
        steps
    }

    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Returns a game to Android's defaults, if Spool ever changed it. */
    fun clearGame(context: Context, pkg: String) {
        val app = context.applicationContext
        background.launch {
            mutex.withLock {
                val store = Store(app)
                if (store.appliedGame(pkg) != null) {
                    val result = ShizukuShell.run(app, "cmd game reset $pkg; cmd game mode standard $pkg")
                    if (result.code != -1) store.setAppliedGame(pkg, null)
                }
            }
        }
    }

    suspend fun restore(context: Context) = mutex.withLock { restoreLocked(context.applicationContext) }

    private suspend fun restoreLocked(app: Context) {
        val store = Store(app)
        restoreKeys(app, store, store.snapshotKeys())
        store.sessionActive = false
        store.sessionGame = null
        store.sessionDns = null
    }

    private suspend fun restoreKeys(app: Context, store: Store, keys: List<String>) {
        for (key in keys) {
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
                key == Firewall.KEY_FIREWALL -> Firewall.unblock(app, old)
                key == Firewall.KEY_VPN -> {
                    SpoolVpnService.stop(app)
                    true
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
    }

    /** Switches Private DNS, but only to a server that has just answered. */
    private suspend fun gamingDns(app: Context, store: Store): List<Step> {
        val candidates = DnsProviders.candidates(store.dnsChoice, store.customDns)
        if (candidates.isEmpty()) return listOf(Step("Gaming DNS", false, "Enter a valid custom hostname"))
        val best = DnsBenchmark.run(candidates).first()
        val millis = best.millis
            ?: return listOf(Step("Gaming DNS", false, "No answer on this network, DNS left unchanged"))

        // Name first, so the mode never points at an empty or old server.
        val name = setting(
            app, store, "DNS: ${best.provider.name} ($millis ms)",
            "global", "private_dns_specifier", best.provider.host,
        )
        if (!name.ok) return listOf(name)
        store.sessionDns = best.provider.host
        return listOf(name, setting(app, store, "Private DNS on", "global", "private_dns_mode", "hostname"))
    }

    /**
     * Some networks block Private DNS, which would cut off the internet mid-game.
     * Call after a network change; puts the old DNS back if ours stops answering.
     */
    suspend fun guardDns(context: Context) = mutex.withLock {
        val app = context.applicationContext
        val store = Store(app)
        val host = store.sessionDns ?: return@withLock
        val provider = DnsProviders.all(host).firstOrNull { it.host == host }
            ?: return@withLock
        if (DnsBenchmark.probe(provider) != null) return@withLock
        delay(2000)
        if (DnsBenchmark.probe(provider) != null) return@withLock

        restoreKeys(app, store, store.snapshotKeys().filter { "private_dns" in it })
        store.sessionDns = null
        lastReport = lastReport + Step("Gaming DNS removed", false, "It stopped answering on this network")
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
        val canOverride = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val boot = Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, 0)
        val plan = planGameMode(pkg, p, store.appliedGame(pkg), boot, canOverride)

        val steps = mutableListOf<Step>()
        if (p.hasOverride && !canOverride) {
            steps += Step("Scale / FPS cap", false, "Needs Android 13 or newer")
        }
        if (plan.commands.isEmpty()) {
            if (plan.signature != null) steps += Step("Game settings already in place", true)
            return steps
        }

        // Only a changed resolution or FPS cap closes the game, and only if it is open.
        if (plan.restart && ShizukuShell.run(app, "pidof $pkg").code == 0) {
            steps += shell(app, "Game restarted for new settings", "am force-stop $pkg")
        }
        val results = plan.commands.map { command ->
            val label = when {
                command.startsWith("cmd game reset") -> "Old resolution removed"
                command.startsWith("cmd game set") ->
                    "Scale ${p.scale}%" + if (p.fps != 0) ", ${p.fps} FPS cap" else ""
                else -> "${p.mode.title} game mode"
            }
            shell(app, label, command)
        }
        // Forget a failed apply so it is tried again next launch.
        if (results.all { it.ok }) store.setAppliedGame(pkg, plan.signature)
        return steps + results
    }

    fun maxRefresh(context: Context): Int {
        val display = (context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager)
            .getDisplay(Display.DEFAULT_DISPLAY)
        return display?.supportedModes?.maxOfOrNull { Math.round(it.refreshRate) } ?: 60
    }
}
