package com.ubayanda.spool.boost

/** An installed app, reduced to what the blocking rules need. */
data class Candidate(val pkg: String, val uid: Int, val system: Boolean)

object BlockList {
    /** Preinstalled apps that are known to sync or download in the background. */
    val SYSTEM_HOGS = setOf(
        "com.android.vending",
        "com.android.chrome",
        "com.google.android.youtube",
        "com.google.android.apps.photos",
        "com.google.android.apps.docs",
        "com.sec.android.app.samsungapps",
        "com.microsoft.skydrive",
    )

    /** Never blocked: notifications, sign-in and Shizuku itself depend on these. */
    val ESSENTIAL = setOf(
        "com.google.android.gms",
        "com.google.android.gsf",
        "moe.shizuku.privileged.api",
    )

    /** Kept online until the user says otherwise. Play Store handles in-game purchases. */
    val DEFAULT_ONLINE = setOf("com.android.vending", "com.discord", "com.spotify.music")

    /**
     * Apps the user may choose to block. VPN apps are left out, because blocking
     * an active VPN would take the game's connection down with it.
     */
    fun blockable(apps: List<Candidate>, self: String, vpnApps: Set<String>): List<Candidate> {
        val protected = ESSENTIAL + vpnApps + self
        // Apps can share a user id, and a rule applies to the whole id.
        val protectedIds = apps.filter { it.pkg in protected }.map { it.uid }.toSet()
        return apps.filter {
            (!it.system || it.pkg in SYSTEM_HOGS) &&
                it.pkg !in protected &&
                it.uid !in protectedIds &&
                it.uid % 100_000 >= 10_000 &&
                SAFE_NAME.matches(it.pkg)
        }
    }

    /** What to block for this session: everything blockable except the game and the kept apps. */
    fun forSession(blockable: List<Candidate>, game: String, online: Set<String>): List<String> {
        val keep = online + game
        val keepIds = blockable.filter { it.pkg in keep }.map { it.uid }.toSet()
        return blockable.filter { it.pkg !in keep && it.uid !in keepIds }.map { it.pkg }.distinct()
    }

    /** Package names are put into shell commands, so nothing else is allowed through. */
    private val SAFE_NAME = Regex("[A-Za-z0-9_.]+")
}
