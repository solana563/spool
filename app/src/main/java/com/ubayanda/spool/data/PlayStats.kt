package com.ubayanda.spool.data

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import android.text.format.DateUtils

/** Ready-to-show text. Either part is null when unknown. */
data class PlayStat(val hours: String?, val lastPlayed: String?)

object PlayStats {
    fun hasAccess(context: Context): Boolean {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        val mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /**
     * Hours come from Android's own usage records (includes games opened outside Spool,
     * but only as far back as the phone keeps them). Without access, only "last played" is shown.
     */
    fun load(context: Context, store: Store, packages: List<String>): Map<String, PlayStat> {
        val now = System.currentTimeMillis()
        val usage = if (hasAccess(context)) {
            val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            manager.queryUsageStats(UsageStatsManager.INTERVAL_YEARLY, 0, now)
                .orEmpty()
                .groupBy { it.packageName }
        } else {
            emptyMap()
        }

        return packages.associateWith { pkg ->
            val records = usage[pkg].orEmpty()
            val total = records.sumOf { it.totalTimeInForeground }
            val last = maxOf(store.lastLaunch(pkg), records.maxOfOrNull { it.lastTimeUsed } ?: 0L)
            PlayStat(
                hours = if (total >= 60_000) format(total) else null,
                // Android reports near-zero timestamps for apps never opened.
                lastPlayed = if (last > 946_684_800_000L) ago(last, now) else null,
            )
        }
    }

    private fun format(millis: Long): String {
        val minutes = millis / 60_000
        return if (minutes < 60) "${minutes}m played" else "${minutes / 60}h ${minutes % 60}m played"
    }

    private fun ago(time: Long, now: Long): String =
        if (now - time < DateUtils.MINUTE_IN_MILLIS) "Just now"
        else DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS).toString()
}
