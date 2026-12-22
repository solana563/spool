package com.ubayanda.spool.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import androidx.core.graphics.drawable.toBitmap

data class Game(val pkg: String, val label: String, val icon: Bitmap, val detected: Boolean)

object Games {
    /** Every launchable app, flagged with whether Android thinks it is a game. */
    fun installedApps(context: Context): List<Game> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != context.packageName }
            .map { info ->
                @Suppress("DEPRECATION")
                val isGame = info.category == ApplicationInfo.CATEGORY_GAME ||
                    info.flags and ApplicationInfo.FLAG_IS_GAME != 0
                Game(
                    info.packageName,
                    info.loadLabel(pm).toString(),
                    info.loadIcon(pm).toBitmap(192, 192),
                    isGame,
                )
            }
            .sortedBy { it.label.lowercase() }
    }

    fun library(all: List<Game>, store: Store): List<Game> {
        val added = store.added
        val hidden = store.hidden
        return all.filter { (it.detected || it.pkg in added) && it.pkg !in hidden }
    }
}
