package com.ubayanda.spool.data

import android.content.Context
import android.content.SharedPreferences
import com.ubayanda.spool.boost.BlockList
import com.ubayanda.spool.net.DnsChoice
import java.time.LocalDate

enum class Option(val title: String, val detail: String, val needsShizuku: Boolean, val default: Boolean) {
    DND("Do Not Disturb", "Silences notifications and calls. Alarms and game audio still play.", false, true),
    REJECT_CALLS("Reject calls", "Hangs up incoming calls so they can't interrupt. Off by default.", false, false),
    SYNC("Pause account sync", "Stops background sync while you play.", false, true),
    BATTERY_SAVER("Force battery saver off", "Also turns off adaptive power saving.", true, true),
    REFRESH("Lock max refresh rate", "Holds the screen at its highest Hz.", true, true),
    KILL_APPS("Clear background apps", "Closes cached apps to free memory.", true, true),
    SCANNING("Stop Wi-Fi and Bluetooth scanning", "Reduces ping spikes caused by location scans.", true, true),
    BLOCK_NETWORK("Block background internet", "Stops other apps using your connection while you play. Their messages arrive afterwards.", false, false),
}

class Store(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("spool", Context.MODE_PRIVATE)

    fun enabled(option: Option) = prefs.getBoolean("opt_${option.name}", option.default)
    fun setEnabled(option: Option, on: Boolean) = prefs.edit().putBoolean("opt_${option.name}", on).apply()

    fun profile(pkg: String) = Profile(
        BoostMode.entries.firstOrNull { it.name == prefs.getString("mode_$pkg", null) }
            // Carry over the old on/off "Performance mode" switch.
            ?: if (prefs.getBoolean("perf_$pkg", true)) BoostMode.COMPETITIVE else BoostMode.BALANCED,
        prefs.getInt("scale_$pkg", 100),
        prefs.getInt("fps_$pkg", 0),
    )

    fun saveProfile(pkg: String, p: Profile) = prefs.edit()
        .putString("mode_$pkg", p.mode.name)
        .putInt("scale_$pkg", p.scale)
        .putInt("fps_$pkg", p.fps)
        .apply()

    /** What Spool last told Android about this game (see planGameMode). */
    fun appliedGame(pkg: String): String? = prefs.getString("applied_$pkg", null)
    fun setAppliedGame(pkg: String, signature: String?) {
        prefs.edit().putString("applied_$pkg", signature).commit()
    }

    var dnsChoice: DnsChoice
        get() = DnsChoice.entries.firstOrNull { it.name == prefs.getString("dns", null) } ?: DnsChoice.OFF
        set(v) = prefs.edit().putString("dns", v.name).apply()

    var customDns: String
        get() = prefs.getString("dns_custom", "")!!
        set(v) = prefs.edit().putString("dns_custom", v).apply()

    /** The server switched to for the current session, watched in case it stops answering. */
    var sessionDns: String?
        get() = prefs.getString("dns_session", null)
        set(v) { prefs.edit().putString("dns_session", v).commit() }

    /** Apps that keep their internet while others are blocked. */
    var onlineApps: Set<String>
        get() = prefs.getStringSet("online", BlockList.DEFAULT_ONLINE)!!.toSet()
        set(v) = prefs.edit().putStringSet("online", v).apply()

    var added: Set<String>
        get() = prefs.getStringSet("added", emptySet())!!.toSet()
        set(v) = prefs.edit().putStringSet("added", v).apply()

    var hidden: Set<String>
        get() = prefs.getStringSet("hidden", emptySet())!!.toSet()
        set(v) = prefs.edit().putStringSet("hidden", v).apply()

    var lastPlayed: String?
        get() = prefs.getString("last", null)
        set(v) = prefs.edit().putString("last", v).apply()

    /** When this game was last launched from Spool, epoch millis. */
    fun lastLaunch(pkg: String) = prefs.getLong("launch_$pkg", 0L)
    fun markLaunch(pkg: String) = prefs.edit().putLong("launch_$pkg", System.currentTimeMillis()).apply()

    val playDays: Set<String> get() = prefs.getStringSet("days", emptySet())!!.toSet()

    fun markPlayedToday() {
        val cutoff = LocalDate.now().minusDays(400).toString()
        val days = playDays.filter { it >= cutoff }.toSet() + LocalDate.now().toString()
        prefs.edit().putStringSet("days", days).apply()
    }

    // ---- Session snapshot: written before anything changes, so it survives process death ----

    var sessionActive: Boolean
        get() = prefs.getBoolean("session", false)
        set(v) { prefs.edit().putBoolean("session", v).commit() }

    var sessionGame: String?
        get() = prefs.getString("session_game", null)
        set(v) { prefs.edit().putString("session_game", v).commit() }

    fun remember(key: String, value: String) { prefs.edit().putString("snap_$key", value).commit() }
    fun recall(key: String): String? = prefs.getString("snap_$key", null)
    fun forget(key: String) { prefs.edit().remove("snap_$key").commit() }
    fun snapshotKeys(): List<String> = prefs.all.keys.filter { it.startsWith("snap_") }.map { it.removePrefix("snap_") }
}
