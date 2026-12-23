package com.ubayanda.spool.boost

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.provider.Settings
import com.ubayanda.spool.data.Store
import com.ubayanda.spool.vpn.SpoolVpnService

/**
 * Cuts background apps off from the internet while a game runs.
 * Uses Android's own per-app firewall through Shizuku (Android 13+), with a local VPN as fallback.
 */
object Firewall {
    /** Launchable apps that are allowed to be blocked. */
    fun blockable(context: Context): List<Candidate> {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .map { Candidate(it.packageName, it.uid, it.flags and ApplicationInfo.FLAG_SYSTEM != 0) }
        val vpnApps = pm.queryIntentServices(Intent(VpnService.SERVICE_INTERFACE), 0)
            .map { it.serviceInfo.packageName }
            .toSet()
        return BlockList.blockable(apps, context.packageName, vpnApps)
    }

    suspend fun block(app: Context, store: Store, game: String): Step {
        val targets = BlockList.forSession(blockable(app), game, store.onlineApps)
        if (targets.isEmpty()) return Step(NAME, true, "No background apps to block")
        // A rule that could not be removed earlier is still recorded; don't overwrite it.
        if (store.recall(KEY_FIREWALL) != null) {
            return Step(NAME, false, "Start Shizuku so the last session can be cleared first")
        }

        if (Build.VERSION.SDK_INT >= 33 && ShizukuShell.state() == ShizukuShell.State.READY) {
            val current = ShizukuShell.run(app, "cmd connectivity get-chain3-enabled")
            if (current.ok && "enabled" in current.output && "disabled" !in current.output) {
                return Step(NAME, false, "Another firewall app is on, so it was left alone")
            }
            firewall(app, store, targets)?.let { return it }
        }
        return vpn(app, store, targets)
    }

    /** Returns null when this phone's firewall can't be used. */
    private suspend fun firewall(app: Context, store: Store, targets: List<String>): Step? {
        // Saved first, so the apps are unblocked even if Spool dies halfway.
        store.remember(KEY_FIREWALL, "${boot(app)}|${targets.joinToString(",")}")
        if (ShizukuShell.run(app, "cmd connectivity set-chain3-enabled true").ok) {
            val result = ShizukuShell.run(
                app,
                "for p in ${targets.joinToString(" ")}; do " +
                    "cmd connectivity set-package-networking-enabled false \$p >/dev/null 2>&1 && echo blocked; " +
                    "done",
            )
            val count = result.output.lines().count { it == "blocked" }
            if (count > 0) {
                val note = if (count < targets.size) "${targets.size - count} could not be blocked" else ""
                return Step("Internet blocked for $count background apps", true, note)
            }
        }
        if (unblock(app, store.recall(KEY_FIREWALL)!!)) store.forget(KEY_FIREWALL)
        return null
    }

    /** Undoes a firewall session. False means it has to be retried. */
    suspend fun unblock(app: Context, saved: String): Boolean {
        // Android drops these rules at reboot, so there is nothing left to undo.
        if (saved.substringBefore('|').toIntOrNull() != boot(app)) return true
        val targets = saved.substringAfter('|').replace(',', ' ')
        return ShizukuShell.run(
            app,
            "for p in $targets; do " +
                "cmd connectivity set-package-networking-enabled true \$p >/dev/null 2>&1; " +
                "done; cmd connectivity set-chain3-enabled false",
        ).ok
    }

    private suspend fun vpn(app: Context, store: Store, targets: List<String>): Step {
        if (VpnService.prepare(app) != null) {
            return Step(NAME, false, "Tap \"Allow VPN fallback\" on the Boost tab")
        }
        val connectivity = app.getSystemService(ConnectivityManager::class.java)
        val active = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        if (active?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) {
            return Step(NAME, false, "Another VPN is connected, so it was left alone")
        }
        store.remember(KEY_VPN, "on")
        if (!SpoolVpnService.start(app, targets)) {
            store.forget(KEY_VPN)
            return Step(NAME, false, "Android would not start the local VPN")
        }
        return Step("Internet blocked for ${targets.size} background apps (VPN)", true)
    }

    private fun boot(app: Context) =
        Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, 0)

    const val KEY_FIREWALL = "firewall"
    const val KEY_VPN = "vpn"
    private const val NAME = "Background internet"
}
