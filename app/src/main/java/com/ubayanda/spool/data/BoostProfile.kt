package com.ubayanda.spool.data

enum class BoostMode(
    val title: String,
    val detail: String,
    /** Name used by "cmd game mode" and its number for "cmd game set". */
    val gameMode: String,
    val overrideMode: Int?,
) {
    COMPETITIVE("Competitive", "Maximum speed: highest refresh rate, saver off, background apps cleared.", "performance", 2),
    BALANCED("Balanced", "Quiet and tidy, with your normal screen and power settings.", "standard", null),
    BATTERY("Battery Saver", "Android's battery game mode. Keeps your power saving as it is.", "battery", 3),
}

/** Per-game tuning. scale = render resolution percent, fps = cap (0 = no override). */
data class Profile(val mode: BoostMode = BoostMode.COMPETITIVE, val scale: Int = 100, val fps: Int = 0) {
    /** Android only applies resolution and FPS overrides to the performance and battery modes. */
    val hasOverride: Boolean get() = mode.overrideMode != null && (scale != 100 || fps != 0)

    fun allows(option: Option): Boolean = when (option) {
        Option.BATTERY_SAVER, Option.REFRESH -> mode == BoostMode.COMPETITIVE
        Option.KILL_APPS -> mode != BoostMode.BATTERY
        else -> true
    }
}

/**
 * What has to run so Android's per-game settings match a profile.
 * signature records what was applied; restart is true when a running game must reload.
 */
data class GamePlan(val commands: List<String>, val restart: Boolean, val signature: String?)

/**
 * Game settings only affect their own game, so they stay in place between sessions.
 * Re-applying them every launch is what used to force-close games.
 *
 * @param previous the signature from the last successful apply, or null if Spool never set this game
 * @param boot the device boot count, so settings are sent again after a reboot
 * @param canOverride false below Android 13, where resolution and FPS cannot be set
 */
fun planGameMode(pkg: String, profile: Profile, previous: String?, boot: Int, canOverride: Boolean): GamePlan {
    // Leave a game alone if Balanced is all that was ever asked for.
    if (previous == null && profile.mode == BoostMode.BALANCED) return GamePlan(emptyList(), false, null)

    val override = canOverride && profile.hasOverride
    val config = if (override) "${profile.mode.overrideMode}:${profile.scale}:${profile.fps}" else "-"
    val signature = "${profile.mode.name}|$config|$boot"
    if (signature == previous) return GamePlan(emptyList(), false, signature)

    val oldConfig = previous?.split('|')?.getOrNull(1) ?: "-"
    val commands = mutableListOf<String>()
    if (oldConfig != "-" && oldConfig != config) commands += "cmd game reset $pkg"
    if (override) {
        val args = buildString {
            append("--mode ${profile.mode.overrideMode}")
            if (profile.scale != 100) append(" --downscale ${profile.scale / 100f}")
            if (profile.fps != 0) append(" --fps ${profile.fps}")
        }
        commands += "cmd game set $args $pkg"
    }
    commands += "cmd game mode ${profile.mode.gameMode} $pkg"

    // A new resolution or FPS cap, or removing one, needs the game to start fresh.
    val restart = config != "-" || oldConfig != "-"
    return GamePlan(commands, restart, signature)
}
