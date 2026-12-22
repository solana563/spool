package com.ubayanda.spool

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.ubayanda.spool.boost.BoostEngine
import com.ubayanda.spool.boost.BoostService
import com.ubayanda.spool.boost.ShizukuShell
import com.ubayanda.spool.data.Game
import com.ubayanda.spool.data.Games
import com.ubayanda.spool.data.Store
import com.ubayanda.spool.net.NetworkMonitor
import com.ubayanda.spool.ui.SpoolApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {
    private lateinit var store: Store
    private var apps by mutableStateOf<List<Game>>(emptyList())
    private var tick by mutableIntStateOf(0) // bumps the UI when device state changes
    private var busy by mutableStateOf<String?>(null)
    private var wentToGame = false

    private val binderListener = Shizuku.OnBinderReceivedListener { tick++ }
    private val deadListener = Shizuku.OnBinderDeadListener { tick++ }
    private val permissionListener = Shizuku.OnRequestPermissionResultListener { _, _ -> tick++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        Shizuku.addBinderReceivedListenerSticky(binderListener)
        Shizuku.addBinderDeadListener(deadListener)
        Shizuku.addRequestPermissionResultListener(permissionListener)
        setContent {
            SpoolApp(
                store = store,
                apps = apps,
                tick = tick,
                launching = busy,
                onPlay = ::play,
                onEndSession = ::endSession,
                onChanged = { tick++ },
            )
        }
    }

    private fun play(game: Game) {
        if (busy != null) return
        val intent = packageManager.getLaunchIntentForPackage(game.pkg)
        if (intent == null) {
            Toast.makeText(this, "${game.label} can't be opened", Toast.LENGTH_SHORT).show()
            return
        }
        busy = game.label
        lifecycleScope.launch {
            BoostEngine.apply(this@MainActivity, game.pkg, store.profile(game.pkg))
            // Throws if the user has already left the app; the boost still applies.
            runCatching { BoostService.start(this@MainActivity) }
            store.lastPlayed = game.pkg
            store.markPlayedToday()
            store.markLaunch(game.pkg)
            wentToGame = false
            try {
                startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                endSession()
                Toast.makeText(this@MainActivity, "Launch failed", Toast.LENGTH_SHORT).show()
            }
            busy = null
            tick++
        }
    }

    private fun endSession() {
        lifecycleScope.launch {
            BoostEngine.restore(this@MainActivity)
            BoostService.stop(this@MainActivity)
            tick++
        }
    }

    override fun onStart() {
        super.onStart()
        NetworkMonitor.acquire(this)
    }

    override fun onStop() {
        super.onStop()
        NetworkMonitor.release()
        if (store.sessionActive) wentToGame = true
    }

    override fun onResume() {
        super.onResume()
        tick++
        lifecycleScope.launch {
            apps = withContext(Dispatchers.IO) { Games.installedApps(this@MainActivity) }
        }
        // Without Shizuku we can't watch the game, so coming back to Spool ends the session.
        // With it, the service restores when the game closes, or you tap End.
        val canWatch = ShizukuShell.state() == ShizukuShell.State.READY
        val stale = !store.sessionActive && store.snapshotKeys().isNotEmpty()
        if (busy == null && (stale || (store.sessionActive && wentToGame && !canWatch))) {
            wentToGame = false
            endSession()
        }
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderListener)
        Shizuku.removeBinderDeadListener(deadListener)
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        super.onDestroy()
    }
}
