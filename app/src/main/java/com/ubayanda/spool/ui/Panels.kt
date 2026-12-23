package com.ubayanda.spool.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.app.NotificationManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ubayanda.spool.boost.BoostEngine
import com.ubayanda.spool.boost.ShizukuShell
import com.ubayanda.spool.data.BoostMode
import com.ubayanda.spool.data.Game
import com.ubayanda.spool.data.Option
import com.ubayanda.spool.data.PlayStats
import com.ubayanda.spool.data.Profile
import com.ubayanda.spool.data.Store

@Composable
private fun Page(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Label(title, size = 30.sp, bold = true)
        content()
    }
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Card).padding(16.dp),
        content = content,
    )
}

@Composable
internal fun switchColors() = SwitchDefaults.colors(
    checkedThumbColor = androidx.compose.ui.graphics.Color.White,
    checkedTrackColor = Orange,
    checkedBorderColor = Orange,
    uncheckedThumbColor = Muted,
    uncheckedTrackColor = Card2,
    uncheckedBorderColor = Card2,
)

@Composable
fun BoostScreen(store: Store, tick: Int, onChanged: () -> Unit) {
    val ready = remember(tick) { ShizukuShell.state() == ShizukuShell.State.READY }
    val context = LocalContext.current
    var choosing by remember { mutableStateOf(false) }
    val vpnConsent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { onChanged() }
    val needsVpnConsent = remember(tick) { VpnService.prepare(context) != null }

    if (choosing) OnlineAppsDialog(store) { choosing = false }
    Page("Boost") {
        Option.entries.forEachIndexed { index, option ->
            var on by remember(option, tick) { mutableStateOf(store.enabled(option)) }
            Entrance(index) { Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Label(option.title, size = 16.sp, bold = true)
                        Label(option.detail, size = 12.sp, color = Muted)
                        if (option.needsShizuku && !ready) Label("Needs Shizuku", size = 12.sp, color = Orange)
                    }
                    Switch(on, { on = it; store.setEnabled(option, it); onChanged() }, colors = switchColors())
                }
                if (option == Option.BLOCK_NETWORK && on) {
                    Spacer(Modifier.height(10.dp))
                    Chip("Choose apps to keep online", false) { choosing = true }
                    if (needsVpnConsent) {
                        Spacer(Modifier.height(10.dp))
                        Label(
                            "Used when Shizuku's firewall isn't available. Traffic is dropped on the phone, not sent anywhere.",
                            size = 12.sp, color = Muted,
                        )
                        Spacer(Modifier.height(6.dp))
                        Chip("Allow VPN fallback", false) {
                            VpnService.prepare(context)?.let { vpnConsent.launch(it) }
                        }
                    }
                }
            } }
        }
        if (BoostEngine.lastReport.isNotEmpty()) Panel {
            Label("Last boost report", size = 16.sp, bold = true)
            BoostEngine.lastReport.forEach { step ->
                Label((if (step.ok) "✓ " else "✗ ") + step.name, color = if (step.ok) Lime else Pink)
                if (step.note.isNotEmpty()) Label(step.note, size = 11.sp, color = Muted)
            }
        }
    }
}

@Composable
fun SetupScreen(tick: Int, onChanged: () -> Unit) {
    val context = LocalContext.current
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onChanged() }
    val role = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { onChanged() }

    val shizuku = remember(tick) { ShizukuShell.state() }
    val dnd = remember(tick) {
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).isNotificationPolicyAccessGranted
    }
    val calls = remember(tick) {
        Build.VERSION.SDK_INT >= 29 &&
            (context.getSystemService(Context.ROLE_SERVICE) as RoleManager).isRoleHeld(RoleManager.ROLE_CALL_SCREENING) &&
            context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    }

    Page("Setup") {
        Step(
            "1. Do Not Disturb access", "Required to silence calls and notifications.", dnd, "Grant",
        ) { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }

        if (Build.VERSION.SDK_INT >= 33) Step(
            "2. Session notification", "Gives you the End boost button.",
            remember(tick) {
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            }, "Allow",
        ) { permissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) }

        Step(
            "3. Shizuku (deep boost)",
            when (shizuku) {
                ShizukuShell.State.NOT_RUNNING ->
                    "Install the Shizuku app, then start it with Wireless debugging (Android 11+) or from a PC with adb. Restart it after each reboot."
                ShizukuShell.State.NEEDS_PERMISSION -> "Shizuku is running. Allow Spool to use it."
                ShizukuShell.State.READY -> "Connected."
            },
            shizuku == ShizukuShell.State.READY,
            if (shizuku == ShizukuShell.State.NEEDS_PERMISSION) "Allow" else null,
        ) { ShizukuShell.requestPermission() }

        Step(
            "4. Usage access (optional)",
            "Shows hours played for each game. The data stays on your phone.",
            remember(tick) { PlayStats.hasAccess(context) }, "Grant",
        ) { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }

        if (Build.VERSION.SDK_INT >= 29) Step(
            "5. Call rejection (optional)",
            "Needs the call screening role, plus contacts so calls from saved numbers are caught too.", calls, "Enable",
        ) {
            val manager = context.getSystemService(Context.ROLE_SERVICE) as RoleManager
            if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                permissions.launch(arrayOf(Manifest.permission.READ_CONTACTS))
            } else {
                role.launch(manager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
            }
        }
    }
}

@Composable
private fun Step(title: String, detail: String, done: Boolean, action: String?, onClick: () -> Unit) {
    Panel {
        Label(title, size = 16.sp, bold = true)
        Label(detail, size = 12.sp, color = Muted)
        Spacer(Modifier.height(8.dp))
        when {
            done -> Label("✓ Done", color = Lime, bold = true)
            action != null -> GlassBox(color = Orange, onClick = onClick) {
                Label(action, Modifier.padding(horizontal = 22.dp, vertical = 10.dp), color = Ink, bold = true)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GameSheet(
    store: Store,
    game: Game,
    onPlay: () -> Unit,
    onChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    var profile by remember(game.pkg) { mutableStateOf(store.profile(game.pkg)) }
    fun update(p: Profile) {
        profile = p
        store.saveProfile(game.pkg, p)
    }
    val context = LocalContext.current
    val maxHz = remember { BoostEngine.maxRefresh(context) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Card) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Label(game.label, size = 24.sp, bold = true)
            Label("Game modes need Shizuku. A game can ignore or block them.", size = 12.sp, color = Muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BoostMode.entries.forEach { mode ->
                    Chip(mode.title, profile.mode == mode) { update(profile.copy(mode = mode)) }
                }
            }
            Label(profile.mode.detail, size = 12.sp, color = Muted)
            if (profile.mode != BoostMode.BALANCED) {
                Label("Render resolution (lower = more FPS, Android 13+)")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(100, 90, 80, 70, 60, 50).forEach { s ->
                        Chip("$s%", profile.scale == s) { update(profile.copy(scale = s)) }
                    }
                }
                Label("FPS cap (limits only, cannot raise a game's own maximum)")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf(0, 30, 60, 90, 120, 144).filter { it <= maxHz }).forEach { f ->
                        Chip(if (f == 0) "No cap" else "$f", profile.fps == f) { update(profile.copy(fps = f)) }
                    }
                }
                Label(
                    "These stay on the game, even outside Spool, until you set 100% and No cap.",
                    size = 12.sp, color = Muted,
                )
            }
            GlassBox(Modifier.fillMaxWidth(), color = Orange, onClick = onPlay) {
                Label("Boost and play", Modifier.padding(14.dp), color = Ink, bold = true)
            }
            GlassBox(Modifier.fillMaxWidth(), onClick = {
                // Don't leave a lowered resolution behind on a game Spool no longer manages.
                BoostEngine.clearGame(context, game.pkg)
                store.hidden = store.hidden + game.pkg
                store.added = store.added - game.pkg
                onChanged()
                onDismiss()
            }) { Label("Remove from library", Modifier.padding(14.dp), color = Pink) }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
internal fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    GlassBox(color = if (on) Lime else Glass, onClick = onClick) {
        Label(text, Modifier.padding(horizontal = 16.dp, vertical = 9.dp), color = if (on) Ink else androidx.compose.ui.graphics.Color.White)
    }
}

/** Android's game flag misses some titles, so any app can be added by hand. */
@Composable
fun AddGameDialog(
    store: Store,
    apps: List<Game>,
    library: List<Game>,
    onChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    val present = library.map { it.pkg }.toSet()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Card,
        title = { Label("Add a game", size = 20.sp, bold = true) },
        confirmButton = { TextButton(onClick = onDismiss) { Label("Close", color = Orange) } },
        text = {
            LazyColumn(Modifier.heightIn(max = 400.dp)) {
                items(apps.filter { it.pkg !in present }, key = { it.pkg }) { app ->
                    Label(
                        app.label,
                        Modifier.fillMaxWidth().clickable {
                            store.added = store.added + app.pkg
                            store.hidden = store.hidden - app.pkg
                            onChanged()
                        }.padding(vertical = 12.dp),
                    )
                }
            }
        },
    )
}
